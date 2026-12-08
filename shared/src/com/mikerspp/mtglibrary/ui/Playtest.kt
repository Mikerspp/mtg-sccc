@file:OptIn(ExperimentalLayoutApi::class)

package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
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
import kotlin.math.roundToInt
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

private val PILES = listOf(Zone.LIBRARY, Zone.GRAVEYARD, Zone.EXILE, Zone.COMMAND)

private val Zone.short: String
    get() = if (this == Zone.COMMAND) "Command" else label

private class TableUi {
    var dragged by mutableStateOf<PlayCard?>(null)
    var from by mutableStateOf<Zone?>(null)
    var pointer by mutableStateOf(Offset.Zero)
    var over by mutableStateOf<Zone?>(null)
    var hover by mutableStateOf<PlayCard?>(null)
    var origin = Offset.Zero
    val targets = mutableMapOf<Zone, Rect>()

    fun zoneAt(p: Offset): Zone? =
        targets.entries.filter { it.value.contains(p) }.minByOrNull { it.value.width * it.value.height }?.key

    fun begin(pc: PlayCard, zone: Zone, p: Offset) {
        hover = null
        dragged = pc
        from = zone
        moveTo(p)
    }

    fun moveTo(p: Offset) {
        pointer = p
        over = zoneAt(p)
    }

    fun clear() {
        dragged = null
        from = null
        over = null
    }
}

private class CoordsRef {
    var c: LayoutCoordinates? = null
}

private class TableActions(
    val state: PlaytestState,
    val ui: TableUi,
    val onView: (CardEntity) -> Unit,
    val onOpen: (Zone) -> Unit,
    val onDrop: () -> Unit,
)

private const val UP = 1
private const val MOVED = 2
private const val LOST = 3

private suspend fun AwaitPointerEventScope.track(id: PointerId, start: Offset, slop: Float, consume: Boolean): Int {
    while (true) {
        val c = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return LOST
        if (!consume && c.isConsumed) return LOST
        if (consume) c.consume()
        if (!c.pressed) return UP
        if ((c.position - start).getDistance() > slop) return MOVED
    }
}

@Composable
private fun Modifier.cardInput(
    pc: PlayCard,
    zone: Zone,
    ui: TableUi,
    canDrag: Boolean,
    onTap: () -> Unit,
    onMenu: () -> Unit,
    onDrop: () -> Unit,
): Modifier {
    val card by rememberUpdatedState(pc)
    val dragOk by rememberUpdatedState(canDrag)
    val tap by rememberUpdatedState(onTap)
    val menu by rememberUpdatedState(onMenu)
    val drop by rememberUpdatedState(onDrop)
    val haptic = LocalHapticFeedback.current
    val ref = remember { CoordsRef() }
    DisposableEffect(pc.uid) {
        onDispose { if (ui.hover?.uid == pc.uid) ui.hover = null }
    }
    return this
        .onGloballyPositioned { ref.c = it }
        .pointerInput(zone) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent()
                    when (e.type) {
                        PointerEventType.Enter -> if (ui.dragged == null) ui.hover = card
                        PointerEventType.Exit -> if (ui.hover?.uid == card.uid) ui.hover = null
                        PointerEventType.Press -> if (e.buttons.isSecondaryPressed && !e.buttons.isPrimaryPressed) {
                            e.changes.forEach { it.consume() }
                            menu()
                        }
                    }
                }
            }
        }
        .pointerInput(zone) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.isConsumed) return@awaitEachGesture
                val mouse = down.type == PointerType.Mouse
                val slop = viewConfiguration.touchSlop
                val start = down.position
                val first = if (mouse) {
                    track(down.id, start, slop, consume = false)
                } else {
                    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { track(down.id, start, slop, consume = false) }
                }
                when (first) {
                    UP -> {
                        tap()
                        return@awaitEachGesture
                    }
                    LOST -> return@awaitEachGesture
                    MOVED -> if (!mouse || !dragOk) return@awaitEachGesture
                    null -> {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (!dragOk) {
                            menu()
                            return@awaitEachGesture
                        }
                        when (track(down.id, start, slop, consume = true)) {
                            UP -> {
                                menu()
                                return@awaitEachGesture
                            }
                            LOST -> return@awaitEachGesture
                        }
                    }
                }
                val toRoot = { p: Offset -> ref.c?.takeIf { it.isAttached }?.localToRoot(p) ?: p }
                val at = currentEvent.changes.firstOrNull { it.id == down.id }?.position ?: start
                ui.begin(card, zone, toRoot(at))
                try {
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        c.consume()
                        if (!c.pressed) {
                            drop()
                            break
                        }
                        ui.moveTo(toRoot(c.position))
                    }
                } finally {
                    ui.clear()
                }
            }
        }
}

private fun Modifier.dropTarget(ui: TableUi, zone: Zone): Modifier =
    onGloballyPositioned { ui.targets[zone] = it.boundsInRoot() }

@Composable
private fun Modifier.highlight(on: Boolean): Modifier {
    val c = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(8.dp)
    return if (on) border(2.dp, c, shape).background(c.copy(alpha = 0.08f), shape) else this
}

private fun handleKey(e: KeyEvent, state: PlaytestState): Boolean {
    if (e.type != KeyEventType.KeyDown || e.isAltPressed || e.isMetaPressed) return false
    if (e.isCtrlPressed) {
        if (e.key != Key.Z) return false
        state.undo()
        return true
    }
    if (state.game?.stage != Stage.PLAY) return false
    when (e.key) {
        Key.D -> state.update { it.draw(1) }
        Key.N -> state.update { it.nextTurn() }
        Key.U -> state.update { it.untapAll() }
        else -> return false
    }
    return true
}

private fun drop(state: PlaytestState, ui: TableUi) {
    val pc = ui.dragged ?: return
    val from = ui.from ?: return
    val to = ui.over ?: return
    if (to == from || to == Zone.COMMAND && !pc.commander) return
    state.update { it.move(pc.uid, to) }
}

@Composable
fun PlaytestTable(state: PlaytestState, modifier: Modifier = Modifier) {
    val g = state.game
    if (g == null) {
        Text("Loading deck…", modifier.padding(24.dp))
        return
    }
    val ui = remember { TableUi() }
    var zoneOpen by remember { mutableStateOf<Zone?>(null) }
    var viewing by remember { mutableStateOf<CardEntity?>(null) }
    var logOpen by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(zoneOpen, viewing, logOpen) {
        if (zoneOpen == null && viewing == null && !logOpen) runCatching { focus.requestFocus() }
    }
    val table = TableActions(
        state = state,
        ui = ui,
        onView = { viewing = it },
        onOpen = { zoneOpen = it },
        onDrop = { drop(state, ui) },
    )

    BoxWithConstraints(
        modifier
            .onGloballyPositioned { ui.origin = it.positionInRoot() }
            .focusRequester(focus)
            .onKeyEvent { handleKey(it, state) }
            .focusable()
    ) {
        val wide = maxWidth >= 720.dp
        val fieldW = if (wide) 96.dp else 58.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    StatusBar(state, g, wide = true, onLog = {})
                    HorizontalDivider()
                    Battlefield(g, fieldW, table, Modifier.weight(1f))
                    HorizontalDivider()
                    Hand(g, 124.dp, table)
                }
                VerticalDivider()
                SidePanel(g, table, Modifier.width(236.dp).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                StatusBar(state, g, wide = false, onLog = { logOpen = true })
                HorizontalDivider()
                Battlefield(g, fieldW, table, Modifier.weight(1f))
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                ) {
                    PILES.forEach { z -> if (z != Zone.COMMAND || g.hasCommander) Pile(z, g, 46.dp, table) }
                }
                Hand(g, 78.dp, table)
            }
        }
        DragGhost(ui, fieldW)
    }

    zoneOpen?.let { z ->
        ZoneDialog(z, g, state, onView = { viewing = it }, onDismiss = { zoneOpen = null })
    }
    if (logOpen) {
        AlertDialog(
            onDismissRequest = { logOpen = false },
            confirmButton = { TextButton(onClick = { logOpen = false }) { Text("Close") } },
            title = { Text("Turn log") },
            text = { TurnLog(g, Modifier.heightIn(max = 420.dp)) },
        )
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
private fun StatusBar(state: PlaytestState, g: Game, wide: Boolean, onLog: () -> Unit) {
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
        if (g.stage == Stage.PLAY) {
            val lands = g.lands
            val land = when (g.landsThisTurn) {
                0 -> "Land: not played"
                1 -> "Land: played"
                else -> "Lands: ${g.landsThisTurn} played"
            }
            Text(
                "$land  ·  Mana: ${lands.count { !it.tapped }} of ${lands.size} untapped",
                style = MaterialTheme.typography.bodySmall,
                color = if (g.landsThisTurn > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        g.note?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp),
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
                }
            }
            if (!wide) TextButton(onClick = onLog) { Text("Log") }
            TextButton(onClick = { state.restart() }) { Text("New game") }
        }
    }
}

@Composable
private fun Battlefield(g: Game, width: Dp, t: TableActions, modifier: Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(6.dp)
            .dropTarget(t.ui, Zone.BATTLEFIELD)
            .highlight(t.ui.over == Zone.BATTLEFIELD && t.ui.from != Zone.BATTLEFIELD)
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val field = g.cards(Zone.BATTLEFIELD)
            val lands = field.filter { it.card.typeLine.contains("Land") && !it.token }
            val others = field.filter { it !in lands }
            if (field.isEmpty()) {
                Text(
                    if (g.stage == Stage.PLAY) {
                        "Tap a card in your hand to play it, or drag it here.\nTap a card on the battlefield to tap it. Long-press or right-click a card for more."
                    } else {
                        "Keep a hand to start."
                    },
                    Modifier.padding(8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (others.isNotEmpty()) FieldRow(others, width, t)
            if (lands.isNotEmpty()) FieldRow(lands, width, t)
        }
    }
}

@Composable
private fun FieldRow(cards: List<PlayCard>, width: Dp, t: TableActions) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        cards.forEach { pc ->
            var menu by remember { mutableStateOf(false) }
            Box {
                TableCard(
                    pc,
                    width,
                    faded = t.ui.dragged?.uid == pc.uid,
                    modifier = Modifier.cardInput(
                        pc, Zone.BATTLEFIELD, t.ui,
                        canDrag = true,
                        onTap = { t.state.update { it.toggleTap(pc.uid) } },
                        onMenu = { menu = true },
                        onDrop = t.onDrop,
                    ),
                )
                CardMenu(menu, pc, Zone.BATTLEFIELD, t.state, t.onView) { menu = false }
            }
        }
    }
}

@Composable
private fun Hand(g: Game, width: Dp, t: TableActions) {
    val hand = g.cards(Zone.HAND)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(6.dp)
            .dropTarget(t.ui, Zone.HAND)
            .highlight(t.ui.over == Zone.HAND && t.ui.from != Zone.HAND)
            .padding(4.dp)
    ) {
        Text("Hand ${hand.size}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 4.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).heightIn(min = width * 1.4f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            hand.forEach { pc ->
                var menu by remember { mutableStateOf(false) }
                Box {
                    TableCard(
                        pc,
                        width,
                        faded = t.ui.dragged?.uid == pc.uid,
                        modifier = Modifier.cardInput(
                            pc, Zone.HAND, t.ui,
                            canDrag = g.stage == Stage.PLAY,
                            onTap = {
                                when (g.stage) {
                                    Stage.BOTTOM -> t.state.update { it.putOnBottom(pc.uid) }
                                    Stage.MULLIGAN -> t.onView(pc.card)
                                    Stage.PLAY -> t.state.update { it.move(pc.uid, Zone.BATTLEFIELD) }
                                }
                            },
                            onMenu = { if (g.stage == Stage.PLAY) menu = true else t.onView(pc.card) },
                            onDrop = t.onDrop,
                        ),
                    )
                    CardMenu(menu, pc, Zone.HAND, t.state, t.onView) { menu = false }
                }
            }
        }
    }
}

@Composable
private fun CardBack(modifier: Modifier = Modifier) {
    Box(
        modifier.background(Brush.linearGradient(listOf(Color(0xFF6D4C41), Color(0xFF3E2723)))),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize(0.7f)
                .border(2.dp, Color(0xFFBCAAA4).copy(alpha = 0.6f), RoundedCornerShape(50))
        )
    }
}

@Composable
private fun Pile(zone: Zone, g: Game, width: Dp, t: TableActions) {
    val cards = g.cards(zone)
    val top = if (zone == Zone.LIBRARY) cards.firstOrNull() else cards.lastOrNull()
    val shape = RoundedCornerShape(width / 16)
    val accepts = zone != Zone.COMMAND || t.ui.dragged?.commander == true
    Column(
        Modifier
            .dropTarget(t.ui, zone)
            .highlight(t.ui.over == zone && t.ui.from != zone && accepts)
            .padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(width, width * 1.4f)
                .clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                .then(
                    if (top == null) {
                        Modifier.clickable { t.onOpen(zone) }
                    } else {
                        Modifier.cardInput(
                            top, zone, t.ui,
                            canDrag = g.stage == Stage.PLAY,
                            onTap = { t.onOpen(zone) },
                            onMenu = { t.onOpen(zone) },
                            onDrop = t.onDrop,
                        )
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                top == null -> Unit
                zone == Zone.LIBRARY -> CardBack(Modifier.fillMaxSize())
                else -> AsyncImage(
                    model = top.card.imageNormal ?: top.card.imageSmall,
                    contentDescription = top.card.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            "${zone.short} ${cards.size}",
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun SidePanel(g: Game, t: TableActions, modifier: Modifier) {
    Column(modifier.padding(8.dp)) {
        val piles = PILES.filter { it != Zone.COMMAND || g.hasCommander }
        piles.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { Pile(it, g, 92.dp, t) }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 6.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column {
                Text("Turn log", style = MaterialTheme.typography.labelLarge)
                TurnLog(g, Modifier.fillMaxSize())
            }
            val hover = t.ui.hover
            if (hover != null && t.ui.dragged == null) {
                AsyncImage(
                    model = hover.card.imageNormal ?: hover.card.imageSmall,
                    contentDescription = hover.card.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(CARD_RATIO)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface),
                )
            }
        }
        Text(
            "Keys: D draw · N next turn · U untap all · Ctrl+Z undo. Right-click a card for more.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun TurnLog(g: Game, modifier: Modifier) {
    val turns = g.log.groupBy { it.turn }.entries.reversed()
    if (turns.isEmpty()) {
        Text("Nothing yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    LazyColumn(modifier) {
        turns.forEach { (turn, lines) ->
            item(key = "t$turn") {
                Text(
                    if (turn == 0) "Opening hand" else "Turn $turn",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                )
            }
            items(lines) { line ->
                Text(line.text, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun DragGhost(ui: TableUi, width: Dp) {
    val pc = ui.dragged ?: return
    val shape = RoundedCornerShape(width / 20)
    Box(
        Modifier
            .offset {
                val w = width.toPx()
                IntOffset(
                    (ui.pointer.x - ui.origin.x - w / 2).roundToInt(),
                    (ui.pointer.y - ui.origin.y - w * 0.7f).roundToInt(),
                )
            }
            .size(width, width * 1.4f)
            .graphicsLayer {
                alpha = 0.9f
                rotationZ = -4f
                shadowElevation = 12f
                this.shape = shape
                clip = true
            }
    ) {
        if (ui.from == Zone.LIBRARY) {
            CardBack(Modifier.fillMaxSize())
        } else {
            AsyncImage(
                model = pc.card.imageNormal ?: pc.card.imageSmall,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
    }
}

@Composable
private fun TableCard(pc: PlayCard, width: Dp, faded: Boolean, modifier: Modifier) {
    val height = width * 1.4f
    Box(
        modifier
            .size(if (pc.tapped) height else width, if (pc.tapped) width else height)
            .graphicsLayer { alpha = if (faded) 0.3f else 1f },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .requiredSize(width, height)
                .then(if (pc.tapped) Modifier.rotate(90f) else Modifier)
                .clip(RoundedCornerShape(width / 20))
                .background(MaterialTheme.colorScheme.surfaceVariant),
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
    val cards = g.cards(zone).let { if (zone == Zone.LIBRARY) it else it.reversed() }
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
                }
                Text(
                    if (zone == Zone.LIBRARY) "Top card first. Tap a card to move it." else "Newest first. Tap a card to move it.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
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
