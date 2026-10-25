@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.ui.decks

import android.widget.Toast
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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.DeckLine
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.ui.CardThumb
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.ui.NameDialog
import kotlinx.coroutines.launch

private val DETECT_ORDER = listOf("Creature", "Land", "Planeswalker", "Battle", "Instant", "Sorcery", "Artifact", "Enchantment")
private val DISPLAY_ORDER = listOf("Creature", "Planeswalker", "Battle", "Instant", "Sorcery", "Artifact", "Enchantment", "Land", "Other")

private fun primaryType(typeLine: String): String {
    val front = typeLine.substringBefore("//").substringBefore("—")
    return DETECT_ORDER.firstOrNull { front.contains(it, ignoreCase = true) } ?: "Other"
}

@Composable
fun DecksScreen(onDeck: (Long) -> Unit) {
    val repo = LocalContext.current.repo
    val scope = rememberCoroutineScope()
    val decks by remember { repo.deckSummaries() }.collectAsStateWithLifecycle(emptyList())
    var create by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Decks") }) },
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
                ListItem(
                    modifier = Modifier.clickable { onDeck(d.id) },
                    headlineContent = { Text(d.name) },
                    supportingContent = { Text("${d.total} cards") },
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
        NameDialog("New deck", "", onDismiss = { create = false }) { name ->
            scope.launch {
                val id = repo.createDeck(name)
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
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }

    val groups = remember(lines) {
        lines.groupBy { primaryType(it.card.typeLine) }
            .toList()
            .sortedBy { (type, _) -> DISPLAY_ORDER.indexOf(type) }
    }
    val total = lines.sumOf { it.quantity }
    val missing = lines.sumOf { maxOf(it.quantity - it.owned, 0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(deck?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = onScan) { Icon(Icons.Default.CameraAlt, "Scan into this deck") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = {
                            menu = false
                            rename = true
                        })
                        DropdownMenuItem(text = { Text("Delete deck") }, onClick = {
                            menu = false
                            delete = true
                        })
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { add = true }) { Icon(Icons.Default.Add, "Add card") }
        },
    ) { padding ->
        LazyColumn(
            Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(bottom = 88.dp),
        ) {
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("$total cards", style = MaterialTheme.typography.titleMedium)
                    if (missing > 0) {
                        Text(
                            " · $missing missing",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            if (lines.isEmpty()) {
                item { Text("Empty deck. Tap + to add cards you own.", Modifier.padding(horizontal = 16.dp)) }
            }
            groups.forEach { (type, group) ->
                item(key = "header-$type") {
                    Text(
                        "$type (${group.sumOf { it.quantity }})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                    )
                }
                items(group, key = { it.card.oracleId }) { line ->
                    DeckRow(
                        line,
                        onClick = { onCard(line.card.id) },
                        onQuantity = { q -> scope.launch { repo.setDeckQuantity(deckId, line.card.oracleId, line.card.id, q) } },
                    )
                }
            }
        }
    }

    if (rename) {
        NameDialog("Rename deck", deck?.name ?: "", onDismiss = { rename = false }) { name ->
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
private fun DeckRow(line: DeckLine, onClick: () -> Unit, onQuantity: (Int) -> Unit) {
    val short = line.owned < line.quantity
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { CardThumb(line.card.imageSmall, 36.dp) },
        headlineContent = { Text(line.card.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Row {
                if (line.card.manaCost.isNotEmpty()) Text("${line.card.manaCost} · ")
                Text(
                    "own ${line.owned}",
                    color = if (short) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onQuantity(line.quantity - 1) }) { Icon(Icons.Default.Remove, "Remove one") }
                Text("${line.quantity}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.widthIn(min = 20.dp), textAlign = TextAlign.Center)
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
    val counts = remember(owned) { owned.groupBy { it.card.oracleId }.mapValues { (_, v) -> v.sumOf { it.quantity } } }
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
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
