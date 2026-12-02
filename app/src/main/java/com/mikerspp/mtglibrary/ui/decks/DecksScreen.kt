@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.ui.decks

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.DeckLine
import com.mikerspp.mtglibrary.data.isCommander
import com.mikerspp.mtglibrary.data.total
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.ui.Browse
import com.mikerspp.mtglibrary.ui.CardThumb
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.ui.NameDialog
import com.mikerspp.mtglibrary.ui.NewDeckDialog
import com.mikerspp.mtglibrary.ui.colorBrush
import com.mikerspp.mtglibrary.ui.views.CardCollection
import com.mikerspp.mtglibrary.ui.views.CardItem
import com.mikerspp.mtglibrary.ui.views.ViewMenu
import com.mikerspp.mtglibrary.ui.views.rememberViewState
import com.mikerspp.mtglibrary.ui.views.typeRank
import kotlinx.coroutines.launch

private fun identityOf(vararg ids: String?): String =
    ids.filterNotNull().joinToString("").toSet().sortedBy { "WUBRG".indexOf(it) }.joinToString("")

@Composable
fun DecksScreen(onDeck: (Long) -> Unit, onImport: () -> Unit) {
    val repo = LocalContext.current.repo
    val scope = rememberCoroutineScope()
    val decks by remember { repo.deckSummaries() }.collectAsStateWithLifecycle(emptyList())
    var create by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Decks") },
                actions = {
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
                val hasCommander = d.isCommander && (d.c1 != null || d.c2 != null)
                val tint = if (hasCommander) {
                    Modifier
                        .background(MaterialTheme.colorScheme.surface)
                        .background(colorBrush(identityOf(d.c1, d.c2), 0.25f))
                } else {
                    Modifier
                }
                ListItem(
                    modifier = tint.clickable { onDeck(d.id) },
                    colors = ListItemDefaults.colors(containerColor = if (hasCommander) Color.Transparent else MaterialTheme.colorScheme.surface),
                    headlineContent = { Text(d.name) },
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

    if (create) {
        NewDeckDialog(onDismiss = { create = false }) { name, commander ->
            scope.launch {
                val id = repo.createDeck(name, commander)
                create = false
                onDeck(id)
            }
        }
    }
}

@Composable
fun DeckScreen(deckId: Long, onBack: () -> Unit, onCard: (String) -> Unit, onScan: () -> Unit) {
    val repo = LocalContext.current.repo
    val scope = rememberCoroutineScope()
    val deck by remember { repo.deckFlow(deckId) }.collectAsStateWithLifecycle(null)
    val lines by remember { repo.deckLines(deckId) }.collectAsStateWithLifecycle(emptyList())
    val view = rememberViewState("deck")
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val d = deck
    val commanderFormat = d?.isCommander == true
    val commanderIds = listOfNotNull(d?.commander1, d?.commander2)
    val commanders = if (commanderFormat) lines.filter { it.card.oracleId in commanderIds } else emptyList()
    val identity = identityOf(*commanders.map { it.card.colorIdentity }.toTypedArray())
    val hasCommander = commanders.isNotEmpty()

    fun offColor(l: DeckLine) = hasCommander && l.card.colorIdentity.any { it !in identity }
    fun duplicate(l: DeckLine) = commanderFormat && l.quantity > 1 && !l.card.typeLine.contains("Basic", ignoreCase = true)
    fun item(l: DeckLine) = CardItem(
        key = l.card.oracleId,
        card = l.card,
        quantity = l.quantity,
        warn = offColor(l) || duplicate(l),
        dim = l.owned < l.quantity,
    )

    val q = query.trim()
    fun hit(l: DeckLine) = q.isEmpty() || l.card.name.contains(q, ignoreCase = true)
    val rest = lines
        .filter { (it.card.oracleId !in commanderIds || !commanderFormat) && hit(it) }
        .sortedWith(compareBy({ typeRank(it.card.typeLine) }, { it.card.cmc }, { it.card.name.lowercase() }))
    val items = rest.map { item(it) }
    val pinned = commanders.filter { hit(it) }.takeIf { it.isNotEmpty() }?.let { list -> "Commander" to list.map { item(it) } }
    val byKey = lines.associateBy { it.card.oracleId }

    val total = lines.sumOf { it.quantity }
    val missing = lines.sumOf { maxOf(it.quantity - it.owned, 0) }
    val duplicates = lines.count { duplicate(it) }
    val offColors = lines.count { offColor(it) }
    val headerTint = if (hasCommander) {
        Modifier
            .background(MaterialTheme.colorScheme.surface)
            .background(colorBrush(identity, 0.3f))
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
                    colors = if (hasCommander) TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent) else TopAppBarDefaults.topAppBarColors(),
                    title = { Text(d?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    },
                    actions = {
                        IconButton(onClick = {
                            searching = !searching
                            if (!searching) query = ""
                        }) { Icon(if (searching) Icons.Default.SearchOff else Icons.Default.Search, "Search this deck") }
                        IconButton(onClick = onScan) { Icon(Icons.Default.CameraAlt, "Scan into this deck") }
                        ViewMenu(view)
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
                                    scope.launch { repo.setCommanderFormat(deckId, !commanderFormat) }
                                },
                            )
                            DropdownMenuItem(text = { Text("Delete deck") }, onClick = {
                                menu = false
                                delete = true
                            })
                        }
                    },
                )
                val summary = buildAnnotatedString {
                    append(if (commanderFormat) "$total/100" else "$total cards")
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.error)) {
                        if (missing > 0) append(" · $missing missing")
                        if (duplicates > 0) append(" · $duplicates duplicate${if (duplicates == 1) "" else "s"}")
                        if (offColors > 0) append(" · $offColors off-color")
                    }
                }
                Text(
                    summary,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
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
                if (commanderFormat && !hasCommander) {
                    Text(
                        "Open a card in this deck and tap Set as commander.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    )
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { add = true }) { Icon(Icons.Default.Add, "Add card") }
        },
    ) { padding ->
        CardCollection(
            items = items,
            state = view,
            onOpen = open,
            modifier = Modifier.padding(padding),
            pinned = pinned,
            listSections = true,
            emptyText = if (lines.isNotEmpty() && q.isNotEmpty()) "No cards in this deck match \"$q\"." else "Empty deck. Tap + to add cards you own, or scan.",
        ) { cardItem ->
            val line = byKey[cardItem.key]
            if (line != null) {
                DeckRow(
                    line = line,
                    offColor = offColor(line),
                    duplicate = duplicate(line),
                    onClick = { open(cardItem) },
                    onQuantity = { q -> scope.launch { repo.setDeckQuantity(deckId, line.card.oracleId, line.card.id, q) } },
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
    if (add) {
        AddOwnedDialog(onDismiss = { add = false }) { card ->
            scope.launch { repo.addToDeck(deckId, card) }
        }
    }
}

@Composable
private fun DeckRow(
    line: DeckLine,
    offColor: Boolean,
    duplicate: Boolean,
    onClick: () -> Unit,
    onQuantity: (Int) -> Unit,
) {
    val error = MaterialTheme.colorScheme.error
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val info = buildAnnotatedString {
        if (line.card.manaCost.isNotEmpty()) append("${line.card.manaCost} · ")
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
                Text(
                    "${line.quantity}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.widthIn(min = 20.dp),
                    textAlign = TextAlign.Center,
                )
                IconButton(onClick = { onQuantity(line.quantity + 1) }) { Icon(Icons.Default.Add, "Add one") }
            }
        },
    )
}

@Composable
private fun AddOwnedDialog(onDismiss: () -> Unit, onPick: (CardEntity) -> Unit) {
    val context = LocalContext.current
    val owned by remember { context.repo.owned }.collectAsStateWithLifecycle(emptyList())
    var query by remember { mutableStateOf("") }
    val counts = remember(owned) { owned.groupBy { it.card.oracleId }.mapValues { (_, v) -> v.sumOf { it.total } } }
    val matches = remember(owned, query) {
        val q = query.trim()
        owned.asSequence()
            .filter { q.isEmpty() || it.card.name.contains(q, ignoreCase = true) }
            .distinctBy { it.card.oracleId }
            .sortedBy { it.card.name.lowercase() }
            .take(40)
            .toList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add from library") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search your cards") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(
                    Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (owned.isEmpty()) Text("Your library is empty.", Modifier.padding(top = 12.dp))
                    matches.forEach { o ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPick(o.card)
                                    Toast.makeText(context, "Added ${o.card.name}", Toast.LENGTH_SHORT).show()
                                }
                                .padding(vertical = 12.dp),
                        ) {
                            Text(o.card.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("own ${counts[o.card.oracleId] ?: 0}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDismiss() }) { Text("Done") } },
    )
}
