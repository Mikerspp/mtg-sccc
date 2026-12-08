@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.desktop.ui

import com.mikerspp.mtglibrary.ui.LocalShowTrend
import androidx.compose.runtime.CompositionLocalProvider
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
import com.mikerspp.mtglibrary.data.Filters
import com.mikerspp.mtglibrary.data.Sort
import com.mikerspp.mtglibrary.data.applyFilters
import com.mikerspp.mtglibrary.data.setsOf
import com.mikerspp.mtglibrary.data.subtypeCounts
import com.mikerspp.mtglibrary.ui.FilterFields
import com.mikerspp.mtglibrary.data.total
import com.mikerspp.mtglibrary.data.value
import com.mikerspp.mtglibrary.desktop.DesktopRepository
import com.mikerspp.mtglibrary.desktop.KeyMods
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.ui.MakeDeckDialog
import com.mikerspp.mtglibrary.ui.PickDeckDialog
import com.mikerspp.mtglibrary.ui.canBeCommander
import com.mikerspp.mtglibrary.ui.CardRow
import com.mikerspp.mtglibrary.data.format
import com.mikerspp.mtglibrary.data.price
import com.mikerspp.mtglibrary.data.Prices
import com.mikerspp.mtglibrary.data.DayValue
import com.mikerspp.mtglibrary.ui.ChartSeries
import com.mikerspp.mtglibrary.ui.BasicLandsPanel
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import com.mikerspp.mtglibrary.ui.PriceHistory
import com.mikerspp.mtglibrary.ui.VALUE_NOTE
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.mikerspp.mtglibrary.data.TagRole
import com.mikerspp.mtglibrary.data.roleCounts
import com.mikerspp.mtglibrary.ui.views.CardCollection
import com.mikerspp.mtglibrary.ui.views.CardItem
import com.mikerspp.mtglibrary.ui.views.ViewMenu
import com.mikerspp.mtglibrary.ui.views.rememberViewState
import kotlinx.coroutines.launch
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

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
    var valueDialog by remember { mutableStateOf(false) }
    var landsDialog by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val roles by repo.roles.collectAsState()
    val roleStatus by repo.roleStatus.collectAsState()
    val shown = remember(owned, filters, Prices.main, roles) { applyFilters(owned, filters, roles) }
    val roleCounts = remember(owned, roles) { roleCounts(owned.map { it.card }, roles) }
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
    val sets = remember(owned) { setsOf(owned) }
    val subtypes = remember(owned, filters.types) { subtypeCounts(owned.map { it.card }, filters.types) }
    val filtered = filters.activeCount > 0 || filters.query.isNotBlank()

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
        FilterPanel(filters, sets, subtypes, roleCounts, roleStatus, onChange = { filters = it })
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
                    placeholder = { Text(if (filters.rulesText) "Search name or rules text" else "Search by name") },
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
                ViewMenu(view, trendToggle = true)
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
                        DropdownMenuItem(text = { Text("Add basic lands") }, onClick = {
                            menu = false
                            landsDialog = true
                        })
                        DropdownMenuItem(text = { Text("Value history") }, onClick = {
                            menu = false
                            valueDialog = true
                        })
                        DropdownMenuItem(text = { Text(if (filtered) "Export filtered CSV" else "Export CSV") }, onClick = {
                            menu = false
                            val list = shown
                            val file = chooseFile("Export CSV", save = true, defaultName = "mtg-library.csv")
                            if (file != null) {
                                runBusy("Exporting…") {
                                    val n = repo.exportCsv(file, list)
                                    if (filtered) "Exported $n filtered cards" else "Exported $n cards"
                                }
                            }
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
                    "${shown.sumOf { it.total }} cards · ${shown.size} unique · ${format(shown.sumOf { it.value })}",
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
            CompositionLocalProvider(LocalShowTrend provides true) { CardCollection(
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
            } }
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
        MakeDeckDialog(chosen.size, candidates, onDismiss = { makeDeck = false }) { name, format, commanders ->
            val uid = repo.createDeckWith(name, format, chosen, commanders)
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
    if (valueDialog) ValueDialog(repo, onDismiss = { valueDialog = false })
    if (landsDialog) LandsDialog(repo, onDismiss = { landsDialog = false })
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
    subtypes: List<Pair<String, Int>>,
    roleCounts: Map<TagRole, Int>,
    roleStatus: String?,
    onChange: (Filters) -> Unit,
) {
    Column(
        Modifier
            .width(250.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text("Filters", style = MaterialTheme.typography.titleMedium)
        FilterFields(f, sets, subtypes, roleCounts, roleStatus, onChange)
    }
}

@Composable
private fun ValueDialog(repo: DesktopRepository, onDismiss: () -> Unit) {
    val owned by repo.owned.collectAsState()
    val version by repo.prices.version.collectAsState()
    val money = Prices.main
    var series by remember { mutableStateOf<List<DayValue>?>(null) }
    LaunchedEffect(owned, version, money) {
        series = withContext(Dispatchers.Default) { repo.libraryValueHistory(money) }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp, modifier = Modifier.width(720.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Library value", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                }
                val s = series
                if (s == null) LinearProgressIndicator() else PriceHistory("Value over time", listOf(ChartSeries("Library", s)), money)
                Text(VALUE_NOTE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "Prices are saved once a day while this app or the phone app runs with internet. Phone and PC share them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LandsDialog(repo: DesktopRepository, onDismiss: () -> Unit) {
    val owned by repo.owned.collectAsState()
    val counts = remember(owned) { owned.associate { it.card.id to it.quantity + it.foilQuantity } }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp, modifier = Modifier.width(620.dp).height(720.dp)) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Add basic lands", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                }
                BasicLandsPanel(
                    owned = counts,
                    load = { repo.basicLandPrints(it) },
                    onAdd = { batch, foil -> repo.addPrintings(batch, foil) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
