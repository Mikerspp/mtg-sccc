@file:OptIn(ExperimentalLayoutApi::class)

package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.Game
import com.mikerspp.mtglibrary.data.PlayCard
import com.mikerspp.mtglibrary.data.Stage
import com.mikerspp.mtglibrary.data.Zone
import com.mikerspp.mtglibrary.data.addCounter
import com.mikerspp.mtglibrary.data.copyAsToken
import com.mikerspp.mtglibrary.data.draw
import com.mikerspp.mtglibrary.data.keep
import com.mikerspp.mtglibrary.data.lifeBy
import com.mikerspp.mtglibrary.data.mill
import com.mikerspp.mtglibrary.data.move
import com.mikerspp.mtglibrary.data.mulligan
import com.mikerspp.mtglibrary.data.newGame
import com.mikerspp.mtglibrary.data.nextTurn
import com.mikerspp.mtglibrary.data.putOnBottom
import com.mikerspp.mtglibrary.data.shuffleLibrary
import com.mikerspp.mtglibrary.data.toggleTap
import com.mikerspp.mtglibrary.data.untapAll
import kotlin.random.Random

class PlaytestState {
    var game by mutableStateOf<Game?>(null)
        private set
    var canUndo by mutableStateOf(false)
        private set
    private val history = ArrayDeque<Game>()
    private var library: List<CardEntity> = emptyList()
    private var commanders: List<CardEntity> = emptyList()
    private var commanderFormat = false
    val rng: Random = Random.Default

    fun start(library: List<CardEntity>, commanders: List<CardEntity>, commanderFormat: Boolean) {
        this.library = library
        this.commanders = commanders
        this.commanderFormat = commanderFormat
        restart()
    }

    fun restart() {
        history.clear()
        canUndo = false
        game = newGame(library, commanders, commanderFormat, rng)
    }

    fun update(change: (Game) -> Game) {
        val g = game ?: return
        val next = change(g)
        if (next == g) return
        history.addLast(g)
        if (history.size > 80) history.removeFirst()
        game = next
        canUndo = true
    }

    fun undo() {
        history.removeLastOrNull()?.let { game = it }
        canUndo = history.isNotEmpty()
    }
}

@Composable
fun PlaytestTable(state: PlaytestState, modifier: Modifier = Modifier) {
    val g = state.game
    if (g == null) {
        Text("Loading deck…", modifier.padding(24.dp))
        return
    }
    var zoneOpen by remember { mutableStateOf<Zone?>(null) }
    var viewing by remember { mutableStateOf<CardEntity?>(null) }

    BoxWithConstraints(modifier) {
        val narrow = maxWidth < 600.dp
        val fieldW = if (narrow) 58.dp else 96.dp
        val handW = if (narrow) 78.dp else 124.dp
        Column(Modifier.fillMaxSize()) {
            StatusBar(state, g, narrow)
            ZoneChips(g) { zoneOpen = it }
            g.note?.let {
                Text(it, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            HorizontalDivider(Modifier.padding(top = 6.dp))
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val field = g.cards(Zone.BATTLEFIELD)
                val lands = field.filter { it.card.typeLine.contains("Land") && !it.token }
                val others = field.filter { it !in lands }
                if (field.isEmpty()) {
                    Text(
                        if (g.stage == Stage.PLAY) "Battlefield is empty. Tap a card in your hand to play it." else "Keep a hand to start.",
                        Modifier.padding(8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (others.isNotEmpty()) FieldRow(others, fieldW, state) { viewing = it }
                if (lands.isNotEmpty()) FieldRow(lands, fieldW, state) { viewing = it }
            }
            HorizontalDivider()
            Hand(g, handW, state) { viewing = it }
        }
    }

    zoneOpen?.let { z ->
        ZoneDialog(z, g, state, onView = { viewing = it }, onDismiss = { zoneOpen = null })
    }
    viewing?.let { c ->
        AlertDialog(
            onDismissRequest = { viewing = null },
            confirmButton = { TextButton(onClick = { viewing = null }) { Text("Close") } },
            text = { FlipCardImage(c, hiRes = true, modifier = Modifier.fillMaxWidth()) },
        )
    }
}

@Composable
private fun StatusBar(state: PlaytestState, g: Game, narrow: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (g.stage) {
                    Stage.MULLIGAN -> if (g.mulligans == 0) "Opening hand" else "Mulligan ${g.mulligans}"
                    Stage.BOTTOM -> "Put ${g.bottomLeft} on the bottom"
                    Stage.PLAY -> "Turn ${g.turn}"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { state.update { it.lifeBy(-1) } }) { Icon(Icons.Default.Remove, "Lose 1 life") }
            Text("♥ ${g.life}", style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { state.update { it.lifeBy(1) } }) { Icon(Icons.Default.Add, "Gain 1 life") }
            IconButton(onClick = { state.undo() }, enabled = state.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (g.stage) {
                Stage.MULLIGAN -> {
                    Button(onClick = { state.update { it.keep() } }) { Text("Keep") }
                    OutlinedButton(onClick = { state.update { it.mulligan(state.rng) } }, enabled = g.cards(Zone.HAND).isNotEmpty()) {
                        Text("Mulligan")
                    }
                    if (g.freeMulligan && g.mulligans == 0) {
                        Text("First mulligan is free", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Stage.BOTTOM -> Text("Tap cards in your hand to put them on the bottom.", style = MaterialTheme.typography.bodyMedium)
                Stage.PLAY -> {
                    Button(onClick = { state.update { it.nextTurn() } }) { Text("Next turn") }
                    OutlinedButton(onClick = { state.update { it.draw(1) } }) { Text("Draw") }
                    OutlinedButton(onClick = { state.update { it.untapAll() } }) { Text("Untap all") }
                    if (!narrow) OutlinedButton(onClick = { state.update { it.mill(1) } }) { Text("Mill 1") }
                    OutlinedButton(onClick = { state.update { it.shuffleLibrary(state.rng) } }) { Text("Shuffle") }
                }
            }
            TextButton(onClick = { state.restart() }) { Text("New game") }
        }
    }
}

@Composable
private fun ZoneChips(g: Game, onOpen: (Zone) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(Zone.LIBRARY, Zone.GRAVEYARD, Zone.EXILE, Zone.COMMAND).forEach { z ->
            val n = g.cards(z).size
            if (z != Zone.COMMAND || n > 0) {
                AssistChip(onClick = { onOpen(z) }, label = { Text("${z.label} $n") })
            }
        }
    }
}

@Composable
private fun FieldRow(cards: List<PlayCard>, width: Dp, state: PlaytestState, onView: (CardEntity) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        cards.forEach { pc ->
            var menu by remember { mutableStateOf(false) }
            Box {
                TableCard(pc, width, onClick = { state.update { it.toggleTap(pc.uid) } })
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(22.dp).clickable { menu = true },
                ) {
                    Icon(Icons.Default.MoreVert, "Card actions", Modifier.padding(2.dp))
                }
                CardMenu(menu, pc, Zone.BATTLEFIELD, state, onView) { menu = false }
            }
        }
    }
}

@Composable
private fun Hand(g: Game, width: Dp, state: PlaytestState, onView: (CardEntity) -> Unit) {
    val hand = g.cards(Zone.HAND)
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        Text("Hand ${hand.size}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 4.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).heightIn(min = width * 1.4f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            hand.forEach { pc ->
                var menu by remember { mutableStateOf(false) }
                Box {
                    TableCard(pc, width, onClick = {
                        when (g.stage) {
                            Stage.BOTTOM -> state.update { it.putOnBottom(pc.uid) }
                            Stage.MULLIGAN -> onView(pc.card)
                            Stage.PLAY -> menu = true
                        }
                    })
                    CardMenu(menu, pc, Zone.HAND, state, onView) { menu = false }
                }
            }
        }
    }
}

@Composable
private fun TableCard(pc: PlayCard, width: Dp, onClick: () -> Unit) {
    val height = width * 1.4f
    Box(
        Modifier.size(if (pc.tapped) height else width, if (pc.tapped) width else height),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .requiredSize(width, height)
                .then(if (pc.tapped) Modifier.rotate(90f) else Modifier)
                .clip(RoundedCornerShape(width / 20))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onClick),
        ) {
            AsyncImage(
                model = pc.card.imageNormal ?: pc.card.imageSmall,
                contentDescription = pc.card.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (pc.counters > 0 || pc.token) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp),
                ) {
                    Text(
                        listOfNotNull(if (pc.counters > 0) "+${pc.counters}" else null, if (pc.token) "Token" else null).joinToString(" "),
                        Modifier.padding(horizontal = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

private fun targets(from: Zone, pc: PlayCard): List<Pair<String, (Game) -> Game>> {
    val list = mutableListOf<Pair<String, (Game) -> Game>>()
    if (from != Zone.BATTLEFIELD) list += (if (from == Zone.HAND) "Play" else "To battlefield") to { g -> g.move(pc.uid, Zone.BATTLEFIELD) }
    if (from != Zone.HAND) list += "To hand" to { g -> g.move(pc.uid, Zone.HAND) }
    if (from != Zone.GRAVEYARD) list += "To graveyard" to { g -> g.move(pc.uid, Zone.GRAVEYARD) }
    if (from != Zone.EXILE) list += "Exile" to { g -> g.move(pc.uid, Zone.EXILE) }
    list += "Top of library" to { g -> g.move(pc.uid, Zone.LIBRARY) }
    list += "Bottom of library" to { g -> g.move(pc.uid, Zone.LIBRARY, bottom = true) }
    if (pc.commander && from != Zone.COMMAND) list += "To command zone" to { g -> g.move(pc.uid, Zone.COMMAND) }
    return list
}

@Composable
private fun CardMenu(open: Boolean, pc: PlayCard, from: Zone, state: PlaytestState, onView: (CardEntity) -> Unit, onClose: () -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onClose) {
        Text(pc.card.name, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
        DropdownMenuItem(text = { Text("View") }, onClick = { onClose(); onView(pc.card) })
        if (from == Zone.BATTLEFIELD) {
            DropdownMenuItem(text = { Text(if (pc.tapped) "Untap" else "Tap") }, onClick = { onClose(); state.update { it.toggleTap(pc.uid) } })
            DropdownMenuItem(text = { Text("+1 counter") }, onClick = { onClose(); state.update { it.addCounter(pc.uid, 1) } })
            if (pc.counters > 0) {
                DropdownMenuItem(text = { Text("−1 counter") }, onClick = { onClose(); state.update { it.addCounter(pc.uid, -1) } })
            }
            DropdownMenuItem(text = { Text("Copy as token") }, onClick = { onClose(); state.update { it.copyAsToken(pc.uid) } })
        }
        targets(from, pc).forEach { (label, action) ->
            DropdownMenuItem(text = { Text(label) }, onClick = { onClose(); state.update(action) })
        }
    }
}

@Composable
private fun ZoneDialog(zone: Zone, g: Game, state: PlaytestState, onView: (CardEntity) -> Unit, onDismiss: () -> Unit) {
    val cards = g.cards(zone)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${zone.label} (${cards.size})") },
        text = {
            Column {
                if (zone == Zone.LIBRARY) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { state.update { it.shuffleLibrary(state.rng) } }) { Text("Shuffle") }
                        OutlinedButton(onClick = { state.update { it.mill(1) } }, enabled = cards.isNotEmpty()) { Text("Mill 1") }
                    }
                    Text("Top card first.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))
                }
                if (cards.isEmpty()) {
                    Text("Empty.")
                } else {
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        itemsIndexed(cards, key = { _, pc -> pc.uid }) { i, pc ->
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                Row(
                                    Modifier.fillMaxWidth().clickable { menu = true }.padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CardThumb(pc.card.imageSmall)
                                    Text(
                                        (if (zone == Zone.LIBRARY) "${i + 1}. " else "") + pc.card.name,
                                        Modifier.padding(start = 8.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                CardMenu(menu, pc, zone, state, onView) { menu = false }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
