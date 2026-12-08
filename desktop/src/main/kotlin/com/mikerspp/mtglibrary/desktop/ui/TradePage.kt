package com.mikerspp.mtglibrary.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.Prices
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
import com.mikerspp.mtglibrary.ui.NameDialog
import com.mikerspp.mtglibrary.ui.euro
import kotlinx.coroutines.launch
import java.io.File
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
    var stagedId by remember { mutableStateOf<String?>(null) }
    var stagedQuery by remember { mutableStateOf("") }
    var wantsOnly by remember { mutableStateOf(false) }
    var importFile by remember { mutableStateOf<File?>(null) }
    var renameStaged by remember { mutableStateOf(false) }
    var clearStaged by remember { mutableStateOf(false) }
    var stagedStatus by remember { mutableStateOf<String?>(null) }
    var stagedBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val friendLibs by repo.friends.libs.collectAsState()
    val friendView = remember { FriendView() }
    val friendList = remember(friendLibs) { friendLibs.values.sortedBy { it.name.lowercase() } }
    val friend = friendLibs[friendView.friendId] ?: friendList.firstOrNull()
    val friendShown = remember(friendView.cards, friendView.filters, friendView.wantedOnly, lib.wants, Prices.main) {
        friendRows(friendView, lib)
    }

    val binder = remember(lib) { binderRows(lib) }
    val wants = remember(lib) { lib.wants.values.mapNotNull { lib.cards[it.cardId] }.sortedBy { it.name.lowercase() } }
    val trades = remember(lib) { lib.trades.values.sortedByDescending { it.createdAt } }
    val pending = trades.count { it.status == STATUS_PENDING }
    val stagedList = remember(lib) { lib.staged.values.sortedBy { it.name.lowercase() } }
    val staged = lib.staged[stagedId] ?: stagedList.firstOrNull()
    val stagedRows = remember(lib, staged, stagedQuery, wantsOnly) {
        val q = stagedQuery.trim()
        staged?.cards.orEmpty().mapNotNull { c -> lib.cards[c.cardId]?.let { it to c } }
            .filter { (card, _) ->
                (q.isEmpty() || card.name.contains(q, ignoreCase = true)) && (!wantsOnly || card.oracleId in lib.wants)
            }
            .sortedWith(compareBy({ it.first.oracleId !in lib.wants }, { it.first.name.lowercase() }))
    }
    val ownedBy = remember(lib) {
        lib.entries.values.groupBy { lib.cards[it.cardId]?.oracleId }.mapValues { (_, l) -> l.sumOf { it.quantity + it.foilQuantity } }
    }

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
                Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Staged (${stagedList.size})") })
                Tab(selected = tab == 4, onClick = { tab = 4 }, text = { Text("Friends (${friendList.size})") })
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
                    3 -> Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            FilledTonalButton(onClick = { chooseFile("Import a friend's CSV", save = false)?.let { importFile = it } }, enabled = !stagedBusy) {
                                Icon(Icons.Default.Add, null)
                                Text("Import CSV", Modifier.padding(start = 6.dp))
                            }
                            if (stagedBusy) SmallLoading()
                            Text(
                                stagedStatus ?: "See a friend's cards. Your library and binder stay as they are.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (staged == null) {
                            Text("No staged binders yet.", Modifier.padding(24.dp))
                        } else {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                stagedList.forEach { b ->
                                    FilterChip(selected = b.id == staged.id, onClick = { stagedId = b.id }, label = { Text(b.name) })
                                }
                            }
                            val copies = staged.cards.sumOf { it.quantity + it.foilQuantity }
                            val worth = staged.cards.sumOf { c ->
                                val card = lib.cards[c.cardId]
                                c.quantity * (card?.price() ?: 0.0) + c.foilQuantity * (card?.price(foil = true) ?: 0.0)
                            }
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(staged.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "$copies cards · ${format(worth)} · imported ${date(staged.createdAt)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { renameStaged = true }) { Text("Rename") }
                                TextButton(
                                    onClick = { clearStaged = true },
                                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                ) { Text("Clear") }
                            }
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = stagedQuery,
                                    onValueChange = { stagedQuery = it },
                                    singleLine = true,
                                    placeholder = { Text("Search by name") },
                                    leadingIcon = { Icon(Icons.Default.Search, null) },
                                    modifier = Modifier.weight(1f),
                                )
                                val wanted = staged.cards.count { c -> lib.cards[c.cardId]?.oracleId in lib.wants }
                                FilterChip(
                                    selected = wantsOnly,
                                    onClick = { wantsOnly = !wantsOnly },
                                    label = { Text("On my wishlist ($wanted)") },
                                    modifier = Modifier.padding(start = 12.dp),
                                )
                            }
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                                items(stagedRows, key = { it.first.id }) { (card, c) ->
                                    StagedItem(
                                        card,
                                        c.quantity,
                                        c.foilQuantity,
                                        wanted = card.oracleId in lib.wants,
                                        owned = ownedBy[card.oracleId] ?: 0,
                                        selected = card.id == selected,
                                    ) { selected = card.id }
                                }
                            }
                        }
                    }
                    4 -> FriendsTab(friendList, friend, lib, friendView, friendShown, ownedBy, selected) { o ->
                        if (o.card.id !in lib.cards) repo.cacheCard(o.card)
                        selected = o.card.id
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
            val ids = when (tab) {
                1 -> wants.map { it.id }
                3 -> stagedRows.map { it.first.id }
                4 -> friendShown.map { it.card.id }
                else -> binder.map { it.card.id }
            }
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
    importFile?.let { file ->
        NameDialog(title = "Name this binder", initial = file.nameWithoutExtension, onDismiss = { importFile = null }) { name ->
            importFile = null
            stagedBusy = true
            stagedStatus = "Importing $name…"
            scope.launch {
                stagedStatus = try {
                    val (id, rows, failed) = repo.importStaged(name, file)
                    stagedId = id
                    if (failed == 0) "Imported $rows rows into $name" else "Imported $rows rows into $name. $failed not found."
                } catch (e: Exception) {
                    "Import failed: ${e.message ?: "network error"}"
                }
                stagedBusy = false
            }
        }
    }
    if (renameStaged && staged != null) {
        NameDialog(title = "Rename", initial = staged.name, onDismiss = { renameStaged = false }) { name ->
            repo.renameStaged(staged.id, name)
            renameStaged = false
        }
    }
    if (clearStaged && staged != null) {
        ConfirmDialog(
            title = "Clear this staged binder?",
            text = "Removes ${staged.name} from Staged. Your library and binder are not touched.",
            confirm = "Clear",
            onDismiss = { clearStaged = false },
        ) {
            repo.deleteStaged(staged.id)
            stagedId = null
            clearStaged = false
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
internal fun StagedItem(card: CardEntity, normal: Int, foil: Int, wanted: Boolean, owned: Int, selected: Boolean, onClick: () -> Unit) {
    val highlight = when {
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        wanted -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
        else -> Color.Transparent
    }
    ListItem(
        modifier = Modifier.background(highlight).clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { CardThumb(card.imageSmall) },
        overlineContent = if (wanted) {
            { Text("On your wishlist", color = MaterialTheme.colorScheme.tertiary) }
        } else {
            null
        },
        headlineContent = { Text(card.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                "${card.setCode.uppercase()} #${card.collectorNumber}" + if (owned > 0) " · You own $owned" else "",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (foil > 0) Text("✦$foil ", style = MaterialTheme.typography.labelLarge, color = FOIL_GOLD)
                    Text("×${normal + foil}", style = MaterialTheme.typography.titleMedium)
                }
                Text(format(card.price()), style = MaterialTheme.typography.bodySmall)
            }
        },
    )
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
