package com.mikerspp.mtglibrary.desktop.ui

import com.mikerspp.mtglibrary.ui.TrendSince
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.pt
import com.mikerspp.mtglibrary.data.BOARD_MAIN
import com.mikerspp.mtglibrary.data.BOARD_MAYBE
import com.mikerspp.mtglibrary.data.BOARD_SIDE
import com.mikerspp.mtglibrary.data.FORMAT_COMMANDER
import com.mikerspp.mtglibrary.data.boardLabel
import com.mikerspp.mtglibrary.data.deckCardKey
import com.mikerspp.mtglibrary.ui.FlipCardImage
import com.mikerspp.mtglibrary.data.matchesPrinting
import com.mikerspp.mtglibrary.desktop.DesktopRepository
import com.mikerspp.mtglibrary.ui.CardThumb
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.data.format
import com.mikerspp.mtglibrary.data.price
import com.mikerspp.mtglibrary.ui.PriceLines
import com.mikerspp.mtglibrary.ui.PriceHistory
import com.mikerspp.mtglibrary.ui.cardChartSeries
import com.mikerspp.mtglibrary.data.Prices
import com.mikerspp.mtglibrary.ui.largeImage
import com.mikerspp.mtglibrary.ui.MoveCopiesDialog
import com.mikerspp.mtglibrary.ui.OwnedPrintings
import com.mikerspp.mtglibrary.ui.PrintingList
import com.mikerspp.mtglibrary.ui.printingLabel
import com.mikerspp.mtglibrary.ui.euro
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CardDetail(
    repo: DesktopRepository,
    cardId: String,
    ids: List<String>,
    deckUid: String?,
    onSelect: (String) -> Unit,
    onClose: () -> Unit,
) {
    val lib by repo.lib.collectAsState()
    val decks by repo.decks.collectAsState()
    val locked by repo.locked.collectAsState()
    val history by remember(cardId) { repo.cardPrices(cardId) }.collectAsState(emptyList())
    val card = lib.cards[cardId]
    var showPrints by remember { mutableStateOf(false) }
    var addPrints by remember { mutableStateOf(false) }
    var moveTo by remember { mutableStateOf<CardEntity?>(null) }
    var deckMenu by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val index = ids.indexOf(cardId)

    Column(
        Modifier
            .width(380.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onSelect(ids[index - 1]) }, enabled = index > 0) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Previous")
            }
            Text(if (index >= 0) "${index + 1} of ${ids.size}" else "", style = MaterialTheme.typography.labelLarge)
            IconButton(onClick = { onSelect(ids[index + 1]) }, enabled = index >= 0 && index < ids.lastIndex) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, "Next")
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close") }
        }
        if (card == null) {
            Text("Card not found.")
        } else {
        val entry = lib.entries[card.id]
        val normal = entry?.quantity ?: 0
        val foils = entry?.foilQuantity ?: 0
        val ownedAll = repo.ownedCopies(card.oracleId)

        LaunchedEffect(card.id) {
            if (card.backImage == null && card.name.contains(" // ")) {
                try {
                    repo.refreshCards(listOf(card.id))
                } catch (e: Exception) {
                    Unit
                }
            }
        }
        FlipCardImage(card, hiRes = true, modifier = Modifier.fillMaxWidth())
        Text(card.name, style = MaterialTheme.typography.titleLarge)
        Text(card.typeLine + (card.pt?.let { "  ·  $it" } ?: ""), style = MaterialTheme.typography.bodyLarge)
        if (card.manaCost.isNotEmpty()) Text(card.manaCost, style = MaterialTheme.typography.bodyMedium)
        Text(
            "${card.setName} · ${card.setCode.uppercase()} #${card.collectorNumber} · ${card.rarity.replaceFirstChar { it.uppercase() }}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PriceLines(card)

        if (deckUid != null) {
            val deck = lib.decks[deckUid]
            if (deck != null) {
                val inDeck = lib.deckCards[deckCardKey(deckUid, card.oracleId)]?.quantity ?: 0
                HorizontalDivider()
                Text(deck.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                listOf(BOARD_MAIN, BOARD_SIDE, BOARD_MAYBE).forEach { board ->
                    val dc = lib.deckCards[deckCardKey(deckUid, card.oracleId, board)]
                    val n = dc?.quantity ?: 0
                    if (board != BOARD_SIDE || deck.format != FORMAT_COMMANDER || n > 0) {
                        Stepper(if (board == BOARD_MAIN) "In deck" else boardLabel(board), n,
                            onMinus = { repo.setDeckQuantity(deckUid, card.oracleId, dc?.cardId ?: card.id, n - 1, board = board) },
                            onPlus = { repo.addToDeck(deckUid, card, 1, board) },
                        )
                    }
                }
                if (deck.format == FORMAT_COMMANDER) {
                    val isCommander = card.oracleId == deck.commander1 || card.oracleId == deck.commander2
                    OutlinedButton(
                        onClick = { repo.setCommander(deckUid, card.oracleId, !isCommander) },
                        enabled = isCommander || inDeck > 0,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (isCommander) "Remove as commander" else "Set as commander") }
                    if (!isCommander && deck.commander1 != null && deck.commander2 != null) {
                        Text("Deck has 2 commanders. This replaces the second.", style = MaterialTheme.typography.bodySmall)
                    } else if (!isCommander && deck.commander1 != null) {
                        Text("Adds a second commander (partner).", style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
            }
        }

        Text("In library", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Stepper("Normal", normal, onMinus = { repo.setQuantity(card.id, normal - 1) }, onPlus = { repo.add(card.id) })
        Stepper("✦ Foil", foils, onMinus = { repo.setQuantity(card.id, foils - 1, foil = true) }, onPlus = { repo.add(card.id, foil = true) })
        if (ownedAll > normal + foils) {
            Text("$ownedAll copies across all printings", style = MaterialTheme.typography.bodySmall)
        }
        if (entry != null && !entry.printingChosen) {
            Text("Printing not confirmed", color = MaterialTheme.colorScheme.tertiary)
        }
        OwnedPrintings(
            remember(lib, card.oracleId) {
                repo.owned.value.filter { it.card.oracleId == card.oracleId }.sortedByDescending { it.card.releasedAt }
            },
            card.id,
        ) { onSelect(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { addPrints = true }, modifier = Modifier.weight(1f)) { Text("Add printing") }
            OutlinedButton(onClick = { showPrints = true }, modifier = Modifier.weight(1f)) {
                Text(if (normal + foils > 0) "Move copies" else "Other printing")
            }
        }
        if (deckUid == null) {
            Box {
                OutlinedButton(onClick = { deckMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("Add to deck") }
                DropdownMenu(expanded = deckMenu, onDismissRequest = { deckMenu = false }) {
                    if (decks.isEmpty()) DropdownMenuItem(text = { Text("No decks yet") }, onClick = { deckMenu = false })
                    decks.forEach { d ->
                        DropdownMenuItem(text = { Text(d.name) }, onClick = {
                            repo.addToDeck(d.uid, card)
                            deckMenu = false
                        })
                    }
                }
            }
        }
        val wanted = card.oracleId in lib.wants
        OutlinedButton(
            onClick = { if (wanted) repo.removeWant(card.oracleId) else repo.addWant(card) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (wanted) "Remove from wishlist" else "Add to wishlist") }
        if (normal + foils > 0) {
            val b = lib.binder[card.id]
            val forTrade = minOf(b?.quantity ?: 0, normal)
            val forTradeFoil = minOf(b?.foilQuantity ?: 0, foils)
            val lockedHere = locked[card.id] ?: 0
            HorizontalDivider()
            Text("Trade binder", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            if (normal > 0) {
                Stepper("For trade", forTrade,
                    onMinus = { repo.setForTrade(card.id, forTrade - 1, forTradeFoil) },
                    onPlus = { if (forTrade < normal) repo.setForTrade(card.id, forTrade + 1, forTradeFoil) },
                )
            }
            if (foils > 0) {
                Stepper("✦ For trade", forTradeFoil,
                    onMinus = { repo.setForTrade(card.id, forTrade, forTradeFoil - 1) },
                    onPlus = { if (forTradeFoil < foils) repo.setForTrade(card.id, forTrade, forTradeFoil + 1) },
                )
            }
            if (lockedHere > 0) {
                Text("$lockedHere locked in a pending trade", color = MaterialTheme.colorScheme.tertiary)
            }
            HorizontalDivider()
        }
        if (normal + foils > 0) {
            TextButton(
                onClick = { confirmRemove = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Remove from library") }
        }
        val uses = lib.deckCards.values.filter { it.oracleId == card.oracleId }.mapNotNull { dc ->
            lib.decks[dc.deckUid]?.let {
                (if (dc.board == BOARD_MAIN) it.name else "${it.name} (${boardLabel(dc.board).lowercase()})") to dc.quantity
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        if (normal + foils > 0) TrendSince(card, foils > 0 && normal == 0)
        PriceHistory("Price history", cardChartSeries(history, Prices.main), Prices.main)
        if (uses.isNotEmpty()) {
            Text("In decks", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            uses.sortedBy { it.first.lowercase() }.forEach { (name, q) -> Text("$q× $name") }
        }

        if (addPrints) {
            PrintsDialog(repo, card, addMode = true, onDismiss = { addPrints = false }) {}
        }
        if (showPrints) {
            PrintsDialog(repo, card, addMode = false, onDismiss = { showPrints = false }) { picked ->
                showPrints = false
                if (entry != null && picked.id != card.id && normal + foils > 1) {
                    moveTo = picked
                } else {
                    if (entry != null) repo.changePrinting(card.id, picked) else repo.cacheCard(picked)
                    onSelect(picked.id)
                }
            }
        }
        moveTo?.let { target ->
            MoveCopiesDialog("${target.setCode.uppercase()} #${target.collectorNumber}", normal, foils, onDismiss = { moveTo = null }) { n, f ->
                moveTo = null
                repo.changePrinting(card.id, target, n, f)
                if (n == normal && f == foils) onSelect(target.id)
            }
        }
        if (confirmRemove) {
            ConfirmDialog(
                title = "Remove card?",
                text = "Removes ${normal + foils} ${if (normal + foils == 1) "copy" else "copies"} of ${card.name} from your library.",
                confirm = "Remove",
                onDismiss = { confirmRemove = false },
            ) {
                repo.removeEntry(card.id)
                confirmRemove = false
            }
        }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = onMinus, enabled = value > 0) { Icon(Icons.Default.Remove, "Remove one") }
        Text("$value", style = MaterialTheme.typography.titleLarge, modifier = Modifier.widthIn(min = 32.dp), textAlign = TextAlign.Center)
        IconButton(onClick = onPlus) { Icon(Icons.Default.Add, "Add one") }
    }
}

@Composable
private fun PrintsDialog(repo: DesktopRepository, card: CardEntity, addMode: Boolean, onDismiss: () -> Unit, onPick: (CardEntity) -> Unit) {
    var prints by remember { mutableStateOf<List<CardEntity>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val owned by repo.owned.collectAsState()
    val counts = remember(owned) { owned.associate { it.card.id to it.quantity + it.foilQuantity } }
    LaunchedEffect(card.oracleId) {
        try {
            prints = repo.prints(card.oracleId)
        } catch (e: Exception) {
            failed = true
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp, modifier = Modifier.width(560.dp).height(640.dp)) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            addMode -> "Add a printing"
                            card.id in counts -> "Move to another printing"
                            else -> "Choose printing"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    message?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                }
                val list = prints
                when {
                    failed -> Text("Could not load printings. Check the internet connection.")
                    list == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    else -> PrintingList(
                        prints = list,
                        owned = counts,
                        currentId = card.id,
                        addMode = addMode,
                        onPick = onPick,
                        onAdd = { p, foil ->
                            repo.addPrinting(p, foil)
                            message = "Added ${if (foil) "✦ " else ""}${printingLabel(p)}"
                        },
                        hint = when {
                            addMode -> "click + to add a copy"
                            card.id in counts -> "click one to move copies there"
                            else -> "click one to see it"
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun AddByNameDialog(repo: DesktopRepository, onDismiss: () -> Unit, onPick: suspend (String) -> CardEntity?) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var status by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) {
        delay(300)
        suggestions = try {
            repo.autocomplete(query.trim())
        } catch (e: Exception) {
            emptyList()
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp, modifier = Modifier.width(460.dp).height(520.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Add by name", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Card name") },
                    modifier = Modifier.fillMaxWidth(),
                )
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                LazyColumn(Modifier.weight(1f)) {
                    items(suggestions) { name ->
                        Text(
                            name,
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        status = "Adding…"
                                        status = try {
                                            onPick(name)?.let { "Added ${it.name}" } ?: "Not found"
                                        } catch (e: Exception) {
                                            "Network error"
                                        }
                                    }
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Done") }
            }
        }
    }
}

@Composable
fun SmallLoading() {
    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
}
