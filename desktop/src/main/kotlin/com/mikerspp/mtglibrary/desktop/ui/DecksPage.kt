package com.mikerspp.mtglibrary.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.DeckLine
import com.mikerspp.mtglibrary.desktop.DesktopRepository
import com.mikerspp.mtglibrary.desktop.combineIdentity
import com.mikerspp.mtglibrary.ui.CardThumb
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.ui.ImportDeckPanel
import com.mikerspp.mtglibrary.ui.NameDialog
import com.mikerspp.mtglibrary.ui.NewDeckDialog
import com.mikerspp.mtglibrary.ui.colorBrush
import com.mikerspp.mtglibrary.ui.views.CardCollection
import com.mikerspp.mtglibrary.ui.views.CardItem
import com.mikerspp.mtglibrary.ui.views.ViewMenu
import com.mikerspp.mtglibrary.ui.views.rememberViewState
import com.mikerspp.mtglibrary.ui.views.typeRank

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
                        supportingContent = { Text(if (d.isCommander) "Commander · ${d.total}/100" else "${d.total} cards") },
                        trailingContent = {
                            when {
                                d.missing > 0 -> Text("${d.missing} missing", color = MaterialTheme.colorScheme.error)
                                d.total > 0 -> Text("Complete", color = MaterialTheme.colorScheme.primary)
                            }
                        },
                    )
                }
            }
        }
        VerticalDivider()
        val uid = selected
        if (uid != null && decks.any { it.uid == uid }) {
            DeckDetail(repo, uid, onDeleted = { selected = null })
        } else {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text("Pick a deck, or create one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        NewDeckDialog(onDismiss = { create = false }) { name, commander ->
            selected = repo.createDeck(name, commander)
            create = false
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DeckDetail(repo: DesktopRepository, uid: String, onDeleted: () -> Unit) {
    val lib by repo.lib.collectAsState()
    val lines by remember(uid) { repo.deckLines(uid) }.collectAsState(emptyList())
    val deck = lib.decks[uid] ?: return
    val view = rememberViewState("deck")
    var selectedCard by remember(uid) { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    var query by remember(uid) { mutableStateOf("") }

    val commanderFormat = deck.format == com.mikerspp.mtglibrary.data.FORMAT_COMMANDER
    val commanderIds = listOfNotNull(deck.commander1, deck.commander2)
    val commanders = if (commanderFormat) lines.filter { it.card.oracleId in commanderIds } else emptyList()
    val identity = combineIdentity(*commanders.map { it.card.colorIdentity }.toTypedArray())
    val hasCommander = commanders.isNotEmpty()

    fun offColor(l: DeckLine) = hasCommander && l.card.colorIdentity.any { it !in identity }
    fun duplicate(l: DeckLine) = commanderFormat && l.quantity > 1 && !l.card.typeLine.contains("Basic", ignoreCase = true)
    fun item(l: DeckLine) = CardItem(l.card.oracleId, l.card, l.quantity, warn = offColor(l) || duplicate(l), dim = l.owned < l.quantity)

    val q = query.trim()
    fun hit(l: DeckLine) = q.isEmpty() || l.card.name.contains(q, ignoreCase = true)
    val rest = lines
        .filter { (!commanderFormat || it.card.oracleId !in commanderIds) && hit(it) }
        .sortedWith(compareBy({ typeRank(it.card.typeLine) }, { it.card.cmc }, { it.card.name.lowercase() }))
    val items = rest.map { item(it) }
    val pinned = commanders.filter { hit(it) }.takeIf { it.isNotEmpty() }?.let { list -> "Commander" to list.map { item(it) } }
    val byKey = lines.associateBy { it.card.oracleId }
    val ordered = (pinned?.second.orEmpty() + items).map { it.card.id }

    val total = lines.sumOf { it.quantity }
    val missing = lines.sumOf { maxOf(it.quantity - it.owned, 0) }
    val duplicates = lines.count { duplicate(it) }
    val offColors = lines.count { offColor(it) }

    Column(Modifier.weight(1f).fillMaxHeight()) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .then(if (hasCommander) Modifier.background(colorBrush(identity, 0.3f)) else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(deck.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search this deck") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear") }
                    },
                    singleLine = true,
                    modifier = Modifier.width(260.dp),
                )
                Spacer(Modifier.width(8.dp))
                ViewMenu(view)
                FilledTonalButton(onClick = { add = true }) {
                    Icon(Icons.Default.Add, null)
                    Text("Add card", Modifier.padding(start = 4.dp))
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = {
                            menu = false
                            rename = true
                        })
                        DropdownMenuItem(
                            text = { Text(if (commanderFormat) "Make normal deck" else "Make Commander deck") },
                            onClick = {
                                menu = false
                                repo.setCommanderFormat(uid, !commanderFormat)
                            },
                        )
                        DropdownMenuItem(text = { Text("Delete deck") }, onClick = {
                            menu = false
                            delete = true
                        })
                    }
                }
            }
            val summary = buildAnnotatedString {
                append(if (commanderFormat) "$total/100" else "$total cards")
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.error)) {
                    if (missing > 0) append(" · $missing missing")
                    if (duplicates > 0) append(" · $duplicates duplicate${if (duplicates == 1) "" else "s"}")
                    if (offColors > 0) append(" · $offColors off-color")
                }
            }
            Text(summary, style = MaterialTheme.typography.titleMedium)
            if (commanderFormat && !hasCommander) {
                Text("Open a card in this deck and click Set as commander.", style = MaterialTheme.typography.bodySmall)
            }
        }
        CardCollection(
            items = items,
            state = view,
            onOpen = { selectedCard = it.card.id },
            pinned = pinned,
            listSections = true,
            emptyText = if (lines.isNotEmpty() && q.isNotEmpty()) "No cards in this deck match \"$q\"." else "Empty deck. Click Add card, or scan on the phone into this deck.",
            bottomPadding = 16.dp,
        ) { cardItem ->
            val line = byKey[cardItem.key]
            if (line != null) {
                DeckRow(
                    line = line,
                    offColor = offColor(line),
                    duplicate = duplicate(line),
                    onClick = { selectedCard = line.card.id },
                    onQuantity = { q -> repo.setDeckQuantity(uid, line.card.oracleId, line.card.id, q) },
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
    if (add) {
        AddByNameDialog(repo, onDismiss = { add = false }) { name ->
            repo.lookupByName(name)?.also { repo.addToDeck(uid, it) }
        }
    }
}

@Composable
private fun DeckRow(line: DeckLine, offColor: Boolean, duplicate: Boolean, onClick: () -> Unit, onQuantity: (Int) -> Unit) {
    val error = MaterialTheme.colorScheme.error
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val info = buildAnnotatedString {
        if (line.card.manaCost.isNotEmpty()) append("${line.card.manaCost} · ")
        append(line.card.typeLine)
        append(" · ")
        withStyle(SpanStyle(color = if (line.owned < line.quantity) error else muted)) { append("own ${line.owned}") }
        withStyle(SpanStyle(color = error)) {
            if (offColor) append(" · off-color")
            if (duplicate) append(" · singleton")
        }
    }
    ListItem(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface)
            .background(colorBrush(line.card.colors, 0.22f))
            .clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { CardThumb(line.card.imageSmall, 36.dp) },
        headlineContent = { Text(line.card.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(info, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onQuantity(line.quantity - 1) }) { Icon(Icons.Default.Remove, "Remove one") }
                Text("${line.quantity}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.widthIn(min = 20.dp), textAlign = TextAlign.Center)
                IconButton(onClick = { onQuantity(line.quantity + 1) }) { Icon(Icons.Default.Add, "Add one") }
            }
        },
    )
}
