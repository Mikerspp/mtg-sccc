@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.trade

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.tradeLink
import com.mikerspp.mtglibrary.tradeStore
import com.mikerspp.mtglibrary.ui.CardThumb
import com.mikerspp.mtglibrary.ui.FOIL_GOLD
import com.mikerspp.mtglibrary.data.format
import com.mikerspp.mtglibrary.data.price

private data class PickRow(val card: CardEntity, val foil: Boolean, val free: Int, val wanted: Boolean, val listed: Boolean) {
    val key: String get() = lineKey(card.id, foil)
}

private fun rows(cards: List<TradeCard>, wants: Set<String>, query: String): List<PickRow> {
    val q = query.trim()
    return cards
        .filter { q.isEmpty() || it.card.name.contains(q, ignoreCase = true) }
        .flatMap { c ->
            val wanted = c.card.oracleId in wants
            listOfNotNull(
                if (c.normal > 0) PickRow(c.card, false, c.normal, wanted, c.listed) else null,
                if (c.foil > 0) PickRow(c.card, true, c.foil, wanted, c.listed) else null,
            )
        }
        .sortedWith(compareBy({ !it.wanted }, { !it.listed }, { it.card.name.lowercase() }, { it.foil }))
}

@Composable
fun TradeSessionScreen(onBack: () -> Unit) {
    val link = LocalContext.current.tradeLink
    val snackbar = remember { SnackbarHostState() }
    DisposableEffect(Unit) {
        link.retain()
        onDispose { link.release() }
    }
    LaunchedEffect(Unit) { link.events.collect { snackbar.showSnackbar(it) } }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val store = LocalContext.current.tradeStore
    val shareAll by store.shareLibrary.collectAsStateWithLifecycle()
    val connected = link.state == LinkState.CONNECTED
    val name = link.peer?.name ?: "Friend"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (connected) "Trading with $name" else "Trade", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { if (connected) TextButton(onClick = { link.disconnect() }) { Text("Disconnect") } },
            )
        },
        bottomBar = { if (connected) OfferBar(name) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            if (!connected) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                ) {
                    Text("Not connected.", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = onBack) { Text("Back to Trade") }
                }
                return@Column
            }
            val giveCount = link.givePicks.values.sum()
            val getCount = link.getPicks.values.sum()
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Their cards") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("My cards") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Offer ($giveCount↔$getCount)") })
            }
            when (tab) {
                0 -> PickList(
                    cards = link.peerBinder,
                    wants = link.myWants,
                    wantLabel = "On your wishlist",
                    picks = link.getPicks,
                    empty = "$name has nothing for trade.",
                ) { card, foil, d -> link.pick(false, card, foil, d) }
                1 -> PickList(
                    cards = link.myCards,
                    wants = link.peerWants,
                    wantLabel = "On their wishlist",
                    picks = link.givePicks,
                    empty = if (shareAll) "Your library is empty." else "Your binder is empty. Mark cards For trade in Library.",
                    header = {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Show my whole library")
                                Text(
                                    if (shareAll) "$name sees all your cards" else "$name sees your binder only",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = shareAll, onCheckedChange = { store.setShareLibrary(it) })
                        }
                    },
                ) { card, foil, d -> link.pick(true, card, foil, d) }
                else -> OfferSummary(name)
            }
        }
    }
}

@Composable
private fun PickList(
    cards: List<TradeCard>,
    wants: Set<String>,
    wantLabel: String,
    picks: Map<String, Int>,
    empty: String,
    header: @Composable () -> Unit = {},
    onPick: (CardEntity, Boolean, Int) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val list = remember(cards, wants, query) { rows(cards, wants, query) }
    Column(Modifier.fillMaxSize()) {
        header()
        if (cards.isEmpty()) {
            Text(empty, Modifier.padding(24.dp))
            return@Column
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Search by name") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
        )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(list, key = { it.key }) { r ->
                PickItem(r, picks[r.key] ?: 0, wantLabel, onPick)
            }
        }
    }
}

@Composable
private fun PickItem(r: PickRow, picked: Int, wantLabel: String, onPick: (CardEntity, Boolean, Int) -> Unit) {
    val highlight = if (r.wanted) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f) else Color.Transparent
    ListItem(
        modifier = Modifier
            .background(highlight)
            .clickable(enabled = picked < r.free) { onPick(r.card, r.foil, 1) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { CardThumb(r.card.imageSmall) },
        overlineContent = if (r.wanted) {
            { Text(wantLabel, color = MaterialTheme.colorScheme.tertiary) }
        } else {
            null
        },
        headlineContent = { Text(r.card.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (r.foil) Text("✦ foil · ", color = FOIL_GOLD)
                if (!r.listed) Text("Library · ", color = MaterialTheme.colorScheme.secondary)
                Text(
                    "${r.card.setCode.uppercase()} · ${r.free} free · ${format(r.card.price(r.foil))}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (picked > 0) {
                    IconButton(onClick = { onPick(r.card, r.foil, -1) }) { Icon(Icons.Default.Remove, "Take one off") }
                    Text("$picked", style = MaterialTheme.typography.titleMedium, modifier = Modifier.widthIn(min = 20.dp), textAlign = TextAlign.Center)
                }
                IconButton(onClick = { onPick(r.card, r.foil, 1) }, enabled = picked < r.free) { Icon(Icons.Default.Add, "Add one") }
            }
        },
    )
}

@Composable
private fun OfferSummary(name: String) {
    val link = LocalContext.current.tradeLink
    val give = link.linesOf(true)
    val get = link.linesOf(false)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { Text("You give", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        if (give.isEmpty()) item { Text("Nothing. Pick from My cards.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(give, key = { "g" + lineKey(it.card.id, it.foil) }) { l -> SummaryLine(l) { d -> link.pick(true, l.card, l.foil, d) } }
        item {
            Text(
                "You get",
                Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (get.isEmpty()) item { Text("Nothing. Pick from Their cards.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(get, key = { "t" + lineKey(it.card.id, it.foil) }) { l -> SummaryLine(l) { d -> link.pick(false, l.card, l.foil, d) } }
        item {
            Text(
                if (give.isEmpty() || get.isEmpty()) "One side can be empty. That makes it a gift or a request to $name." else "",
                Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SummaryLine(l: TradeLine, onStep: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CardThumb(l.card.imageSmall, 32.dp)
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            Text(l.card.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (l.foil) Text("✦ foil", style = MaterialTheme.typography.labelMedium, color = FOIL_GOLD)
        }
        IconButton(onClick = { onStep(-1) }) { Icon(Icons.Default.Remove, "Take one off") }
        Text("${l.quantity}", style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { onStep(1) }) { Icon(Icons.Default.Add, "Add one") }
    }
}

@Composable
private fun OfferBar(name: String) {
    val link = LocalContext.current.tradeLink
    val o = link.offer
    val mine = o != null && o.from == link.myId
    val theirs = o != null && o.from != link.myId
    val match = link.picksMatchOffer
    val giveCount = link.givePicks.values.sum()
    val getCount = link.getPicks.values.sum()
    val any = giveCount + getCount > 0
    val status = when {
        theirs && match && link.accepting -> "Confirming with $name…"
        theirs && match -> "$name offers: you give $giveCount, you get $getCount."
        theirs -> "You changed $name's offer. Send it back as a counter."
        mine && match -> "Waiting for $name to answer…"
        mine -> "You changed your offer. Send the update."
        any -> "You give $giveCount, you get $getCount."
        else -> "Pick cards to give and get."
    }
    Surface(tonalElevation = 3.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(status, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                when {
                    theirs && match -> {
                        TextButton(
                            onClick = { link.decline() },
                            enabled = !link.accepting,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Text("Decline") }
                        Button(onClick = { link.accept() }, enabled = !link.accepting) { Text("Accept") }
                    }
                    theirs -> {
                        OutlinedButton(onClick = { link.clearPicks() }) { Text("Reset") }
                        Button(onClick = { link.propose() }, enabled = any) { Text("Send counter") }
                    }
                    mine && match -> {
                        OutlinedButton(onClick = { link.decline() }) { Text("Withdraw") }
                    }
                    else -> {
                        if (any) OutlinedButton(onClick = { link.clearPicks() }) { Text("Clear") }
                        Button(onClick = { link.propose() }, enabled = any) { Text(if (mine) "Send update" else "Send offer") }
                    }
                }
            }
        }
    }
}
