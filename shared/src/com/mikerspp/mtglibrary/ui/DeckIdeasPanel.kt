@file:OptIn(ExperimentalLayoutApi::class)

package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.COMMANDER_GOALS
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.CONSTRUCTED_GOALS
import com.mikerspp.mtglibrary.data.ComboIdea
import com.mikerspp.mtglibrary.data.ComboResult
import com.mikerspp.mtglibrary.data.DeckFormat
import com.mikerspp.mtglibrary.data.DeckIdea
import com.mikerspp.mtglibrary.data.IDEA_GROUPS
import com.mikerspp.mtglibrary.data.IdeaCard
import com.mikerspp.mtglibrary.data.OwnedCard
import com.mikerspp.mtglibrary.data.comboIdeas
import com.mikerspp.mtglibrary.data.deckIdeas
import com.mikerspp.mtglibrary.data.isLand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val IDEA_FORMATS = DeckFormat.entries.filter { it.checked }

@Composable
fun DeckIdeasPanel(
    owned: List<OwnedCard>,
    deckUses: Map<String, Int>,
    loadCombos: suspend (List<CardEntity>) -> ComboResult,
    onCreate: suspend (name: String, format: DeckFormat, cardIds: List<String>, commander: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var format by remember { mutableStateOf(DeckFormat.COMMANDER) }
    var tab by remember { mutableStateOf(0) }
    var open by remember { mutableStateOf<DeckIdea?>(null) }
    val idea = open
    if (idea != null) {
        IdeaDetail(idea, deckUses, onBack = { open = null }, onCreate = onCreate, modifier = modifier)
        return
    }
    Column(modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IDEA_FORMATS.forEach { f -> FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.label) }) }
        }
        TabRow(selectedTabIndex = tab, modifier = Modifier.padding(top = 4.dp)) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Decks") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Combos") })
        }
        if (tab == 0) IdeaList(owned, format, onOpen = { open = it }) else ComboList(owned, format, loadCombos, onCreate)
    }
}

@Composable
private fun IdeaList(owned: List<OwnedCard>, format: DeckFormat, onOpen: (DeckIdea) -> Unit) {
    val ideas by produceState<List<DeckIdea>?>(null, owned, format) {
        value = null
        value = withContext(Dispatchers.Default) { deckIdeas(owned, format) }
    }
    val list = ideas
    when {
        list == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        list.isEmpty() -> Text(
            if (format == DeckFormat.COMMANDER) "No legendary creatures in your library yet." else "Not enough ${format.label}-legal cards that share a theme yet.",
            Modifier.padding(16.dp),
        )
        else -> LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp)) {
            item {
                Text(
                    if (format == DeckFormat.COMMANDER) "Your legends, ranked by how much of a deck you already own." else "Colors and themes you have the most cards for.",
                    Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(list, key = { it.key }) { idea -> IdeaRow(idea) { onOpen(idea) } }
        }
    }
}

private fun roleSummary(idea: DeckIdea): String {
    val goals = if (idea.format == DeckFormat.COMMANDER) COMMANDER_GOALS else CONSTRUCTED_GOALS
    return goals.entries.joinToString(" · ") { (r, goal) -> "${r.label.lowercase()} ${idea.roles[r] ?: 0}/$goal" }
}

@Composable
private fun IdeaRow(idea: DeckIdea, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface)
            .background(colorBrush(idea.colors, 0.18f))
            .clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = idea.commander?.let { c -> { CardThumb(c.imageSmall, 40.dp) } },
        headlineContent = { Text(idea.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text("${idea.playable} cards fit · ${idea.onTheme} on theme")
                Text(roleSummary(idea), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

@Composable
private fun IdeaDetail(
    idea: DeckIdea,
    deckUses: Map<String, Int>,
    onBack: () -> Unit,
    onCreate: suspend (String, DeckFormat, List<String>, String?) -> Unit,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    var picked by remember(idea.key) { mutableStateOf(setOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    val groups = remember(idea) { idea.cards.groupBy { it.group }.toList().sortedBy { IDEA_GROUPS.indexOf(it.first) } }
    val pickedCards = idea.cards.filter { it.card.oracleId in picked }
    val lands = pickedCards.count { isLand(it.card) }
    var zoom by remember { mutableStateOf<IdeaCard?>(null) }
    fun toggle(c: IdeaCard) {
        picked = if (c.card.oracleId in picked) picked - c.card.oracleId else picked + c.card.oracleId
    }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to ideas") }
            Column(Modifier.weight(1f)) {
                Text(idea.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(roleSummary(idea), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            GalleryToggle()
        }
        Text(
            (if (PickerView.gallery) "Tap cards to pick them. Long-press or right-click to read one. " else "Tick the cards you want. ") +
                "Then create the deck." + if (idea.commander != null) " The commander is added for you." else "",
            Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        @Composable
        fun header(group: String, cards: List<IdeaCard>) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$group (${cards.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                val ids = cards.map { it.card.oracleId }.toSet()
                TextButton(onClick = { picked = if (picked.containsAll(ids)) picked - ids else picked + ids }) {
                    Text(if (picked.containsAll(ids)) "Clear" else "All")
                }
            }
        }
        if (PickerView.gallery) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(GALLERY_MIN),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                groups.forEach { (group, cards) ->
                    item(key = "h:$group", span = { GridItemSpan(maxLineSpan) }) { header(group, cards) }
                    gridItems(cards, key = { it.card.oracleId }) { c ->
                        val uses = deckUses[c.card.oracleId] ?: 0
                        PickTile(
                            c.card,
                            picked = c.card.oracleId in picked,
                            badges = listOfNotNull("×${c.owned}", if (uses > 0) "in $uses ${if (uses == 1) "deck" else "decks"}" else null),
                            onTap = { toggle(c) },
                            onZoom = { zoom = c },
                        )
                    }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                groups.forEach { (group, cards) ->
                    item(key = "h:$group") { header(group, cards) }
                    items(cards, key = { it.card.oracleId }) { c ->
                        IdeaCardRow(c, c.card.oracleId in picked, deckUses[c.card.oracleId] ?: 0) { toggle(c) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${picked.size} picked · $lands lands",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                enabled = !busy && (picked.isNotEmpty() || idea.commander != null),
                onClick = {
                    busy = true
                    scope.launch {
                        val ids = listOfNotNull(idea.commander?.id) + pickedCards.map { it.card.id }
                        onCreate(idea.commander?.name ?: idea.title, idea.format, ids, idea.commander?.oracleId)
                        busy = false
                    }
                },
            ) { Text("Create deck") }
        }
    }
    zoom?.let { c ->
        ZoomDialog(c.card, onDismiss = { zoom = null }) {
            TextButton(onClick = {
                toggle(c)
                zoom = null
            }) { Text(if (c.card.oracleId in picked) "Unpick" else "Pick") }
        }
    }
}

@Composable
private fun IdeaCardRow(c: IdeaCard, checked: Boolean, uses: Int, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        CardThumb(c.card.imageSmall, 32.dp)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(c.card.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (c.reasons.isNotEmpty()) {
                Text(c.reasons.joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("×${c.owned}", style = MaterialTheme.typography.labelLarge)
            if (uses > 0) Text("in $uses ${if (uses == 1) "deck" else "decks"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
        }
    }
}

@Composable
private fun ComboList(
    owned: List<OwnedCard>,
    format: DeckFormat,
    loadCombos: suspend (List<CardEntity>) -> ComboResult,
    onCreate: suspend (String, DeckFormat, List<String>, String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<ComboResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val ideas = remember(result, owned, format) { result?.let { comboIdeas(it, owned, format) } }
    Column(Modifier.fillMaxWidth()) {
        if (ideas == null) {
            Text(
                "Checks your whole library against Commander Spellbook. Needs internet. Big libraries take a little while.",
                Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                enabled = !loading,
                onClick = {
                    loading = true
                    error = null
                    scope.launch {
                        try {
                            result = loadCombos(owned.map { it.card })
                        } catch (e: Exception) {
                            error = e.message ?: "Could not reach Commander Spellbook."
                        }
                        loading = false
                    }
                },
            ) { Text(if (loading) "Searching…" else "Find combos in my library") }
            if (loading) CircularProgressIndicator(Modifier.padding(16.dp))
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
            return@Column
        }
        val (ready, close) = ideas
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp)) {
            item { ComboHeader("Ready: you own every card (${ready.size})") }
            if (ready.isEmpty()) item { Text("None yet.", Modifier.padding(4.dp)) }
            items(ready, key = { "r:" + it.combo.id }) { c -> ComboRow(c, format, onCreate) }
            item { ComboHeader("One card away (${close.size})") }
            if (close.isEmpty()) item { Text("None.", Modifier.padding(4.dp)) }
            items(close, key = { "c:" + it.combo.id }) { c -> ComboRow(c, format, onCreate) }
        }
    }
}

@Composable
private fun ComboHeader(text: String) {
    Text(text, Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun ComboRow(c: ComboIdea, format: DeckFormat, onCreate: suspend (String, DeckFormat, List<String>, String?) -> Unit) {
    val scope = rememberCoroutineScope()
    var made by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(c.combo.cards.joinToString(" + "), style = MaterialTheme.typography.bodyLarge)
        if (c.combo.produces.isNotEmpty()) {
            Text(c.combo.produces.take(3).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (c.missing.isNotEmpty()) {
            Text("Missing: ${c.missing.joinToString()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        OutlinedButton(
            enabled = !made && c.owned.isNotEmpty(),
            onClick = {
                made = true
                scope.launch { onCreate("Combo: " + c.combo.cards.take(2).joinToString(" + "), format, c.owned.map { it.id }, null) }
            },
            modifier = Modifier.padding(top = 4.dp),
        ) { Text(if (made) "Deck created" else "Start a deck with these") }
    }
}
