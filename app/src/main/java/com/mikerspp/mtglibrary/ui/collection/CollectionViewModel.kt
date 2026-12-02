package com.mikerspp.mtglibrary.ui.collection

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mikerspp.mtglibrary.data.EntryEntity
import com.mikerspp.mtglibrary.data.Filters
import com.mikerspp.mtglibrary.data.OwnedCard
import com.mikerspp.mtglibrary.data.Prices
import com.mikerspp.mtglibrary.data.Role
import com.mikerspp.mtglibrary.data.roleCounts
import com.mikerspp.mtglibrary.data.applyFilters
import com.mikerspp.mtglibrary.data.setsOf
import com.mikerspp.mtglibrary.data.subtypeCounts
import com.mikerspp.mtglibrary.data.total
import com.mikerspp.mtglibrary.data.value
import com.mikerspp.mtglibrary.data.Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Removed(val name: String, val entry: EntryEntity)

data class CollectionUi(
    val cards: List<OwnedCard> = emptyList(),
    val copies: Int = 0,
    val unique: Int = 0,
    val value: Double = 0.0,
    val sets: List<Pair<String, String>> = emptyList(),
    val subtypes: List<Pair<String, Int>> = emptyList(),
    val roleCounts: Map<Role, Int> = emptyMap(),
    val totalCopies: Int = 0,
    val loaded: Boolean = false,
)

class CollectionViewModel(private val repo: Repository) : ViewModel() {
    val filters = MutableStateFlow(Filters())
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    var busy by mutableStateOf<String?>(null)
        private set

    val ui: StateFlow<CollectionUi> = combine(repo.owned, filters, Prices.flow, repo.roles) { all, f, _, roles -> build(all, f, roles) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CollectionUi())

    val removals = MutableSharedFlow<Removed>(extraBufferCapacity = 8)

    fun update(change: (Filters) -> Filters) = filters.update(change)

    fun remove(cardId: String, name: String) {
        viewModelScope.launch {
            repo.removeEntry(cardId)?.let { removals.emit(Removed(name, it)) }
        }
    }

    fun restore(entry: EntryEntity) {
        viewModelScope.launch { repo.restoreEntry(entry) }
    }

    val undoable = MutableSharedFlow<Pair<String, List<EntryEntity>>>(extraBufferCapacity = 4)

    fun removeMany(ids: Set<String>) {
        viewModelScope.launch {
            val removed = repo.removeEntries(ids)
            if (removed.isNotEmpty()) undoable.emit("Removed ${removed.size} cards" to removed)
        }
    }

    fun foilMany(ids: Set<String>) {
        viewModelScope.launch {
            val before = repo.markFoil(ids)
            if (before.isEmpty()) messages.emit("Already foil") else undoable.emit("Marked ${before.size} as foil" to before)
        }
    }

    fun restoreMany(list: List<EntryEntity>) {
        viewModelScope.launch { repo.restoreEntries(list) }
    }

    fun addToDeck(deckId: Long, deckName: String, ids: Set<String>) {
        viewModelScope.launch {
            val n = repo.addCardsToDeck(deckId, ids)
            messages.emit("Added $n cards to $deckName")
        }
    }

    fun makeDeck(name: String, commander: Boolean, ids: Set<String>, commanders: List<String>, onDone: (Long) -> Unit) {
        viewModelScope.launch { onDone(repo.createDeckWith(name, commander, ids, commanders)) }
    }

    fun refreshPrices() = runBusy("Updating prices…") {
        repo.refreshPrices { done, total -> busy = "Updating prices… $done/$total" }
        "Prices updated"
    }

    fun export(resolver: ContentResolver, uri: Uri) = runBusy("Exporting…") {
        val shown = ui.value.cards
        val n = repo.exportCsv(resolver, uri, shown)
        if (filters.value.activeCount > 0 || filters.value.query.isNotBlank()) "Exported $n filtered cards" else "Exported $n cards"
    }

    fun import(resolver: ContentResolver, uri: Uri) = runBusy("Importing…") {
        val (ok, failed) = repo.importCsv(resolver, uri)
        if (failed == 0) "Imported $ok rows" else "Imported $ok rows. $failed not found."
    }

    private fun runBusy(label: String, block: suspend () -> String) {
        if (busy != null) return
        busy = label
        viewModelScope.launch {
            val message = try {
                block()
            } catch (e: Exception) {
                "Failed: ${e.message ?: "network error"}"
            }
            busy = null
            messages.emit(message)
        }
    }

    private fun build(all: List<OwnedCard>, f: Filters, roles: Map<String, Int>): CollectionUi {
        val sorted = applyFilters(all, f, roles)
        return CollectionUi(
            cards = sorted,
            copies = sorted.sumOf { it.total },
            unique = sorted.size,
            value = sorted.sumOf { it.value },
            sets = setsOf(all),
            subtypes = subtypeCounts(all.map { it.card }, f.types),
            roleCounts = roleCounts(all.map { it.card }, roles),
            totalCopies = all.sumOf { it.total },
            loaded = true,
        )
    }
}
