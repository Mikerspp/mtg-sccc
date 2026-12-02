package com.mikerspp.mtglibrary.desktop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.STATUS_CANCELLED
import com.mikerspp.mtglibrary.data.STATUS_DONE
import com.mikerspp.mtglibrary.data.STATUS_PENDING
import com.mikerspp.mtglibrary.data.SyncTrade
import com.mikerspp.mtglibrary.data.SyncTradeLine
import com.mikerspp.mtglibrary.desktop.DesktopRepository
import com.mikerspp.mtglibrary.desktop.Lib
import com.mikerspp.mtglibrary.ui.CardRow
import com.mikerspp.mtglibrary.ui.CardThumb
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.ui.FOIL_GOLD
import com.mikerspp.mtglibrary.data.format
import com.mikerspp.mtglibrary.data.price
import java.text.DateFormat
import java.util.Date

private data class BinderRow(val card: CardEntity, val normal: Int, val foil: Int)

private fun binderRows(l: Lib): List<BinderRow> = l.binder.values.mapNotNull { b ->
    val card = l.cards[b.cardId] ?: return@mapNotNull null
    val e = l.entries[b.cardId]
    val normal = minOf(b.quantity, e?.quantity ?: 0)
    val foil = minOf(b.foilQuantity, e?.foilQuantity ?: 0)
    if (normal + foil > 0) BinderRow(card, normal, foil) else null
}.sortedBy { it.card.name.lowercase() }

private fun date(ms: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

@Composable
fun TradePage(repo: DesktopRepository) {
    val lib by repo.lib.collectAsState()
    val locked by repo.locked.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<String?>(null) }
    var addWant by remember { mutableStateOf(false) }
    var finish by remember { mutableStateOf<SyncTrade?>(null) }
    var cancel by remember { mutableStateOf<SyncTrade?>(null) }

    val binder = remember(lib) { binderRows(lib) }
    val wants = remember(lib) { lib.wants.values.mapNotNull { lib.cards[it.cardId] }.sortedBy { it.name.lowercase() } }
    val trades = remember(lib) { lib.trades.values.sortedByDescending { it.createdAt } }
    val pending = trades.count { it.status == STATUS_PENDING }

    Row(Modifier.fillMaxHeight()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Trade", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                Text(
                    "Trading happens phone to phone. Binder, wishlist and trades sync here.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Binder (${binder.size})") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Wishlist (${wants.size})") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = {
                    BadgedBox(badge = { if (pending > 0) Badge { Text("$pending") } }) { Text("Trades") }
                })
            }
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> if (binder.isEmpty()) {
                        Text("Nothing for trade yet. In Library, select cards and click For trade.", Modifier.padding(24.dp))
                    } else {
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                            items(binder, key = { it.card.id }) { r ->
                                CardRow(
                                    r.card,
                                    r.normal + r.foil,
                                    r.foil,
                                    selected = r.card.id == selected,
                                    pending = locked[r.card.id] ?: 0,
                                    onClick = { selected = r.card.id },
                                )
                            }
                        }
                    }
                    1 -> Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            FilledTonalButton(onClick = { addWant = true }) {
                                Icon(Icons.Default.Add, null)
                                Text("Add to wishlist", Modifier.padding(start = 6.dp))
                            }
                        }
                        if (wants.isEmpty()) {
                            Text("Wishlist is empty. Cards leave it when you add a copy to your library.", Modifier.padding(24.dp))
                        } else {
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                                items(wants, key = { it.oracleId }) { c ->
                                    ListItem(
                                        modifier = Modifier.clickable { selected = c.id },
                                        leadingContent = { CardThumb(c.imageSmall) },
                                        headlineContent = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        supportingContent = { Text(c.typeLine, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        trailingContent = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(format(c.price()))
                                                IconButton(onClick = { repo.removeWant(c.oracleId) }) { Icon(Icons.Default.Close, "Remove from wishlist") }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    else -> if (trades.isEmpty()) {
                        Text("No trades yet.", Modifier.padding(24.dp))
                    } else {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(trades, key = { it.id }) { t ->
                                TradeItem(
                                    t,
                                    lib,
                                    onDone = if (t.status == STATUS_PENDING) ({ finish = t }) else null,
                                    onCancel = if (t.status == STATUS_PENDING) ({ cancel = t }) else null,
                                )
                            }
                        }
                    }
                }
            }
        }
        selected?.let { id ->
            val ids = if (tab == 1) wants.map { it.id } else binder.map { it.card.id }
            VerticalDivider()
            CardDetail(
                repo = repo,
                cardId = id,
                ids = ids,
                deckUid = null,
                onSelect = { selected = it },
                onClose = { selected = null },
            )
        }
    }

    if (addWant) {
        AddByNameDialog(repo, onDismiss = { addWant = false }) { name ->
            repo.lookupByName(name)?.also { repo.addWant(it) }
        }
    }
    finish?.let { t ->
        val out = t.lines.filter { it.outgoing }.sumOf { it.quantity }
        val inn = t.lines.filter { !it.outgoing }.sumOf { it.quantity }
        ConfirmDialog(
            title = "Mark as traded?",
            text = "Do this once the cards changed hands. Your library loses $out and gains $inn ${if (inn == 1) "card" else "cards"}.",
            confirm = "Mark traded",
            onDismiss = { finish = null },
        ) {
            repo.completeTrade(t.id)
            finish = null
        }
    }
    cancel?.let { t ->
        ConfirmDialog(
            title = "Cancel this trade?",
            text = "Your cards unlock. ${t.friendName} must cancel on their phone too.",
            confirm = "Cancel trade",
            onDismiss = { cancel = null },
        ) {
            repo.cancelTrade(t.id)
            cancel = null
        }
    }
}

@Composable
private fun TradeItem(t: SyncTrade, lib: Lib, onDone: (() -> Unit)?, onCancel: (() -> Unit)?) {
    OutlinedCard(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.friendName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                val status = when (t.status) {
                    STATUS_DONE -> "Traded ${date(t.closedAt ?: t.createdAt)}"
                    STATUS_CANCELLED -> "Cancelled"
                    else -> "Pending · agreed ${date(t.createdAt)}"
                }
                Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Lines("You give", t.lines.filter { it.outgoing }, lib)
            Lines("You get", t.lines.filter { !it.outgoing }, lib)
            if (onDone != null && onCancel != null) {
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onDone) { Text("Mark as traded") }
                    TextButton(
                        onClick = onCancel,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Cancel") }
                }
            }
        }
    }
}

@Composable
private fun Lines(title: String, lines: List<SyncTradeLine>, lib: Lib) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    if (lines.isEmpty()) {
        Text("Nothing", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    lines.sortedBy { lib.cards[it.cardId]?.name?.lowercase() ?: "" }.forEach { l ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${l.quantity}× ${lib.cards[l.cardId]?.name ?: "Unknown card"}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (l.foil) Text("✦ foil", style = MaterialTheme.typography.labelMedium, color = FOIL_GOLD)
        }
    }
}
