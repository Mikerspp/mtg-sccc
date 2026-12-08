@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.ui.card

import com.mikerspp.mtglibrary.ui.TrendSince
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.mikerspp.mtglibrary.data.BOARD_MAIN
import com.mikerspp.mtglibrary.data.BOARD_MAYBE
import com.mikerspp.mtglibrary.data.BOARD_SIDE
import com.mikerspp.mtglibrary.data.DeckCardEntity
import com.mikerspp.mtglibrary.data.FORMAT_NORMAL
import com.mikerspp.mtglibrary.data.boardLabel
import com.mikerspp.mtglibrary.ui.FlipCardImage
import com.mikerspp.mtglibrary.data.DeckUse
import com.mikerspp.mtglibrary.data.isCommander
import com.mikerspp.mtglibrary.repo
import com.mikerspp.mtglibrary.tradeStore
import com.mikerspp.mtglibrary.ui.Browse
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.data.format
import com.mikerspp.mtglibrary.data.price
import com.mikerspp.mtglibrary.data.pt
import com.mikerspp.mtglibrary.ui.PriceLines
import com.mikerspp.mtglibrary.ui.PriceHistory
import com.mikerspp.mtglibrary.ui.cardChartSeries
import com.mikerspp.mtglibrary.data.Prices
import com.mikerspp.mtglibrary.ui.MoveCopiesDialog
import com.mikerspp.mtglibrary.ui.OwnedPrintings
import com.mikerspp.mtglibrary.ui.euro
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun CardScreen(initialId: String, deckId: Long?, onBack: () -> Unit, onDeck: (Long) -> Unit) {
    val repo = LocalContext.current.repo
    val pageIds = remember {
        mutableStateListOf<String>().apply { addAll(Browse.ids.takeIf { initialId in it } ?: listOf(initialId)) }
    }
    val pager = rememberPagerState(initialPage = pageIds.indexOf(initialId).coerceAtLeast(0)) { pageIds.size }
    val currentId = pageIds.getOrNull(pager.currentPage) ?: initialId
    val current by remember(currentId) { repo.cardFlow(currentId) }.collectAsStateWithLifecycle(null)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(current?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (pageIds.size > 1) {
                            Text("${pager.currentPage + 1} of ${pageIds.size}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { padding ->
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) { page ->
            CardPage(
                id = pageIds[page],
                deckId = deckId,
                onIdChange = { pageIds[page] = it },
                onDeck = onDeck,
            )
        }
    }
}

@Composable
private fun CardPage(id: String, deckId: Long?, onIdChange: (String) -> Unit, onDeck: (Long) -> Unit) {
    val context = LocalContext.current
    val repo = context.repo
    val scope = rememberCoroutineScope()
    val card by remember(id) { repo.cardFlow(id) }.collectAsStateWithLifecycle(null)
    val entry by remember(id) { repo.entryFlow(id) }.collectAsStateWithLifecycle(null)
    val oracle = card?.oracleId
    val uses by remember(oracle) {
        if (oracle == null) flowOf(emptyList<DeckUse>()) else repo.decksWithCard(oracle)
    }.collectAsStateWithLifecycle(emptyList())
    val ownedAll by remember(oracle) {
        if (oracle == null) flowOf(0) else repo.ownedCount(oracle)
    }.collectAsStateWithLifecycle(0)
    val deck by remember(deckId) {
        if (deckId == null) flowOf(null) else repo.deckFlow(deckId)
    }.collectAsStateWithLifecycle(null)
    val deckCards by remember(deckId, oracle) {
        if (deckId == null || oracle == null) flowOf(emptyList<DeckCardEntity>()) else repo.deckCardsFlow(deckId, oracle)
    }.collectAsStateWithLifecycle(emptyList())
    val tradeStore = LocalContext.current.tradeStore
    val binder by remember(id) { tradeStore.binderFlow(id) }.collectAsStateWithLifecycle(null)
    val wanted by remember(oracle) {
        if (oracle == null) flowOf(false) else tradeStore.wanted(oracle)
    }.collectAsStateWithLifecycle(false)
    val lockedMap by remember { tradeStore.locked }.collectAsStateWithLifecycle(emptyMap())
    val history by remember(id) { repo.cardPrices(id) }.collectAsStateWithLifecycle(emptyList())
    var showPrints by remember { mutableStateOf(false) }
    var addPrints by remember { mutableStateOf(false) }
    val printings by remember(oracle) {
        if (oracle == null) flowOf(emptyList()) else repo.ownedPrintings(oracle)
    }.collectAsStateWithLifecycle(emptyList())
    var moveTo by remember { mutableStateOf<CardEntity?>(null) }
    var showAddDeck by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    val c = card
    if (c == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val normal = entry?.quantity ?: 0
    val foils = entry?.foilQuantity ?: 0
    val qty = normal + foils

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LaunchedEffect(c.id) {
            if (c.backImage == null && c.name.contains(" // ")) {
                try {
                    repo.refreshCards(listOf(c.id))
                } catch (e: Exception) {
                    Unit
                }
            }
        }
        FlipCardImage(
            card = c,
            hiRes = false,
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .align(Alignment.CenterHorizontally),
        )
        Text(c.typeLine + (c.pt?.let { "  ·  $it" } ?: ""), style = MaterialTheme.typography.bodyLarge)
        if (c.manaCost.isNotEmpty()) Text(c.manaCost, style = MaterialTheme.typography.bodyMedium)
        Text(
            "${c.setName} · ${c.setCode.uppercase()} #${c.collectorNumber} · ${c.rarity.replaceFirstChar { it.uppercase() }}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PriceLines(c)

        val d = deck
        if (d != null) {
            fun inBoard(board: String) = deckCards.firstOrNull { it.board == board }
            val inDeck = inBoard(BOARD_MAIN)?.quantity ?: 0
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text(d.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            listOf(BOARD_MAIN, BOARD_SIDE, BOARD_MAYBE).forEach { board ->
                val dc = inBoard(board)
                val n = dc?.quantity ?: 0
                if (board != BOARD_SIDE || !d.isCommander || n > 0) {
                    Stepper(
                        label = if (board == BOARD_MAIN) "In deck" else boardLabel(board),
                        value = n,
                        onMinus = { scope.launch { repo.setDeckQuantity(d.id, c.oracleId, dc?.cardId ?: c.id, n - 1, board) } },
                        onPlus = { scope.launch { repo.addToDeck(d.id, c, 1, board) } },
                    )
                }
            }
            if (d.isCommander) {
                val isCommander = c.oracleId == d.commander1 || c.oracleId == d.commander2
                OutlinedButton(
                    onClick = { scope.launch { repo.setCommander(d.id, c.oracleId, !isCommander) } },
                    enabled = isCommander || inDeck > 0,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (isCommander) "Remove as commander" else "Set as commander") }
                if (!isCommander && d.commander1 != null && d.commander2 != null) {
                    Text("Deck has 2 commanders. This replaces the second.", style = MaterialTheme.typography.bodySmall)
                } else if (!isCommander && d.commander1 != null) {
                    Text("Adds a second commander (partner).", style = MaterialTheme.typography.bodySmall)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
        }

        Text("In library", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Stepper(
            label = "Normal",
            value = normal,
            onMinus = { scope.launch { repo.setQuantity(c.id, normal - 1) } },
            onPlus = { scope.launch { repo.add(c.id) } },
        )
        Stepper(
            label = "✦ Foil",
            value = foils,
            onMinus = { scope.launch { repo.setQuantity(c.id, foils - 1, foil = true) } },
            onPlus = { scope.launch { repo.add(c.id, foil = true) } },
        )
        if (ownedAll > qty) {
            Text("$ownedAll copies across all printings", style = MaterialTheme.typography.bodySmall)
        }
        if (entry?.printingChosen == false) {
            Text("Printing not confirmed", color = MaterialTheme.colorScheme.tertiary)
        }
        OwnedPrintings(printings, c.id) { onIdChange(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { addPrints = true }, modifier = Modifier.weight(1f)) { Text("Add printing") }
            OutlinedButton(onClick = { showPrints = true }, modifier = Modifier.weight(1f)) {
                Text(if (qty > 0) "Move copies" else "Other printing")
            }
        }
        if (d == null) {
            OutlinedButton(onClick = { showAddDeck = true }, modifier = Modifier.fillMaxWidth()) { Text("Add to deck") }
        }
        OutlinedButton(
            onClick = { scope.launch { if (wanted) tradeStore.removeWant(c.oracleId) else tradeStore.addWant(c) } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (wanted) "Remove from wishlist" else "Add to wishlist") }
        if (qty > 0) {
            val forTrade = minOf(binder?.quantity ?: 0, normal)
            val forTradeFoil = minOf(binder?.foilQuantity ?: 0, foils)
            val lockedHere = lockedMap[c.id] ?: 0
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text("Trade binder", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            if (normal > 0) {
                Stepper(
                    label = "For trade",
                    value = forTrade,
                    onMinus = { scope.launch { tradeStore.setForTrade(c.id, forTrade - 1, forTradeFoil) } },
                    onPlus = { if (forTrade < normal) scope.launch { tradeStore.setForTrade(c.id, forTrade + 1, forTradeFoil) } },
                )
            }
            if (foils > 0) {
                Stepper(
                    label = "✦ For trade",
                    value = forTradeFoil,
                    onMinus = { scope.launch { tradeStore.setForTrade(c.id, forTrade, forTradeFoil - 1) } },
                    onPlus = { if (forTradeFoil < foils) scope.launch { tradeStore.setForTrade(c.id, forTrade, forTradeFoil + 1) } },
                )
            }
            if (lockedHere > 0) {
                Text(
                    "$lockedHere locked in a pending trade",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
        if (qty > 0) {
            TextButton(
                onClick = { confirmRemove = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Remove from library") }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        if (qty > 0) TrendSince(c, foils > 0 && normal == 0)
        PriceHistory("Price history", cardChartSeries(history, Prices.main), Prices.main)
        if (uses.isNotEmpty()) {
            Text("In decks", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            uses.forEach { u ->
                Text(
                    "${u.quantity}× ${u.name}" + if (u.board != BOARD_MAIN) " (${boardLabel(u.board).lowercase()})" else "",
                    Modifier
                        .fillMaxWidth()
                        .clickable { onDeck(u.id) }
                        .padding(vertical = 8.dp),
                )
            }
        }
    }

    if (addPrints) {
        PrintsSheet(c, onDismiss = { addPrints = false }, addMode = true) {}
    }
    if (showPrints) {
        PrintsSheet(
            c,
            onDismiss = { showPrints = false },
            title = if (qty > 0) "Move to another printing" else "Choose printing",
            hint = if (qty > 0) "tap one to move copies there" else "tap one to see it",
        ) { picked ->
            showPrints = false
            if (entry != null && picked.id != c.id && qty > 1) {
                moveTo = picked
            } else {
                scope.launch {
                    if (entry != null) repo.changePrinting(c.id, picked) else repo.cacheCard(picked)
                    onIdChange(picked.id)
                }
            }
        }
    }
    moveTo?.let { target ->
        val label = "${target.setCode.uppercase()} #${target.collectorNumber}"
        MoveCopiesDialog(label, normal, foils, onDismiss = { moveTo = null }) { n, f ->
            moveTo = null
            scope.launch {
                repo.changePrinting(c.id, target, n, f)
                if (n == normal && f == foils) {
                    onIdChange(target.id)
                } else {
                    Toast.makeText(context, "Moved ${n + f} to $label", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    if (showAddDeck) {
        AddToDeckDialog(c, onDismiss = { showAddDeck = false })
    }
    if (confirmRemove) {
        ConfirmDialog(
            title = "Remove card?",
            text = "Removes $qty ${if (qty == 1) "copy" else "copies"} of ${c.name} from your library.",
            confirm = "Remove",
            onDismiss = { confirmRemove = false },
        ) {
            scope.launch {
                repo.removeEntry(c.id)
                confirmRemove = false
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = onMinus, enabled = value > 0) { Icon(Icons.Default.Remove, "Remove one") }
        Text(
            "$value",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.widthIn(min = 32.dp),
            textAlign = TextAlign.Center,
        )
        IconButton(onClick = onPlus) { Icon(Icons.Default.Add, "Add one") }
    }
}

@Composable
private fun AddToDeckDialog(card: CardEntity, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val repo = context.repo
    val scope = rememberCoroutineScope()
    val decks by remember { repo.deckSummaries() }.collectAsStateWithLifecycle(emptyList())
    var newName by remember { mutableStateOf("") }

    fun done(name: String) {
        Toast.makeText(context, "Added to $name", Toast.LENGTH_SHORT).show()
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to deck") },
        text = {
            Column {
                Column(
                    Modifier
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    decks.forEach { d ->
                        Text(
                            d.name,
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        repo.addToDeck(d.id, card)
                                        done(d.name)
                                    }
                                }
                                .padding(vertical = 12.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    placeholder = { Text("New deck name") },
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = newName.isNotBlank(),
                onClick = {
                    scope.launch {
                        val name = newName.trim()
                        val deckId = repo.createDeck(name, FORMAT_NORMAL)
                        repo.addToDeck(deckId, card)
                        done(name)
                    }
                },
            ) { Text("Create and add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
