package com.mikerspp.mtglibrary.ui.scan

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.Repository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

private data class ScanAction(val card: CardEntity, val library: Int, val deckId: Long?, val counted: Boolean)

class ScanViewModel(private val repo: Repository, initialDeck: Long?) : ViewModel() {
    var deckId by mutableStateOf(initialDeck)
        private set
    var bulk by mutableStateOf(true)
        private set
    var sound by mutableStateOf(true)
    var status by mutableStateOf("Ready")
        private set
    var pending by mutableStateOf<CardEntity?>(null)
        private set
    var last by mutableStateOf<CardEntity?>(null)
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

    fun onFrame(text: String?) {
        val now = SystemClock.elapsedRealtime()
        if (text == null) {
            previous = null
            if (locked != null && now - lastSeen > 800) locked = null
            return
        }
        lastSeen = now
        val stable = previous?.let { similarity(it, text) >= 0.85 } == true
        previous = text
        if (!stable || busy || pending != null) return
        locked?.let {
            if (similarity(it, text) >= 0.6) return
            locked = null
        }
        val key = text.lowercase()
        misses[key]?.let { if (now - it < 4000) return }

        busy = true
        status = "Looking up \"$text\"…"
        viewModelScope.launch {
            try {
                val card = repo.lookupByName(text)
                if (card == null) {
                    misses[key] = SystemClock.elapsedRealtime()
                    status = "No match for \"$text\""
                } else {
                    locked = text
                    if (bulk) {
                        status = apply(card)
                    } else {
                        pending = card
                        status = "Found ${card.name}"
                    }
                    events.tryEmit(Unit)
                }
            } catch (e: Exception) {
                misses[key] = SystemClock.elapsedRealtime()
                status = "Network error. Check connection."
            } finally {
                busy = false
            }
        }
    }

    private suspend fun apply(card: CardEntity): String {
        val deck = deckId
        val owned = repo.ownedCopies(card.oracleId)
        val message: String
        val library: Int
        if (deck == null) {
            repo.add(card.id)
            library = 1
            lastWasOwned = false
            message = "Added ${card.name}"
        } else {
            library = if (owned == 0) 1 else 0
            if (library == 1) repo.add(card.id)
            lastInDeck = repo.addToDeck(deck, card)
            lastWasOwned = owned > 0
            message = if (owned > 0) "Added ${card.name} to deck. Already owned." else "Added ${card.name} to deck and library"
        }
        history.addLast(ScanAction(card, library, deck, counted = true))
        canUndo = true
        sessionCount++
        last = card
        lastOwned = owned + library
        return message
    }

    fun confirm() {
        val card = pending ?: return
        pending = null
        viewModelScope.launch { status = apply(card) }
    }

    fun skip() {
        pending = null
        status = "Skipped"
    }

    fun plusOne() {
        val card = last ?: return
        viewModelScope.launch {
            status = apply(card)
            events.tryEmit(Unit)
        }
    }

    fun libraryCopy() {
        val card = last ?: return
        viewModelScope.launch {
            repo.add(card.id)
            history.addLast(ScanAction(card, 1, null, counted = false))
            canUndo = true
            lastOwned = repo.ownedCopies(card.oracleId)
            status = "Added a library copy of ${card.name}"
        }
    }

    fun manual(card: CardEntity) {
        viewModelScope.launch {
            status = apply(card)
            events.tryEmit(Unit)
        }
    }

    fun undo() {
        val action = history.removeLastOrNull() ?: return
        canUndo = history.isNotEmpty()
        viewModelScope.launch {
            if (action.library > 0) repo.add(action.card.id, -action.library)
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
