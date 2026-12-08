package com.mikerspp.mtglibrary.ui.scan

import com.mikerspp.mtglibrary.data.ScryfallBusy
import kotlinx.coroutines.CancellationException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.Collector
import com.mikerspp.mtglibrary.data.Repository
import com.mikerspp.mtglibrary.data.similarity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

private data class ScanAction(val card: CardEntity, val library: Int, val deckId: Long?, val counted: Boolean, val foil: Boolean, val wished: Boolean = false)

class ScanViewModel(private val repo: Repository, initialDeck: Long?) : ViewModel() {
    var deckId by mutableStateOf(initialDeck)
        private set
    var bulk by mutableStateOf(true)
        private set
    var sound by mutableStateOf(true)
    var foil by mutableStateOf(false)
    var lastFoil by mutableStateOf(false)
        private set
    var status by mutableStateOf("Ready")
        private set
    var pending by mutableStateOf<CardEntity?>(null)
        private set
    var pendingExact by mutableStateOf(false)
        private set
    var last by mutableStateOf<CardEntity?>(null)
        private set
    var lastExact by mutableStateOf(false)
        private set
    var lastOwned by mutableIntStateOf(0)
        private set
    var lastInDeck by mutableIntStateOf(0)
        private set
    var lastWasOwned by mutableStateOf(false)
        private set
    var sessionCount by mutableIntStateOf(0)
        private set
    var canUndo by mutableStateOf(false)
        private set

    val events = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    private val history = ArrayDeque<ScanAction>()
    private val misses = HashMap<String, Long>()
    private var previous: String? = null
    private var locked: String? = null
    private var lastSeen = 0L
    private var stableSince = 0L
    private var recentPrinting: Collector? = null
    private var recentPrintingAt = 0L
    private var busy = false

    fun setTarget(id: Long?) {
        deckId = id
        pending = null
        last = null
    }

    fun setBulkMode(on: Boolean) {
        bulk = on
        pending = null
    }

    fun onFrame(read: ScanRead?) {
        val now = SystemClock.elapsedRealtime()
        val text = read?.name
        read?.collector?.let {
            recentPrinting = it
            recentPrintingAt = now
        }
        if (text == null) {
            previous = null
            stableSince = 0L
            if (now - lastSeen > 800) {
                locked = null
                recentPrinting = null
            }
            return
        }
        lastSeen = now
        val stable = previous?.let { similarity(it, text) >= 0.85 } == true
        previous = text
        if (!stable) {
            stableSince = 0L
            return
        }
        if (stableSince == 0L) stableSince = now
        if (busy || pending != null) return
        locked?.let {
            if (similarity(it, text) >= 0.6) return
            locked = null
            recentPrinting = null
        }
        val key = text.lowercase()
        misses[key]?.let { if (now - it < 4000) return }
        val printing = recentPrinting?.takeIf { now - recentPrintingAt < 1500 }
        if (printing == null && now - stableSince < 700) return

        busy = true
        status = "Looking up \"$text\"…"
        viewModelScope.launch {
            try {
                val found = repo.lookupScan(text, printing?.set, printing?.number, printing?.lang)
                if (found == null) {
                    misses[key] = SystemClock.elapsedRealtime()
                    status = "No match for \"$text\""
                } else {
                    val (card, exact) = found
                    locked = text
                    if (bulk) {
                        status = apply(card, exact)
                    } else {
                        pending = card
                        pendingExact = exact
                        status = "Found ${card.name} (${printingLabel(card)})"
                    }
                    events.tryEmit(Unit)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                misses[key] = SystemClock.elapsedRealtime() - 2_500
                status = when (e) {
                    is ScryfallBusy -> "Scryfall is busy. Trying again…"
                    is UnknownHostException, is ConnectException -> "No internet. Check connection."
                    is SocketTimeoutException -> "Slow connection. Trying again…"
                    else -> "Lookup failed. Trying again…"
                }
            } finally {
                busy = false
            }
        }
    }

    private fun printingLabel(card: CardEntity) = "${card.setCode.uppercase()} #${card.collectorNumber}"

    private suspend fun apply(card: CardEntity, exact: Boolean): String {
        val deck = deckId
        val owned = repo.ownedCopies(card.oracleId)
        val isFoil = foil
        val label = (if (exact) " (${printingLabel(card)})" else "") + if (isFoil) " ✦ foil" else ""
        val message: String
        val library: Int
        val wished = repo.isWished(card.oracleId)
        if (deck == null) {
            repo.add(card.id, chosen = exact, foil = isFoil)
            library = 1
            lastWasOwned = false
            message = "Added ${card.name}$label"
        } else {
            library = if (owned == 0) 1 else 0
            if (library == 1) repo.add(card.id, chosen = exact, foil = isFoil)
            lastInDeck = repo.addToDeck(deck, card)
            lastWasOwned = owned > 0
            message = if (owned > 0) "Added ${card.name} to deck. Already owned." else "Added ${card.name}$label to deck and library"
        }
        history.addLast(ScanAction(card, library, deck, counted = true, foil = isFoil, wished = wished && library > 0))
        canUndo = true
        sessionCount++
        last = card
        lastExact = exact
        lastFoil = isFoil && library > 0
        lastOwned = owned + library
        return message
    }

    fun confirm() {
        val card = pending ?: return
        val exact = pendingExact
        pending = null
        viewModelScope.launch { status = apply(card, exact) }
    }

    fun pickPrinting(card: CardEntity) {
        if (pending == null) return
        pending = card
        pendingExact = true
        status = "Found ${card.name} (${printingLabel(card)})"
        viewModelScope.launch { repo.cacheCard(card) }
    }

    fun skip() {
        pending = null
        status = "Skipped"
    }

    fun plusOne() {
        val card = last ?: return
        val exact = lastExact
        viewModelScope.launch {
            status = apply(card, exact)
            events.tryEmit(Unit)
        }
    }

    fun libraryCopy() {
        val card = last ?: return
        viewModelScope.launch {
            val isFoil = foil
            val wished = repo.isWished(card.oracleId)
            repo.add(card.id, chosen = lastExact, foil = isFoil)
            history.addLast(ScanAction(card, 1, null, counted = false, foil = isFoil, wished = wished))
            canUndo = true
            lastFoil = isFoil
            lastOwned = repo.ownedCopies(card.oracleId)
            status = "Added a library copy of ${card.name}" + if (isFoil) " ✦ foil" else ""
        }
    }

    fun manual(card: CardEntity) {
        viewModelScope.launch {
            status = apply(card, exact = false)
            events.tryEmit(Unit)
        }
    }

    fun undo() {
        val action = history.removeLastOrNull() ?: return
        canUndo = history.isNotEmpty()
        viewModelScope.launch {
            if (action.library > 0) repo.add(action.card.id, -action.library, foil = action.foil)
            if (action.wished) repo.restoreWish(action.card)
            val deck = action.deckId
            if (deck != null) {
                val q = repo.addToDeck(deck, action.card, -1)
                if (last?.oracleId == action.card.oracleId) lastInDeck = q
            }
            if (action.counted) sessionCount = maxOf(0, sessionCount - 1)
            if (last?.oracleId == action.card.oracleId) lastOwned = repo.ownedCopies(action.card.oracleId)
            status = "Undone"
        }
    }
}
