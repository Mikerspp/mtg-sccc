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

class ScanViewModel(private val repo: Repository) : ViewModel() {
    var bulk by mutableStateOf(true)
        private set
    var sound by mutableStateOf(true)
    var status by mutableStateOf("Ready")
        private set
    var pending by mutableStateOf<CardEntity?>(null)
        private set
    var last by mutableStateOf<CardEntity?>(null)
        private set
    var lastQuantity by mutableIntStateOf(0)
        private set
    var sessionCount by mutableIntStateOf(0)
        private set
    var canUndo by mutableStateOf(false)
        private set

    val events = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    private val history = ArrayDeque<String>()
    private val misses = HashMap<String, Long>()
    private var previous: String? = null
    private var locked: String? = null
    private var lastSeen = 0L
    private var busy = false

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
                        add(card)
                        status = "Added ${card.name}"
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

    private suspend fun add(card: CardEntity) {
        lastQuantity = repo.add(card.id)
        history.addLast(card.id)
        canUndo = true
        sessionCount++
        last = card
    }

    fun confirm() {
        val card = pending ?: return
        pending = null
        viewModelScope.launch {
            add(card)
            status = "Added ${card.name}"
        }
    }

    fun skip() {
        pending = null
        status = "Skipped"
    }

    fun plusOne() {
        val card = last ?: return
        viewModelScope.launch {
            add(card)
            status = "Added ${card.name}"
            events.tryEmit(Unit)
        }
    }

    fun undo() {
        val id = history.removeLastOrNull() ?: return
        canUndo = history.isNotEmpty()
        viewModelScope.launch {
            val q = repo.add(id, -1)
            sessionCount = maxOf(0, sessionCount - 1)
            if (last?.id == id) lastQuantity = q
            status = "Undone"
        }
    }

    fun addedManually(card: CardEntity) {
        history.addLast(card.id)
        canUndo = true
        sessionCount++
        last = card
        status = "Added ${card.name}"
        viewModelScope.launch { lastQuantity = repo.quantity(card.id) }
    }
}
