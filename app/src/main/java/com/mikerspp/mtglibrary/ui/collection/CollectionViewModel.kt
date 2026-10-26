package com.mikerspp.mtglibrary.ui.collection

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mikerspp.mtglibrary.data.EntryEntity
import com.mikerspp.mtglibrary.data.creatureTypeCounts
import com.mikerspp.mtglibrary.data.matchesColors
import com.mikerspp.mtglibrary.data.matchesCreatureTypes
import com.mikerspp.mtglibrary.data.OwnedCard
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

enum class Sort(val label: String) {
    NAME("Name"),
    PRICE("Price"),
    MANA("Mana value"),
    RECENT("Recently added"),
    SET("Set"),
}

val CARD_TYPES = listOf("Creature", "Instant", "Sorcery", "Artifact", "Enchantment", "Planeswalker", "Land", "Battle")

data class Filters(
    val query: String = "",
    val colors: Set<Char> = emptySet(),
    val types: Set<String> = emptySet(),
    val creatureTypes: Set<String> = emptySet(),
    val mana: Int? = null,
    val set: String? = null,
    val unconfirmed: Boolean = false,
    val legendary: Boolean = false,
    val foilOnly: Boolean = false,
    val sort: Sort = Sort.NAME,
) {
    val activeCount: Int
        get() = listOf(
            colors.isNotEmpty(), types.isNotEmpty(), creatureTypes.isNotEmpty(), legendary, mana != null, set != null, unconfirmed, foilOnly,
        ).count { it }
}

data class Removed(val name: String, val entry: EntryEntity)

data class CollectionUi(
    val cards: List<OwnedCard> = emptyList(),
    val copies: Int = 0,
    val unique: Int = 0,
    val value: Double = 0.0,
    val sets: List<Pair<String, String>> = emptyList(),
    val creatureTypes: List<Pair<String, Int>> = emptyList(),
    val totalCopies: Int = 0,
    val loaded: Boolean = false,
)

class CollectionViewModel(private val repo: Repository) : ViewModel() {
    val filters = MutableStateFlow(Filters())
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    var busy by mutableStateOf<String?>(null)
        private set

    val ui: StateFlow<CollectionUi> = combine(repo.owned, filters) { all, f -> build(all, f) }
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
        "Exported ${repo.exportCsv(resolver, uri)} cards"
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

    private fun build(all: List<OwnedCard>, f: Filters): CollectionUi {
        val q = f.query.trim()
        val mana = f.mana
        val list = all.filter { o ->
            val c = o.card
            (q.isEmpty() || c.name.contains(q, ignoreCase = true)) &&
                matchesColors(c.colors, f.colors) &&
                (f.types.isEmpty() || f.types.any { c.typeLine.contains(it, ignoreCase = true) }) &&
                matchesCreatureTypes(c.typeLine, f.creatureTypes) &&
                (mana == null || (if (mana >= 7) c.cmc >= 7 else c.cmc.toInt() == mana)) &&
                (f.set == null || c.setCode == f.set) &&
                (!f.legendary || c.typeLine.contains("Legendary", ignoreCase = true)) &&
                (!f.unconfirmed || !o.printingChosen) &&
                (!f.foilOnly || o.foilQuantity > 0)
        }
        val sorted = when (f.sort) {
            Sort.NAME -> list.sortedBy { it.card.name.lowercase() }
            Sort.PRICE -> list.sortedByDescending { it.card.priceEur ?: 0.0 }
            Sort.MANA -> list.sortedWith(compareBy({ it.card.cmc }, { it.card.name.lowercase() }))
            Sort.RECENT -> list.sortedByDescending { it.addedAt }
            Sort.SET -> list.sortedWith(compareBy({ it.card.setName }, { it.card.collectorNumber.padStart(6, '0') }))
        }
        return CollectionUi(
            cards = sorted,
            copies = sorted.sumOf { it.total },
            unique = sorted.size,
            value = sorted.sumOf { it.value },
            sets = all.map { it.card.setCode to it.card.setName }.distinct().sortedBy { it.second },
            creatureTypes = creatureTypeCounts(all.map { it.card }),
            totalCopies = all.sumOf { it.total },
            loaded = true,
        )
    }
}
