package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import com.mikerspp.mtglibrary.data.price
import com.mikerspp.mtglibrary.data.format
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.BOARD_MAIN
import com.mikerspp.mtglibrary.data.BOARD_MAYBE
import com.mikerspp.mtglibrary.data.BOARD_SIDE
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.DeckFormat
import com.mikerspp.mtglibrary.data.DeckLine
import com.mikerspp.mtglibrary.data.DeckReport
import com.mikerspp.mtglibrary.data.Legality
import com.mikerspp.mtglibrary.data.OwnedCard
import com.mikerspp.mtglibrary.data.boardLabel
import com.mikerspp.mtglibrary.data.legalityIn
import com.mikerspp.mtglibrary.data.matchesColors
import com.mikerspp.mtglibrary.data.missingText
import com.mikerspp.mtglibrary.data.total
import com.mikerspp.mtglibrary.ui.views.CardItem
import com.mikerspp.mtglibrary.ui.views.primaryType
import com.mikerspp.mtglibrary.ui.views.typeRank
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val DECK_TYPES = listOf("Creature", "Instant", "Sorcery", "Artifact", "Enchantment", "Planeswalker", "Land", "Battle")

@Composable
fun FormatPicker(format: DeckFormat, onPick: (DeckFormat) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Format: ${format.label}", Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DeckFormat.entries.forEach { f ->
                DropdownMenuItem(
                    text = { Text(f.label) },
                    trailingIcon = { if (f == format) Icon(Icons.Default.Check, null) },
                    onClick = {
                        onPick(f)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
fun FormatDialog(current: DeckFormat, onDismiss: () -> Unit, onPick: (DeckFormat) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Format") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                DeckFormat.entries.forEach { f ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(f) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = f == current, onClick = null)
                        Text(f.label, Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
fun NewDeckDialog(
    onDismiss: () -> Unit,
    suggestCommanders: suspend (String) -> List<String>,
    onCreate: suspend (name: String, format: String, commanders: List<String>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var format by remember { mutableStateOf(DeckFormat.CASUAL) }
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(listOf<String>()) }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val commander = format == DeckFormat.COMMANDER

    LaunchedEffect(query, commander) {
        val q = query.trim()
        if (!commander || q.length < 2) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        suggestions = try {
            suggestCommanders(q)
        } catch (e: Exception) {
            emptyList()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New deck") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = { Text("Name") },
                    modifier = Modifier.fillMaxWidth(),
                )
                FormatPicker(format, { format = it }, Modifier.fillMaxWidth())
                if (commander) {
                    picked.forEach { n ->
                        FilterChip(
                            selected = true,
                            onClick = { picked = picked - n },
                            label = { Text(n, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingIcon = { Icon(Icons.Default.Close, "Remove") },
                        )
                    }
                    if (picked.size < 2) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            placeholder = { Text(if (picked.isEmpty()) "Commander (optional)" else "Partner (optional)") },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        suggestions.filter { it !in picked }.take(6).forEach { s ->
                            Text(
                                s,
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        picked = picked + s
                                        query = ""
                                    }
                                    .padding(vertical = 8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val commanders = if (commander) picked else emptyList()
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            onCreate(name.trim().ifBlank { commanders.joinToString(" + ") }, format.id, commanders)
                        } catch (e: Exception) {
                            error = "Failed: ${e.message ?: "network error"}"
                        }
                        busy = false
                    }
                },
                enabled = !busy && (name.isNotBlank() || (commander && picked.isNotEmpty())),
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun DeckSummaryLine(report: DeckReport, onMissing: () -> Unit, modifier: Modifier = Modifier) {
    val error = MaterialTheme.colorScheme.error
    val text = buildAnnotatedString {
        append("${report.format.label} · ${report.sizeText}")
        withStyle(SpanStyle(color = error)) {
            report.sizeNote?.let { append(" · $it") }
            if (report.missing > 0) append(" · ${report.missing} missing")
            if (report.shared > 0) append(" · ${report.shared} shared")
            if (report.overLimit > 0) {
                val word = if (report.commanderFormat) "duplicate" else "over limit"
                append(" · ${report.overLimit} $word${if (report.commanderFormat && report.overLimit > 1) "s" else ""}")
            }
            if (report.offColor > 0) append(" · ${report.offColor} off-color")
            if (report.banned > 0) append(" · ${report.banned} banned")
            if (report.notLegal > 0) append(" · ${report.notLegal} not legal")
        }
    }
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.then(if (report.missing > 0) Modifier.clickable(onClick = onMissing) else Modifier),
    )
}

@Composable
fun BoardChips(report: DeckReport, board: String, onBoard: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = board == BOARD_MAIN, onClick = { onBoard(BOARD_MAIN) }, label = { Text("Main ${report.total}") })
        if (!report.commanderFormat || report.sideTotal > 0 || board == BOARD_SIDE) {
            FilterChip(selected = board == BOARD_SIDE, onClick = { onBoard(BOARD_SIDE) }, label = { Text("Sideboard ${report.sideTotal}") })
        }
        FilterChip(selected = board == BOARD_MAYBE, onClick = { onBoard(BOARD_MAYBE) }, label = { Text("Maybe ${report.maybeTotal}") })
    }
}

fun deckCardItems(report: DeckReport, board: String): Pair<Pair<String, List<CardItem>>?, List<CardItem>> {
    fun item(l: DeckLine): CardItem {
        val check = report.checkOf(l)
        return CardItem(key = l.card.oracleId, card = l.card, quantity = l.quantity, warn = check.warn, dim = check.short)
    }
    val rest = report.board(board)
        .filter { !report.isCommander(it) }
        .sortedWith(compareBy({ typeRank(it.card.typeLine) }, { it.card.cmc }, { it.card.name.lowercase() }))
    val pinned = if (board == BOARD_MAIN && report.hasCommander) "Commander" to report.commanders.map { item(it) } else null
    return pinned to rest.map { item(it) }
}

fun lineNotes(line: DeckLine, report: DeckReport): List<String> {
    val check = report.checkOf(line)
    return buildList {
        if (check.offColor) add("off-color")
        if (check.overLimit) {
            add(
                when {
                    report.commanderFormat -> "singleton"
                    line.card.legalityIn(report.format) == Legality.RESTRICTED -> "restricted"
                    else -> "max ${report.format.maxCopies}"
                }
            )
        }
        when (check.illegal) {
            Legality.BANNED -> add("banned")
            Legality.NOT_LEGAL -> add("not legal")
            else -> Unit
        }
        if (check.shared) add("shared, need ${line.needed}")
    }
}

@Composable
fun DeckRow(line: DeckLine, report: DeckReport, showType: Boolean, onClick: () -> Unit, onQuantity: (Int) -> Unit) {
    val error = MaterialTheme.colorScheme.error
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val check = report.checkOf(line)
    val info = buildAnnotatedString {
        if (line.card.manaCost.isNotEmpty()) append("${line.card.manaCost} · ")
        if (showType) append("${line.card.typeLine} · ")
        withStyle(SpanStyle(color = if (check.short) error else muted)) { append("own ${line.owned}") }
        withStyle(SpanStyle(color = error)) { lineNotes(line, report).forEach { append(" · $it") } }
    }
    ListItem(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface)
            .background(colorBrush(line.card.colors, 0.22f))
            .clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { CardThumb(line.card.imageSmall, 36.dp) },
        headlineContent = { Text(line.card.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(info, maxLines = 2, overflow = TextOverflow.Ellipsis) },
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

private val PIP = Regex("\\{([^}]*)\\}")

private fun pips(cost: String, color: Char): Int = PIP.findAll(cost.substringBefore(" // ")).count { color in it.groupValues[1] }

private fun price(card: CardEntity): Double = card.price() ?: card.price(foil = true) ?: 0.0

@Composable
fun DeckStatsContent(report: DeckReport) {
    val main = report.board(BOARD_MAIN)
    val lands = main.filter { primaryType(it.card.typeLine) == "Land" }.sumOf { it.quantity }
    val spells = main.filter { primaryType(it.card.typeLine) != "Land" }
    val spellCount = spells.sumOf { it.quantity }
    val curve = IntArray(8).also { arr -> spells.forEach { arr[minOf(it.card.cmc.toInt(), 7)] += it.quantity } }
    val average = if (spellCount == 0) 0.0 else spells.sumOf { it.card.cmc * it.quantity } / spellCount
    val types = main.groupBy { primaryType(it.card.typeLine) }
        .map { (type, list) -> Triple(type, list.sumOf { it.quantity }, typeRank(list.first().card.typeLine)) }
        .sortedBy { it.third }
    val pipCounts = "WUBRG".map { c -> c to main.sumOf { pips(it.card.manaCost, c) * it.quantity } }.filter { it.second > 0 }
    val value = report.lines.filter { it.board != BOARD_MAYBE }.sumOf { it.quantity * price(it.card) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Mana curve", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        val top = maxOf(curve.maxOrNull() ?: 0, 1)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            curve.forEachIndexed { mv, n ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$n", style = MaterialTheme.typography.labelSmall)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height((90f * n / top).dp.coerceAtLeast(2.dp))
                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Text(if (mv == 7) "7+" else "$mv", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text(
            "Lands $lands · Spells $spellCount · Avg mana value ${"%.2f".format(average)}",
            style = MaterialTheme.typography.bodyMedium,
        )
        HorizontalDivider()
        Text("Types", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        types.forEach { (type, n, _) ->
            Row(Modifier.fillMaxWidth()) {
                Text(type, Modifier.weight(1f))
                Text("$n")
            }
        }
        if (pipCounts.isNotEmpty()) {
            HorizontalDivider()
            Text("Mana symbols", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pipCounts.forEach { (c, n) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(manaColors(c.toString()).first())
                        )
                        Text(" $n")
                    }
                }
            }
        }
        HorizontalDivider()
        Text("Value ${format(value)}", style = MaterialTheme.typography.titleSmall)
        if (report.missing > 0) {
            Text("To finish ${format(report.missingCost)} (${report.missing} cards)", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun MissingDialog(report: DeckReport, onDismiss: () -> Unit, onWants: suspend (List<CardEntity>) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    val cards = report.missingCards
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Missing cards (${report.missing})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cards.isEmpty()) Text("Nothing missing.")
                Column(
                    Modifier
                        .heightIn(max = 340.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    cards.forEach { m ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${m.count}× ${m.card.name}", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(format(m.card.price() ?: m.card.price(foil = true)), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (cards.isNotEmpty()) Text("Cost to finish ${format(report.missingCost)}", style = MaterialTheme.typography.titleSmall)
                status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            Row {
                TextButton(
                    onClick = {
                        scope.launch {
                            onWants(cards.map { it.card })
                            status = "Added ${cards.size} to wishlist"
                        }
                    },
                    enabled = cards.isNotEmpty(),
                ) { Text("Add to wishlist") }
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(missingText(cards)))
                        status = "List copied"
                    },
                    enabled = cards.isNotEmpty(),
                ) { Text("Copy list") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private fun scryfallQuery(query: String, colors: Set<Char>, types: Set<String>, mana: Int?, identity: String?, format: DeckFormat?): String? {
    val q = query.trim()
    val filters = buildList {
        val picked = "WUBRG".filter { it in colors }
        if (picked.isNotEmpty()) {
            add("c<=$picked")
            if ('C' !in colors) add("-c:c")
        } else if ('C' in colors) {
            add("c:c")
        }
        if (types.isNotEmpty()) add(types.joinToString(" or ", "(", ")") { "t:" + it.lowercase() })
        if (mana != null) add(if (mana >= 7) "mv>=7" else "mv=$mana")
    }
    if (q.length < 2 && filters.isEmpty()) return null
    val scope = buildList {
        if (identity != null) add(if (identity.isEmpty()) "id:c" else "id<=$identity")
        if (format != null) add("f:${format.id}")
    }
    return (listOf(q) + filters + scope + "game:paper").filter { it.isNotEmpty() }.joinToString(" ")
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
fun AddCardsPanel(
    owned: List<OwnedCard>,
    report: DeckReport,
    board: String,
    search: suspend (String) -> List<CardEntity>,
    onAdd: (CardEntity) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var allCards by remember { mutableStateOf(false) }
    var colors by remember { mutableStateOf(setOf<Char>()) }
    var types by remember { mutableStateOf(setOf<String>()) }
    var mana by remember { mutableStateOf<Int?>(null) }
    var inIdentity by remember { mutableStateOf(report.hasCommander) }
    var legalOnly by remember { mutableStateOf(report.format.checked) }
    var remote by remember { mutableStateOf<List<CardEntity>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }

    val identity = if (inIdentity && report.hasCommander) report.identity else null
    val format = if (legalOnly && report.format.checked) report.format else null
    val ownedCounts = remember(owned) { owned.groupBy { it.card.oracleId }.mapValues { (_, l) -> l.sumOf { it.total } } }
    val inDeck = remember(report, board) { report.board(board).associate { it.card.oracleId to it.quantity } }

    fun passes(c: CardEntity): Boolean {
        val m = mana
        return matchesColors(c.colors, colors) &&
            (types.isEmpty() || types.any { c.typeLine.contains(it, ignoreCase = true) }) &&
            (m == null || (if (m >= 7) c.cmc >= 7 else c.cmc.toInt() == m)) &&
            (identity == null || c.colorIdentity.all { it in identity }) &&
            (format == null || c.legalityIn(format).let { it == null || it == Legality.LEGAL || it == Legality.RESTRICTED })
    }

    val local = remember(owned, query, colors, types, mana, identity, format) {
        val q = query.trim()
        owned.asSequence()
            .map { it.card }
            .distinctBy { it.oracleId }
            .filter { (q.isEmpty() || it.name.contains(q, ignoreCase = true)) && passes(it) }
            .sortedBy { it.name.lowercase() }
            .take(150)
            .toList()
    }
    val remoteQuery = scryfallQuery(query, colors, types, mana, identity, format)
    LaunchedEffect(allCards, remoteQuery) {
        if (!allCards || remoteQuery == null) {
            remote = null
            loading = false
            return@LaunchedEffect
        }
        delay(400)
        loading = true
        error = null
        remote = try {
            search(remoteQuery)
        } catch (e: Exception) {
            error = "Search failed. Check the connection."
            emptyList()
        }
        loading = false
    }
    val shown = if (allCards) remote.orEmpty() else local
    var zoom by remember { mutableStateOf<CardEntity?>(null) }
    fun add(c: CardEntity) {
        onAdd(c)
        status = "Added ${c.name}"
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Add to ${boardLabel(board)}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            GalleryToggle()
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close") }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Card name") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            modifier = Modifier.fillMaxWidth(),
        )
        ChipRow {
            FilterChip(selected = !allCards, onClick = { allCards = false }, label = { Text("My cards") })
            FilterChip(selected = allCards, onClick = { allCards = true }, label = { Text("All cards") })
            if (report.hasCommander) {
                FilterChip(selected = inIdentity, onClick = { inIdentity = !inIdentity }, label = { Text("Commander colors") })
            }
            if (report.format.checked) {
                FilterChip(selected = legalOnly, onClick = { legalOnly = !legalOnly }, label = { Text("Legal in ${report.format.label}") })
            }
        }
        ChipRow {
            "WUBRGC".forEach { c ->
                FilterChip(
                    selected = c in colors,
                    onClick = { colors = if (c in colors) colors - c else colors + c },
                    label = { Text(c.toString()) },
                    leadingIcon = {
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(manaColors(if (c == 'C') "" else c.toString()).first())
                        )
                    },
                )
            }
        }
        ChipRow {
            DECK_TYPES.forEach { t ->
                FilterChip(selected = t in types, onClick = { types = if (t in types) types - t else types + t }, label = { Text(t) })
            }
        }
        ChipRow {
            (0..7).forEach { mv ->
                FilterChip(
                    selected = mana == mv,
                    onClick = { mana = if (mana == mv) null else mv },
                    label = { Text(if (mv == 7) "7+" else "$mv") },
                )
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        if (shown.isEmpty() && !loading) {
            Text(
                when {
                    allCards && remoteQuery == null -> "Type a name or pick a filter."
                    allCards -> "No cards found."
                    owned.isEmpty() -> "Your library is empty. Try All cards."
                    else -> "No cards match. Try All cards."
                },
                Modifier.padding(16.dp),
            )
        }
        if (PickerView.gallery) {
            if (shown.isNotEmpty()) {
                Text(
                    "Tap a card to add it. Long-press or right-click to read it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(GALLERY_MIN),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                gridItems(shown, key = { it.id }) { c ->
                    val own = ownedCounts[c.oracleId] ?: 0
                    val here = inDeck[c.oracleId] ?: 0
                    PickTile(
                        c,
                        picked = here > 0,
                        badges = listOfNotNull("own $own", if (here > 0) "in deck $here" else null),
                        onTap = { add(c) },
                        onZoom = { zoom = c },
                    )
                }
            }
        } else LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { c ->
                val own = ownedCounts[c.oracleId] ?: 0
                val here = inDeck[c.oracleId] ?: 0
                val add = { add(c) }
                ListItem(
                    modifier = Modifier.clickable(onClick = add),
                    leadingContent = { CardThumb(c.imageSmall, 36.dp) },
                    headlineContent = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(
                            "${if (c.manaCost.isNotEmpty()) c.manaCost + " · " else ""}${c.typeLine}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(64.dp)) {
                                Text("own $own", style = MaterialTheme.typography.bodySmall)
                                if (here > 0) Text("in deck $here", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = add) { Icon(Icons.Default.Add, "Add") }
                        }
                    },
                )
            }
        }
    }
    zoom?.let { c ->
        ZoomDialog(c, onDismiss = { zoom = null }) {
            TextButton(onClick = {
                add(c)
                zoom = null
            }) { Text("Add") }
        }
    }
}
