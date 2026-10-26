@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.mikerspp.mtglibrary.ui.collection

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Badge
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.ui.AddByNameDialog
import com.mikerspp.mtglibrary.data.total
import com.mikerspp.mtglibrary.syncClient
import com.mikerspp.mtglibrary.tradeStore
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.ui.Browse
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.ui.MakeDeckDialog
import com.mikerspp.mtglibrary.ui.PickDeckDialog
import com.mikerspp.mtglibrary.ui.canBeCommander
import com.mikerspp.mtglibrary.ui.ThemeDialog
import com.mikerspp.mtglibrary.ui.views.CardCollection
import com.mikerspp.mtglibrary.ui.views.CardItem
import com.mikerspp.mtglibrary.ui.views.ViewMenu
import com.mikerspp.mtglibrary.ui.views.rememberViewState
import com.mikerspp.mtglibrary.ui.CardRow
import com.mikerspp.mtglibrary.ui.SwipeToDelete
import com.mikerspp.mtglibrary.ui.appViewModel
import com.mikerspp.mtglibrary.ui.euro
import kotlinx.coroutines.launch

@Composable
fun CollectionScreen(onCard: (String) -> Unit, onSync: () -> Unit, onDeck: (Long) -> Unit) {
    val vm = appViewModel { CollectionViewModel(it) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val filters by vm.filters.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resolver = context.contentResolver
    val syncClient = context.syncClient
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    var addDialog by remember { mutableStateOf(false) }
    var themeDialog by remember { mutableStateOf(false) }
    val view = rememberViewState("library")
    var selection by remember { mutableStateOf(setOf<String>()) }
    var makeDeck by remember { mutableStateOf(false) }
    var pickDeck by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val decks by remember { context.repo.deckSummaries() }.collectAsStateWithLifecycle(emptyList())
    val locked by remember { context.tradeStore.locked }.collectAsStateWithLifecycle(emptyMap())
    val selecting = selection.isNotEmpty()
    val items = remember(ui.cards, selection, locked) {
        ui.cards.map {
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
    val toggle: (CardItem) -> Unit = { item ->
        val id = item.card.id
        selection = if (id in selection) selection - id else selection + id
    }
    val open: (CardItem) -> Unit = { item ->
        if (selecting) {
            toggle(item)
        } else {
            Browse.ids = items.map { it.card.id }
            onCard(item.card.id)
        }
    }
    BackHandler(enabled = selecting) { selection = emptySet() }
    LaunchedEffect(Unit) {
        vm.undoable.collect { (text, before) ->
            launch {
                val result = snackbar.showSnackbar(text, actionLabel = "Undo", duration = SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) vm.restoreMany(before)
            }
        }
    }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) {
        vm.removals.collect { r ->
            launch {
                val result = snackbar.showSnackbar("Removed ${r.name}", actionLabel = "Undo", duration = SnackbarDuration.Short)
                if (result == SnackbarResult.ActionPerformed) vm.restore(r.entry)
            }
        }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.export(resolver, uri)
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(resolver, uri)
    }

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text("${selection.size} selected") },
                    navigationIcon = {
                        IconButton(onClick = { selection = emptySet() }) { Icon(Icons.Default.Close, "Stop selecting") }
                    },
                    actions = {
                        TextButton(onClick = { selection = items.map { it.card.id }.toSet() }) { Text("Select all") }
                    },
                )
            } else TopAppBar(
                title = { Text("Library") },
                actions = {
                    if (syncClient.paired != null) {
                        IconButton(
                            onClick = { scope.launch { snackbar.showSnackbar(syncClient.sync(manual = true)) } },
                            enabled = !syncClient.syncing,
                        ) {
                            Icon(
                                Icons.Default.Sync,
                                "Sync with PC",
                                tint = if (syncClient.live) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            )
                        }
                    }
                    ViewMenu(view)
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.Default.SwapVert, "Sort") }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            Sort.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s.label) },
                                    onClick = {
                                        vm.update { it.copy(sort = s) }
                                        sortMenu = false
                                    },
                                    trailingIcon = { if (filters.sort == s) Icon(Icons.Default.Check, null) },
                                )
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Update prices") }, onClick = {
                                menu = false
                                vm.refreshPrices()
                            })
                            DropdownMenuItem(text = { Text("Export CSV") }, onClick = {
                                menu = false
                                exporter.launch("mtg-library.csv")
                            })
                            DropdownMenuItem(text = { Text("Import CSV") }, onClick = {
                                menu = false
                                importer.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream"))
                            })
                            DropdownMenuItem(text = { Text("Sync with PC") }, onClick = {
                                menu = false
                                onSync()
                            })
                            DropdownMenuItem(text = { Text("Theme") }, onClick = {
                                menu = false
                                themeDialog = true
                            })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!selecting) {
                FloatingActionButton(onClick = { addDialog = true }) { Icon(Icons.Default.Add, "Add by name") }
            }
        },
        bottomBar = {
            if (selecting) {
                Surface(tonalElevation = 3.dp) {
                    FlowRow(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        TextButton(onClick = { makeDeck = true }) { Text("New deck") }
                        TextButton(onClick = { pickDeck = true }) { Text("Add to deck") }
                        TextButton(onClick = {
                            vm.foilMany(selection)
                            selection = emptySet()
                        }) { Text("✦ Foil") }
                        TextButton(onClick = {
                            val chosen = selection
                            selection = emptySet()
                            scope.launch {
                                val n = context.tradeStore.markForTrade(chosen)
                                snackbar.showSnackbar("$n ${if (n == 1) "card" else "cards"} in your trade binder")
                            }
                        }) { Text("For trade") }
                        TextButton(
                            onClick = { confirmRemove = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Text("Remove") }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            vm.busy?.let { label ->
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(label, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
            }
            OutlinedTextField(
                value = filters.query,
                onValueChange = { q -> vm.update { it.copy(query = q) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Search by name") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    IconButton(onClick = { sheet = true }) {
                        BadgedBox(badge = { if (filters.activeCount > 0) Badge { Text("${filters.activeCount}") } }) {
                            Icon(Icons.Default.FilterList, "Filters")
                        }
                    }
                },
                singleLine = true,
            )
            Text(
                "${ui.copies} cards · ${ui.unique} unique · ${euro(ui.value)}",
                Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CardCollection(
                items = items,
                state = view,
                onOpen = open,
                onSelect = toggle,
                emptyText = when {
                    !ui.loaded -> null
                    ui.totalCopies == 0 -> "No cards yet. Use Scan, or + to add by name."
                    else -> "No cards match."
                },
            ) { item ->
                if (selecting) {
                    CardRow(item.card, item.quantity, item.foil, item.selected, onLongClick = { toggle(item) }, pending = item.pending, onClick = { open(item) })
                } else {
                    SwipeToDelete(onDelete = { vm.remove(item.card.id, item.card.name) }) {
                        CardRow(item.card, item.quantity, item.foil, onLongClick = { toggle(item) }, pending = item.pending, onClick = { open(item) })
                    }
                }
            }
        }
    }

    if (sheet) FilterSheet(filters, ui.sets, ui.creatureTypes, onChange = { f -> vm.update { f } }, onDismiss = { sheet = false })
    if (addDialog) AddByNameDialog(onDismiss = { addDialog = false })
    if (themeDialog) ThemeDialog(onDismiss = { themeDialog = false })
    if (makeDeck) {
        val chosen = selection
        var candidates by remember { mutableStateOf(emptyList<CardEntity>()) }
        LaunchedEffect(chosen) {
            candidates = context.repo.cardsFor(chosen).filter { canBeCommander(it) }.distinctBy { it.oracleId }
        }
        MakeDeckDialog(chosen.size, candidates, onDismiss = { makeDeck = false }) { name, commander, commanders ->
            vm.makeDeck(name, commander, chosen, commanders) { id ->
                makeDeck = false
                selection = emptySet()
                onDeck(id)
            }
        }
    }
    if (pickDeck) {
        PickDeckDialog(selection.size, decks.map { it.id.toString() to it.name }, onDismiss = { pickDeck = false }) { key ->
            val deck = decks.firstOrNull { it.id.toString() == key }
            if (deck != null) vm.addToDeck(deck.id, deck.name, selection)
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
            vm.removeMany(selection)
            selection = emptySet()
            confirmRemove = false
        }
    }
}

@Composable
private fun FilterSheet(
    f: Filters,
    sets: List<Pair<String, String>>,
    creatureTypes: List<Pair<String, Int>>,
    onChange: (Filters) -> Unit,
    onDismiss: () -> Unit,
) {
    var setMenu by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Label("Colors")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf('W' to "White", 'U' to "Blue", 'B' to "Black", 'R' to "Red", 'G' to "Green", 'C' to "Colorless").forEach { (c, label) ->
                    FilterChip(
                        selected = c in f.colors,
                        onClick = { onChange(f.copy(colors = f.colors.toggle(c))) },
                        label = { Text(label) },
                    )
                }
            }
            Label("Type")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                OutlinedButton(onClick = { setMenu = true }) {
                    Text(f.set?.let { code -> sets.firstOrNull { it.first == code }?.second ?: code.uppercase() } ?: "All sets")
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
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Printing not confirmed only", Modifier.weight(1f))
                Switch(checked = f.unconfirmed, onCheckedChange = { onChange(f.copy(unconfirmed = it)) })
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Foils only", Modifier.weight(1f))
                Switch(checked = f.foilOnly, onCheckedChange = { onChange(f.copy(foilOnly = it)) })
            }
            TextButton(onClick = { onChange(Filters(query = f.query, sort = f.sort)) }) { Text("Clear filters") }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

private fun Filters.withType(t: String): Filters {
    val next = types.toggle(t)
    return copy(types = next, creatureTypes = if ("Creature" in next) creatureTypes else emptySet())
}
