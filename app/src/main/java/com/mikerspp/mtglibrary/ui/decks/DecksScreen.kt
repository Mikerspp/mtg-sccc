@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.ui.decks

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.data.BOARD_MAIN
import com.mikerspp.mtglibrary.data.BOARD_SIDE
import com.mikerspp.mtglibrary.data.DeckFormat
import com.mikerspp.mtglibrary.data.DeckReport
import com.mikerspp.mtglibrary.data.FORMAT_NORMAL
import com.mikerspp.mtglibrary.data.deckText
import com.mikerspp.mtglibrary.data.isCommander
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.tradeStore
import com.mikerspp.mtglibrary.ui.AddCardsPanel
import com.mikerspp.mtglibrary.ui.BoardChips
import com.mikerspp.mtglibrary.ui.Browse
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.ui.DeckRow
import com.mikerspp.mtglibrary.ui.DeckSummaryLine
import com.mikerspp.mtglibrary.ui.FormatDialog
import com.mikerspp.mtglibrary.ui.MissingDialog
import com.mikerspp.mtglibrary.ui.NameDialog
import com.mikerspp.mtglibrary.ui.NewDeckDialog
import com.mikerspp.mtglibrary.ui.colorBrush
import com.mikerspp.mtglibrary.ui.deckCardItems
import com.mikerspp.mtglibrary.ui.searchDeckItems
import com.mikerspp.mtglibrary.ui.views.CardCollection
import com.mikerspp.mtglibrary.ui.views.CardItem
import com.mikerspp.mtglibrary.ui.views.ViewMenu
import com.mikerspp.mtglibrary.ui.views.rememberViewState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DecksScreen(onDeck: (Long) -> Unit, onImport: () -> Unit, onIdeas: () -> Unit) {
    val repo = LocalContext.current.repo
    val decks by remember { repo.deckSummaries() }.collectAsStateWithLifecycle(emptyList())
    var create by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Decks") },
                actions = {
                    TextButton(onClick = onIdeas) {
                        Icon(Icons.Default.Lightbulb, null)
                        Text("Ideas", Modifier.padding(start = 4.dp))
                    }
                    TextButton(onClick = onImport) {
                        Icon(Icons.Default.Download, null)
                        Text("Import", Modifier.padding(start = 4.dp))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { create = true }) { Icon(Icons.Default.Add, "New deck") }
        },
    ) { padding ->
        LazyColumn(
            Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(bottom = 88.dp),
        ) {
            if (decks.isEmpty()) {
                item { Text("No decks yet. Tap + to create one.", Modifier.padding(24.dp)) }
            }
            items(decks, key = { it.id }) { d ->
                val hasCommander = d.isCommander && d.identity.isNotEmpty()
                val tint = if (hasCommander) {
                    Modifier
                        .background(MaterialTheme.colorScheme.surface)
                        .background(colorBrush(d.identity, 0.25f))
                } else {
                    Modifier
                }
                val format = DeckFormat.of(d.format)
                ListItem(
                    modifier = tint.clickable { onDeck(d.id) },
                    colors = ListItemDefaults.colors(containerColor = if (hasCommander) Color.Transparent else MaterialTheme.colorScheme.surface),
                    headlineContent = { Text(d.name) },
                    supportingContent = {
                        Text(if (d.isCommander) "Commander · ${d.total}/100" else "${format.label} · ${d.total} cards")
                    },
                    trailingContent = {
                        Column(horizontalAlignment = Alignment.End) {
                            when {
                                d.missing > 0 -> Text("${d.missing} missing", color = MaterialTheme.colorScheme.error)
                                d.total > 0 -> Text("Complete", color = MaterialTheme.colorScheme.primary)
                            }
                            if (d.shared > 0) Text("${d.shared} shared", color = MaterialTheme.colorScheme.error)
                        }
                    },
                )
            }
        }
    }

    if (create) {
        NewDeckDialog(onDismiss = { create = false }, suggestCommanders = { repo.commanderSuggestions(it) }) { name, format, commanders ->
            val id = repo.createDeckNamed(name, format, commanders)
            create = false
            onDeck(id)
        }
    }
}

@Composable
fun DeckScreen(
    deckId: Long,
    onBack: () -> Unit,
    onCard: (String) -> Unit,
    onScan: () -> Unit,
    onDeck: (Long) -> Unit,
    onDashboard: () -> Unit,
    onPlaytest: () -> Unit,
) {
    val context = LocalContext.current
    val repo = context.repo
    val scope = rememberCoroutineScope()
    val deck by remember { repo.deckFlow(deckId) }.collectAsStateWithLifecycle(null)
    val lines by remember { repo.deckLines(deckId) }.collectAsStateWithLifecycle(emptyList())
    val view = rememberViewState("deck")
    var board by rememberSaveable { mutableStateOf(BOARD_MAIN) }
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var formatDialog by remember { mutableStateOf(false) }
    var missing by remember { mutableStateOf(false) }

    val d = deck
    val report = remember(lines, d) { DeckReport(lines, d?.format ?: FORMAT_NORMAL, d?.commander1, d?.commander2) }
    val pending = remember(lines) { lines.filter { it.card.legalities.isEmpty() }.map { it.card.id }.toSet() }
    LaunchedEffect(pending) {
        if (pending.isEmpty()) return@LaunchedEffect
        delay(500)
        try {
            repo.refreshCards(pending, background = true)
        } catch (e: Exception) {
            Unit
        }
    }

    val (allPinned, allItems) = deckCardItems(report, board)
    val (pinned, items) = searchDeckItems(allPinned, allItems, query)
    val byKey = report.board(board).associateBy { it.card.oracleId }
    val headerTint = if (report.hasCommander) {
        Modifier
            .background(MaterialTheme.colorScheme.surface)
            .background(colorBrush(report.identity, 0.3f))
    } else {
        Modifier
    }

    val open: (CardItem) -> Unit = { clicked ->
        Browse.ids = ((pinned?.second ?: emptyList()) + items).map { it.card.id }
        onCard(clicked.card.id)
    }

    Scaffold(
        topBar = {
            Column(headerTint) {
                TopAppBar(
                    colors = if (report.hasCommander) TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent) else TopAppBarDefaults.topAppBarColors(),
                    title = { Text(d?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    },
                    actions = {
                        IconButton(onClick = {
                            searching = !searching
                            if (!searching) query = ""
                        }) { Icon(if (searching) Icons.Default.SearchOff else Icons.Default.Search, "Search this deck") }
                        IconButton(onClick = onDashboard) { Icon(Icons.Default.Insights, "Dashboard") }
                        IconButton(onClick = onScan) { Icon(Icons.Default.CameraAlt, "Scan into this deck") }
                        ViewMenu(view)
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            val close = { menu = false }
                            MenuEntry("Dashboard", close) { onDashboard() }
                            MenuEntry("Playtest", close) { onPlaytest() }
                            MenuEntry("Missing cards", close) { missing = true }
                            MenuEntry("Export", close) {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, d?.name ?: "Deck")
                                    putExtra(Intent.EXTRA_TEXT, deckText(report))
                                }
                                context.startActivity(Intent.createChooser(intent, "Export deck"))
                            }
                            MenuEntry("Format…", close) { formatDialog = true }
                            MenuEntry("Rename", close) { rename = true }
                            MenuEntry("Duplicate", close) { scope.launch { repo.duplicateDeck(deckId)?.let(onDeck) } }
                            MenuEntry("Delete deck", close) { delete = true }
                        }
                    },
                )
                DeckSummaryLine(
                    report,
                    onMissing = { missing = true },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
                )
                if (searching) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search this deck") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear") }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    )
                }
                BoardChips(report, board, { board = it }, Modifier.padding(horizontal = 16.dp))
                if (report.commanderFormat && !report.hasCommander) {
                    Text(
                        "Open a card in this deck and tap Set as commander.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    )
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { add = true }) { Icon(Icons.Default.Add, "Add cards") }
        },
    ) { padding ->
        CardCollection(
            items = items,
            state = view,
            onOpen = open,
            modifier = Modifier.padding(padding),
            pinned = pinned,
            listSections = true,
            emptyText = when {
                query.isNotBlank() && report.board(board).isNotEmpty() -> "No cards here match \"${query.trim()}\"."
                board == BOARD_MAIN -> "Empty deck. Tap + to add cards, or scan."
                board == BOARD_SIDE -> "Sideboard is empty. Tap + to add cards."
                else -> "Nothing here. Tap + to add cards you are considering."
            },
        ) { cardItem ->
            val line = byKey[cardItem.key]
            if (line != null) {
                DeckRow(
                    line = line,
                    report = report,
                    showType = false,
                    onClick = { open(cardItem) },
                    onQuantity = { q -> scope.launch { repo.setDeckQuantity(deckId, line.card.oracleId, line.card.id, q, line.board) } },
                )
            }
        }
    }

    if (rename) {
        NameDialog("Rename deck", d?.name ?: "", onDismiss = { rename = false }) { name ->
            scope.launch {
                repo.renameDeck(deckId, name)
                rename = false
            }
        }
    }
    if (delete) {
        ConfirmDialog(
            title = "Delete deck?",
            text = "Cards stay in your library.",
            confirm = "Delete",
            onDismiss = { delete = false },
        ) {
            scope.launch {
                repo.deleteDeck(deckId)
                delete = false
                onBack()
            }
        }
    }
    if (formatDialog) {
        FormatDialog(report.format, onDismiss = { formatDialog = false }) { f ->
            scope.launch { repo.setFormat(deckId, f.id) }
            formatDialog = false
        }
    }
    if (missing) {
        MissingDialog(report, onDismiss = { missing = false }) { cards ->
            cards.forEach { context.tradeStore.addWant(it) }
        }
    }
    if (add) {
        val owned by remember { repo.owned }.collectAsStateWithLifecycle(emptyList())
        Dialog(onDismissRequest = { add = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                AddCardsPanel(
                    owned = owned,
                    report = report,
                    board = board,
                    search = { repo.searchCards(it) },
                    onAdd = { c -> scope.launch { repo.addToDeck(deckId, c, 1, board) } },
                    onClose = { add = false },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun MenuEntry(label: String, close: () -> Unit, action: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, onClick = {
        close()
        action()
    })
}
