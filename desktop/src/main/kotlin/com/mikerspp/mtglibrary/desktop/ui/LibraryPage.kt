@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.OwnedCard
import com.mikerspp.mtglibrary.data.creatureTypeCounts
import com.mikerspp.mtglibrary.data.matchesColors
import com.mikerspp.mtglibrary.data.matchesCreatureTypes
import com.mikerspp.mtglibrary.data.total
import com.mikerspp.mtglibrary.data.value
import com.mikerspp.mtglibrary.desktop.DesktopRepository
import com.mikerspp.mtglibrary.desktop.KeyMods
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.ui.MakeDeckDialog
import com.mikerspp.mtglibrary.ui.PickDeckDialog
import com.mikerspp.mtglibrary.ui.canBeCommander
import com.mikerspp.mtglibrary.ui.CardRow
import com.mikerspp.mtglibrary.ui.euro
import com.mikerspp.mtglibrary.ui.views.CardCollection
import com.mikerspp.mtglibrary.ui.views.CardItem
import com.mikerspp.mtglibrary.ui.views.ViewMenu
import com.mikerspp.mtglibrary.ui.views.rememberViewState
import kotlinx.coroutines.launch
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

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
)

fun applyFilters(all: List<OwnedCard>, f: Filters): List<OwnedCard> {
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
    return when (f.sort) {
        Sort.NAME -> list.sortedBy { it.card.name.lowercase() }
        Sort.PRICE -> list.sortedByDescending { it.value / maxOf(it.total, 1) }
        Sort.MANA -> list.sortedWith(compareBy({ it.card.cmc }, { it.card.name.lowercase() }))
        Sort.RECENT -> list.sortedByDescending { it.addedAt }
        Sort.SET -> list.sortedWith(compareBy({ it.card.setName }, { it.card.collectorNumber.padStart(6, '0') }))
    }
}

fun chooseFile(title: String, save: Boolean, defaultName: String? = null): File? {
    val dialog = FileDialog(null as Frame?, title, if (save) FileDialog.SAVE else FileDialog.LOAD)
    if (defaultName != null) dialog.file = defaultName
    dialog.isVisible = true
    val name = dialog.file ?: return null
    return File(dialog.directory, name)
}

@Composable
fun LibraryPage(repo: DesktopRepository, onOpenDeck: (String) -> Unit) {
    val owned by repo.owned.collectAsState()
    var filters by remember { mutableStateOf(Filters()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var addDialog by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val view = rememberViewState("library")

    val decks by repo.decks.collectAsState()
    val locked by repo.locked.collectAsState()
    var selection by remember { mutableStateOf(setOf<String>()) }
    var anchor by remember { mutableStateOf<String?>(null) }
    var makeDeck by remember { mutableStateOf(false) }
    var pickDeck by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val shown = remember(owned, filters) { applyFilters(owned, filters) }
    val selecting = selection.isNotEmpty()
    val items = remember(shown, selection, locked) {
        shown.map {
            CardItem(
                it.card.id,
                it.card,
                it.total,
                foil = it.foilQuantity,
                selected = it.card.id in selection,
                pending = locked[it.card.id] ?: 0,
            )
        }
    }
    val ids = remember(items) { items.map { it.card.id } }

    fun toggle(id: String) {
        selection = if (id in selection) selection - id else selection + id
        anchor = id
    }

    fun click(item: CardItem) {
        val id = item.card.id
        val a = anchor?.let { ids.indexOf(it) } ?: -1
        val b = ids.indexOf(id)
        when {
            KeyMods.shift && a >= 0 && b >= 0 -> {
                selection = selection + ids.subList(minOf(a, b), maxOf(a, b) + 1)
                anchor = id
            }
            KeyMods.ctrl || selecting -> toggle(id)
            else -> selected = id
        }
    }
    val sets = remember(owned) { owned.map { it.card.setCode to it.card.setName }.distinct().sortedBy { it.second } }
    val creatureTypes = remember(owned) { creatureTypeCounts(owned.map { it.card }) }

    fun runBusy(label: String, block: suspend () -> String) {
        if (busy != null) return
        busy = label
        scope.launch {
            message = try {
                block()
            } catch (e: Exception) {
                "Failed: ${e.message ?: "network error"}"
            }
            busy = null
        }
    }

    Row(Modifier.fillMaxHeight()) {
        FilterPanel(filters, sets, creatureTypes, onChange = { filters = it })
        VerticalDivider()
        Column(Modifier.weight(1f).fillMaxHeight()) {
            if (selecting) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = { selection = emptySet() }) { Icon(Icons.Default.Close, "Stop selecting") }
                    Text("${selection.size} selected", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { selection = ids.toSet() }) { Text("Select all ${ids.size}") }
                    Spacer(Modifier.weight(1f))
                    FilledTonalButton(onClick = { makeDeck = true }) { Text("New deck") }
                    FilledTonalButton(onClick = { pickDeck = true }) { Text("Add to deck") }
                    OutlinedButton(onClick = {
                        val before = repo.markFoil(selection)
                        selection = emptySet()
                        undo = if (before.isEmpty()) null else "Marked ${before.size} as foil" to { repo.restoreEntries(before) }
                        message = if (before.isEmpty()) "Already foil" else null
                    }) { Text("✦ Mark foil") }
                    OutlinedButton(onClick = {
                        val n = repo.markForTrade(selection)
                        selection = emptySet()
                        undo = null
                        message = "$n ${if (n == 1) "card" else "cards"} in your trade binder"
                    }) { Text("For trade") }
                    TextButton(
                        onClick = { confirmRemove = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Remove") }
                }
            } else Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = filters.query,
                    onValueChange = { filters = filters.copy(query = it) },
                    placeholder = { Text("Search by name") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Box {
                    IconButton(onClick = { sortMenu = true }) { Icon(Icons.Default.SwapVert, "Sort") }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        Sort.entries.forEach { s ->
                            DropdownMenuItem(
                                text = { Text(s.label) },
                                trailingIcon = { if (filters.sort == s) Icon(Icons.Default.Check, null) },
                                onClick = {
                                    filters = filters.copy(sort = s)
                                    sortMenu = false
                                },
                            )
                        }
                    }
                }
                ViewMenu(view)
                FilledTonalButton(onClick = { addDialog = true }) {
                    Icon(Icons.Default.Add, null)
                    Text("Add card", Modifier.padding(start = 6.dp))
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Update prices") }, onClick = {
                            menu = false
                            runBusy("Updating prices…") {
                                repo.refreshPrices { done, total -> busy = "Updating prices… $done/$total" }
                                "Prices updated"
                            }
                        })
                        DropdownMenuItem(text = { Text("Export CSV") }, onClick = {
                            menu = false
                            val file = chooseFile("Export CSV", save = true, defaultName = "mtg-library.csv")
                            if (file != null) runBusy("Exporting…") { "Exported ${repo.exportCsv(file)} cards" }
                        })
                        DropdownMenuItem(text = { Text("Import CSV") }, onClick = {
                            menu = false
                            val file = chooseFile("Import CSV", save = false)
                            if (file != null) {
                                runBusy("Importing…") {
                                    val (ok, failed) = repo.importCsv(file)
                                    if (failed == 0) "Imported $ok rows" else "Imported $ok rows. $failed not found."
                                }
                            }
                        })
                    }
                }
            }
            busy?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${shown.sumOf { it.total }} cards · ${shown.size} unique · ${euro(shown.sumOf { it.value })}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                message?.let {
                    Text("   $it", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                undo?.let { (text, action) ->
                    Text("   $text", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    TextButton(onClick = {
                        action()
                        undo = null
                    }) { Text("Undo") }
                }
                if (!selecting && items.isNotEmpty()) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Ctrl-click to select · Shift-click for a range",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            CardCollection(
                items = items,
                state = view,
                onOpen = { click(it) },
                onSelect = { toggle(it.card.id) },
                emptyText = if (owned.isEmpty()) "No cards yet. Scan on the phone and sync, or use Add card." else "No cards match.",
                bottomPadding = 16.dp,
            ) { item ->
                CardRow(
                    item.card,
                    item.quantity,
                    item.foil,
                    item.selected,
                    onLongClick = { toggle(item.card.id) },
                    pending = item.pending,
                    onClick = { click(item) },
                )
            }
        }
        selected?.let { id ->
            VerticalDivider()
            CardDetail(
                repo = repo,
                cardId = id,
                ids = items.map { it.card.id },
                deckUid = null,
                onSelect = { selected = it },
                onClose = { selected = null },
            )
        }
    }

    if (addDialog) {
        AddByNameDialog(repo, onDismiss = { addDialog = false }) { name -> repo.addByName(name) }
    }
    if (makeDeck) {
        val chosen = selection
        val candidates = remember(chosen) {
            chosen.mapNotNull { repo.lib.value.cards[it] }.filter { canBeCommander(it) }.distinctBy { it.oracleId }
        }
        MakeDeckDialog(chosen.size, candidates, onDismiss = { makeDeck = false }) { name, commander, commanders ->
            val uid = repo.createDeckWith(name, commander, chosen, commanders)
            makeDeck = false
            selection = emptySet()
            onOpenDeck(uid)
        }
    }
    if (pickDeck) {
        PickDeckDialog(selection.size, decks.map { it.uid to it.name }, onDismiss = { pickDeck = false }) { uid ->
            val n = repo.addCardsToDeck(uid, selection)
            message = "Added $n cards to ${decks.firstOrNull { it.uid == uid }?.name ?: "deck"}"
            pickDeck = false
            selection = emptySet()
        }
    }
    if (confirmRemove) {
        ConfirmDialog(
            title = "Remove ${selection.size} cards?",
            text = "All copies of the selected cards leave your library. You can undo right after.",
            confirm = "Remove",
            onDismiss = { confirmRemove = false },
        ) {
            val before = repo.removeEntries(selection)
            selection = emptySet()
            confirmRemove = false
            message = null
            undo = "Removed ${before.size} cards" to { repo.restoreEntries(before) }
        }
    }
}

@Composable
private fun FilterPanel(
    f: Filters,
    sets: List<Pair<String, String>>,
    creatureTypes: List<Pair<String, Int>>,
    onChange: (Filters) -> Unit,
) {
    var setMenu by remember { mutableStateOf(false) }
    Column(
        Modifier
            .width(250.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Filters", style = MaterialTheme.typography.titleMedium)
        Label("Colors")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf('W' to "White", 'U' to "Blue", 'B' to "Black", 'R' to "Red", 'G' to "Green", 'C' to "Colorless").forEach { (c, label) ->
                FilterChip(
                    selected = c in f.colors,
                    onClick = { onChange(f.copy(colors = f.colors.toggle(c))) },
                    label = { Text(label) },
                )
            }
        }
        Label("Type")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = f.legendary,
                onClick = { onChange(f.copy(legendary = !f.legendary)) },
                label = { Text("Legendary") },
            )
            CARD_TYPES.forEach { t ->
                FilterChip(
                    selected = t in f.types,
                    onClick = { onChange(f.withType(t)) },
                    label = { Text(t) },
                )
            }
        }
        if ("Creature" in f.types && creatureTypes.isNotEmpty()) {
            Label("Creature type")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                creatureTypes.forEach { (t, n) ->
                    FilterChip(
                        selected = t in f.creatureTypes,
                        onClick = { onChange(f.copy(creatureTypes = f.creatureTypes.toggle(t))) },
                        label = { Text("$t $n") },
                    )
                }
            }
        }
        Label("Mana value")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (0..7).forEach { n ->
                FilterChip(
                    selected = f.mana == n,
                    onClick = { onChange(f.copy(mana = if (f.mana == n) null else n)) },
                    label = { Text(if (n == 7) "7+" else "$n") },
                )
            }
        }
        Label("Set")
        Box {
            OutlinedButton(onClick = { setMenu = true }, modifier = Modifier.fillMaxWidth()) {
                Text(f.set?.let { code -> sets.firstOrNull { it.first == code }?.second ?: code.uppercase() } ?: "All sets", maxLines = 1)
            }
            DropdownMenu(expanded = setMenu, onDismissRequest = { setMenu = false }) {
                DropdownMenuItem(text = { Text("All sets") }, onClick = {
                    onChange(f.copy(set = null))
                    setMenu = false
                })
                sets.forEach { (code, name) ->
                    DropdownMenuItem(text = { Text("$name (${code.uppercase()})") }, onClick = {
                        onChange(f.copy(set = code))
                        setMenu = false
                    })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Printing not confirmed", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = f.unconfirmed, onCheckedChange = { onChange(f.copy(unconfirmed = it)) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Foils only", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = f.foilOnly, onCheckedChange = { onChange(f.copy(foilOnly = it)) })
        }
        TextButton(onClick = { onChange(Filters(query = f.query, sort = f.sort)) }) { Text("Clear filters") }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

private fun Filters.withType(t: String): Filters {
    val next = types.toggle(t)
    return copy(types = next, creatureTypes = if ("Creature" in next) creatureTypes else emptySet())
}
