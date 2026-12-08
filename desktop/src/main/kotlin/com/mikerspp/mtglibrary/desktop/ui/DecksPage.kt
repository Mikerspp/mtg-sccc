package com.mikerspp.mtglibrary.desktop.ui

import androidx.compose.foundation.background
import com.mikerspp.mtglibrary.ui.DeckIdeasPanel
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mikerspp.mtglibrary.data.BOARD_MAIN
import com.mikerspp.mtglibrary.data.BOARD_MAYBE
import com.mikerspp.mtglibrary.data.BOARD_SIDE
import com.mikerspp.mtglibrary.data.DeckFormat
import com.mikerspp.mtglibrary.data.DeckReport
import com.mikerspp.mtglibrary.data.deckText
import com.mikerspp.mtglibrary.desktop.DesktopRepository
import com.mikerspp.mtglibrary.ui.AddCardsPanel
import com.mikerspp.mtglibrary.ui.BoardChips
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.ui.DeckRow
import com.mikerspp.mtglibrary.ui.DeckDashboard
import com.mikerspp.mtglibrary.ui.PlaytestState
import com.mikerspp.mtglibrary.ui.PlaytestTable
import com.mikerspp.mtglibrary.data.deckForPlaytest
import com.mikerspp.mtglibrary.ui.DeckSummaryLine
import com.mikerspp.mtglibrary.ui.FormatDialog
import com.mikerspp.mtglibrary.ui.ImportDeckPanel
import com.mikerspp.mtglibrary.ui.MissingDialog
import com.mikerspp.mtglibrary.ui.NameDialog
import com.mikerspp.mtglibrary.ui.NewDeckDialog
import com.mikerspp.mtglibrary.ui.colorBrush
import com.mikerspp.mtglibrary.ui.deckCardItems
import com.mikerspp.mtglibrary.ui.searchDeckItems
import com.mikerspp.mtglibrary.ui.views.CardCollection
import com.mikerspp.mtglibrary.ui.views.ViewMenu
import com.mikerspp.mtglibrary.ui.views.rememberViewState
import kotlinx.coroutines.delay

@Composable
fun DecksPage(repo: DesktopRepository, open: String? = null, onOpened: () -> Unit = {}) {
    val decks by repo.decks.collectAsState()
    var selected by remember { mutableStateOf(open) }
    LaunchedEffect(open) {
        if (open != null) {
            selected = open
            onOpened()
        }
    }
    var create by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var ideas by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(290.dp).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Decks", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { importing = true }) {
                    Icon(Icons.Default.Download, null)
                    Text("Import", Modifier.padding(start = 4.dp))
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = { create = true }) {
                    Icon(Icons.Default.Add, null)
                    Text("New", Modifier.padding(start = 4.dp))
                }
            }
            OutlinedButton(onClick = { ideas = true }, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                Icon(Icons.Default.Lightbulb, null)
                Text("Deck ideas from my library", Modifier.padding(start = 6.dp))
            }
            LazyColumn(Modifier.fillMaxSize()) {
                if (decks.isEmpty()) item { Text("No decks yet.", Modifier.padding(16.dp)) }
                items(decks, key = { it.uid }) { d ->
                    val tinted = d.isCommander && d.identity.isNotEmpty()
                    val active = d.uid == selected
                    ListItem(
                        modifier = Modifier
                            .background(if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                            .then(if (tinted) Modifier.background(colorBrush(d.identity, 0.25f)) else Modifier)
                            .clickable { selected = d.uid },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Text(if (d.isCommander) "Commander · ${d.total}/100" else "${DeckFormat.of(d.format).label} · ${d.total} cards")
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
        VerticalDivider()
        val uid = selected
        if (uid != null && decks.any { it.uid == uid }) {
            DeckDetail(repo, uid, onDeleted = { selected = null }, onOpen = { selected = it })
        } else {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text("Pick a deck, or create one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (ideas) {
        val owned by repo.owned.collectAsState()
        val lib by repo.lib.collectAsState()
        val uses = remember(lib) { lib.deckCards.values.groupBy { it.oracleId }.mapValues { (_, l) -> l.map { it.deckUid }.distinct().size } }
        Dialog(onDismissRequest = { ideas = false }) {
            Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp, modifier = Modifier.width(820.dp).height(820.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Deck ideas", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { ideas = false }) { Icon(Icons.Default.Close, "Close") }
                    }
                    DeckIdeasPanel(
                        owned = owned,
                        deckUses = uses,
                        loadCombos = { cards -> repo.spellbook.libraryCombos(cards) },
                        onCreate = { name, format, ids, commander ->
                            selected = repo.createDeckWith(name, format.id, ids, listOfNotNull(commander))
                            ideas = false
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
    if (importing) {
        Dialog(onDismissRequest = { importing = false }) {
            Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp, modifier = Modifier.width(620.dp).height(760.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Import deck", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { importing = false }) { Icon(Icons.Default.Close, "Close") }
                    }
                    ImportDeckPanel(
                        service = repo.importService,
                        save = { plan, own -> repo.importDeck(plan, own) },
                        onDone = { uid ->
                            importing = false
                            selected = uid
                        },
                    )
                }
            }
        }
    }
    if (create) {
        NewDeckDialog(onDismiss = { create = false }, suggestCommanders = { repo.commanderSuggestions(it) }) { name, format, commanders ->
            selected = repo.createDeckNamed(name, format, commanders)
            create = false
        }
    }
}

@Composable
private fun RowScope.DeckDetail(repo: DesktopRepository, uid: String, onDeleted: () -> Unit, onOpen: (String) -> Unit) {
    val lib by repo.lib.collectAsState()
    val owned by repo.owned.collectAsState()
    val lines by remember(uid) { repo.deckLines(uid) }.collectAsState(emptyList())
    val deck = lib.decks[uid] ?: return
    val view = rememberViewState("deck")
    val clipboard = LocalClipboardManager.current
    var board by remember(uid) { mutableStateOf(BOARD_MAIN) }
    var selectedCard by remember(uid) { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    var query by remember(uid) { mutableStateOf("") }
    var formatDialog by remember { mutableStateOf(false) }
    var dashboard by remember(uid) { mutableStateOf(false) }
    var playtest by remember(uid) { mutableStateOf<PlaytestState?>(null) }
    var missing by remember { mutableStateOf(false) }
    var message by remember(uid) { mutableStateOf<String?>(null) }

    val report = remember(lines, deck) { DeckReport(lines, deck.format, deck.commander1, deck.commander2) }
    val pending = remember(lines) { lines.filter { it.card.legalities.isEmpty() }.map { it.card.id }.toSet() }
    LaunchedEffect(pending) {
        if (pending.isEmpty()) return@LaunchedEffect
        delay(500)
        try {
            repo.refreshCards(pending)
        } catch (e: Exception) {
            Unit
        }
    }

    val (allPinned, allItems) = deckCardItems(report, board)
    val (pinned, items) = searchDeckItems(allPinned, allItems, query)
    val byKey = report.board(board).associateBy { it.card.oracleId }
    val ordered = (pinned?.second.orEmpty() + items).map { it.card.id }

    Column(Modifier.weight(1f).fillMaxHeight()) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .then(if (report.hasCommander) Modifier.background(colorBrush(report.identity, 0.3f)) else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(deck.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (playtest != null) {
                    OutlinedButton(onClick = { playtest = null }) { Text("Close playtest") }
                    Spacer(Modifier.width(8.dp))
                } else if (!dashboard) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search this deck") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear") }
                        },
                        singleLine = true,
                        modifier = Modifier.width(240.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                OutlinedButton(onClick = { dashboard = !dashboard }) {
                    Icon(if (dashboard) Icons.Default.Style else Icons.Default.Insights, null)
                    Text(if (dashboard) "Cards" else "Dashboard", Modifier.padding(start = 4.dp))
                }
                Spacer(Modifier.width(8.dp))
                if (!dashboard && playtest == null) ViewMenu(view)
                FilledTonalButton(onClick = { add = true }) {
                    Icon(Icons.Default.Add, null)
                    Text("Add cards", Modifier.padding(start = 4.dp))
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        val close = { menu = false }
                        MenuEntry(if (dashboard) "Cards" else "Dashboard", close) { dashboard = !dashboard }
                        MenuEntry("Playtest", close) {
                            val (library, commanders) = deckForPlaytest(report)
                            playtest = PlaytestState().also { it.start(library, commanders, report.commanderFormat) }
                        }
                        MenuEntry("Missing cards", close) { missing = true }
                        MenuEntry("Copy deck list", close) {
                            clipboard.setText(AnnotatedString(deckText(report)))
                            message = "Deck list copied. Paste it into Moxfield, Archidekt or Arena."
                        }
                        MenuEntry("Format…", close) { formatDialog = true }
                        MenuEntry("Rename", close) { rename = true }
                        MenuEntry("Duplicate", close) { repo.duplicateDeck(uid)?.let(onOpen) }
                        MenuEntry("Delete deck", close) { delete = true }
                    }
                }
            }
            DeckSummaryLine(report, onMissing = { missing = true })
            if (!dashboard && playtest == null) BoardChips(report, board, { board = it }, Modifier.padding(top = 4.dp))
            if (report.commanderFormat && !report.hasCommander) {
                Text("Open a card in this deck and click Set as commander.", style = MaterialTheme.typography.bodySmall)
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        }
        val test = playtest
        if (test != null) {
            PlaytestTable(test, Modifier.fillMaxSize())
        } else if (dashboard) {
            DeckDashboard(
                report = report,
                owned = owned,
                targetBracket = deck.bracket,
                spellbook = repo.spellbook,
                onTarget = { repo.setBracket(uid, it) },
                onAdd = { repo.addToDeck(uid, it, 1, BOARD_MAYBE) },
                onAddByName = { name ->
                    val card = repo.lookupByName(name)
                    if (card != null) repo.addToDeck(uid, card, 1, BOARD_MAYBE)
                    card != null
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else CardCollection(
            items = items,
            state = view,
            onOpen = { selectedCard = it.card.id },
            pinned = pinned,
            listSections = true,
            emptyText = when {
                query.isNotBlank() && report.board(board).isNotEmpty() -> "No cards here match \"${query.trim()}\"."
                board == BOARD_MAIN -> "Empty deck. Click Add cards, or scan on the phone into this deck."
                board == BOARD_SIDE -> "Sideboard is empty. Click Add cards."
                else -> "Nothing here. Click Add cards to keep cards you are considering."
            },
            bottomPadding = 16.dp,
        ) { cardItem ->
            val line = byKey[cardItem.key]
            if (line != null) {
                DeckRow(
                    line = line,
                    report = report,
                    showType = true,
                    onClick = { selectedCard = line.card.id },
                    onQuantity = { q -> repo.setDeckQuantity(uid, line.card.oracleId, line.card.id, q, board = line.board) },
                )
            }
        }
    }
    selectedCard?.let { id ->
        VerticalDivider()
        CardDetail(repo, id, ordered, uid, onSelect = { selectedCard = it }, onClose = { selectedCard = null })
    }

    if (rename) {
        NameDialog("Rename deck", deck.name, onDismiss = { rename = false }) { name ->
            repo.renameDeck(uid, name)
            rename = false
        }
    }
    if (delete) {
        ConfirmDialog("Delete deck?", "Cards stay in your library.", "Delete", onDismiss = { delete = false }) {
            repo.deleteDeck(uid)
            delete = false
            onDeleted()
        }
    }
    if (formatDialog) {
        FormatDialog(report.format, onDismiss = { formatDialog = false }) { f ->
            repo.setFormat(uid, f.id)
            formatDialog = false
        }
    }
    if (missing) {
        MissingDialog(report, onDismiss = { missing = false }) { cards -> cards.forEach { repo.addWant(it) } }
    }
    if (add) {
        Dialog(onDismissRequest = { add = false }) {
            Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp, modifier = Modifier.width(640.dp).height(780.dp)) {
                AddCardsPanel(
                    owned = owned,
                    report = report,
                    board = board,
                    search = { repo.searchCards(it) },
                    onAdd = { c -> repo.addToDeck(uid, c, 1, board) },
                    onClose = { add = false },
                    modifier = Modifier.fillMaxSize().padding(20.dp),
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
