@file:OptIn(ExperimentalMaterial3Api::class)

package com.mikerspp.mtglibrary.trade

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.STATUS_CANCELLED
import com.mikerspp.mtglibrary.data.STATUS_DONE
import com.mikerspp.mtglibrary.data.STATUS_PENDING
import com.mikerspp.mtglibrary.appScope
import com.mikerspp.mtglibrary.tradeLink
import com.mikerspp.mtglibrary.tradeStore
import com.mikerspp.mtglibrary.ui.AddByNameDialog
import com.mikerspp.mtglibrary.ui.Browse
import com.mikerspp.mtglibrary.ui.CardRow
import com.mikerspp.mtglibrary.ui.CardThumb
import com.mikerspp.mtglibrary.ui.ConfirmDialog
import com.mikerspp.mtglibrary.ui.FOIL_GOLD
import com.mikerspp.mtglibrary.ui.NameDialog
import com.mikerspp.mtglibrary.ui.SwipeToDelete
import com.mikerspp.mtglibrary.data.format
import com.mikerspp.mtglibrary.ui.euro
import com.mikerspp.mtglibrary.data.price
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

fun hasNearbyPermissions(context: Context): Boolean =
    nearbyPermissions().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

fun shortDate(ms: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

@Composable
fun TradeScreen(onSession: () -> Unit, onScan: () -> Unit, onCard: (String) -> Unit, onStaged: (String) -> Unit, onFriend: (String) -> Unit) {
    val context = LocalContext.current
    val link = context.tradeLink
    val store = context.tradeStore
    val snackbar = remember { SnackbarHostState() }
    var granted by remember { mutableStateOf(hasNearbyPermissions(context)) }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasNearbyPermissions(context)
        asked = true
    }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(nearbyPermissions()) }
    if (granted) {
        DisposableEffect(Unit) {
            link.retain()
            onDispose { link.release() }
        }
    }
    var lastState by remember { mutableStateOf(link.state) }
    LaunchedEffect(link.state) {
        if (link.state == LinkState.CONNECTED && lastState != LinkState.CONNECTED) onSession()
        lastState = link.state
    }
    LaunchedEffect(Unit) { link.events.collect { snackbar.showSnackbar(it) } }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showCode by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    val trades by store.trades.collectAsStateWithLifecycle(emptyList())
    val pendingCount = trades.count { it.trade.status == STATUS_PENDING }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Trade")
                        Text(store.myName, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = { IconButton(onClick = { rename = true }) { Icon(Icons.Default.Edit, "Change trade name") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            StatusPanel(
                granted = granted,
                asked = asked,
                onAllow = { launcher.launch(nearbyPermissions()) },
                onSettings = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                },
                onShowCode = { showCode = true },
                onScan = onScan,
                onSession = onSession,
            )
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Binder") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Wishlist") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Friends") })
                Tab(selected = tab == 3, onClick = { tab = 3 }, text = {
                    BadgedBox(badge = { if (pendingCount > 0) Badge { Text("$pendingCount") } }) { Text("Trades") }
                })
                Tab(selected = tab == 4, onClick = { tab = 4 }, text = { Text("Staged") })
            }
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> BinderTab(onCard)
                    1 -> WantsTab(onCard)
                    2 -> FriendsTab(enabled = granted && link.state == LinkState.READY, onLibrary = onFriend)
                    3 -> TradesTab(trades)
                    else -> StagedTab(onStaged)
                }
            }
        }
    }

    if (showCode) MyCodeDialog(store.myName, link.inviteText, onDismiss = { showCode = false })
    if (rename) {
        NameDialog(title = "Your trade name", initial = store.myName, onDismiss = { rename = false }) {
            store.rename(it)
            rename = false
        }
    }
}

@Composable
private fun StatusPanel(
    granted: Boolean,
    asked: Boolean,
    onAllow: () -> Unit,
    onSettings: () -> Unit,
    onShowCode: () -> Unit,
    onScan: () -> Unit,
    onSession: () -> Unit,
) {
    val link = LocalContext.current.tradeLink
    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                !granted -> {
                    Text("Trading uses Bluetooth and Wi-Fi to find phones nearby. Allow access to start.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onAllow) { Text("Allow") }
                        if (asked) OutlinedButton(onClick = onSettings) { Text("App settings") }
                    }
                }
                link.state == LinkState.CONNECTED -> {
                    Text("Connected to ${link.peer?.name ?: ""}", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onSession) { Text("Open trade") }
                        OutlinedButton(onClick = { link.disconnect() }) { Text("Disconnect") }
                    }
                }
                link.state == LinkState.CONNECTING -> {
                    Text("Connecting to ${link.target?.name ?: ""}…", style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = { link.cancelConnect() }) { Text("Cancel") }
                }
                else -> {
                    Text("Friends can reach you while this tab is open.", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onShowCode, enabled = link.state == LinkState.READY) { Text("Show my code") }
                        OutlinedButton(onClick = onScan, enabled = link.state == LinkState.READY) { Text("Scan code") }
                    }
                }
            }
            link.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun BinderTab(onCard: (String) -> Unit) {
    val store = LocalContext.current.tradeStore
    val scope = rememberCoroutineScope()
    val binder by store.binderCards.collectAsStateWithLifecycle(emptyList())
    val locked by store.locked.collectAsStateWithLifecycle(emptyMap())
    val list = remember(binder) { binder.filter { it.owned + it.ownedFoil > 0 } }
    if (list.isEmpty()) {
        Text("Nothing for trade yet. In Library, long-press cards and tap For trade.", Modifier.padding(24.dp))
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(list, key = { it.card.id }) { b ->
            val normal = minOf(b.forTrade, b.owned)
            val foil = minOf(b.forTradeFoil, b.ownedFoil)
            SwipeToDelete(onDelete = { scope.launch { store.setForTrade(b.card.id, 0, 0) } }) {
                CardRow(b.card, normal + foil, foil, pending = locked[b.card.id] ?: 0, onClick = {
                    Browse.ids = list.map { it.card.id }
                    onCard(b.card.id)
                })
            }
        }
    }
}

@Composable
private fun WantsTab(onCard: (String) -> Unit) {
    val store = LocalContext.current.tradeStore
    val scope = rememberCoroutineScope()
    val wants by store.wantCards.collectAsStateWithLifecycle(emptyList())
    var add by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        if (wants.isEmpty()) {
            Text("Wishlist is empty. Tap + to add cards you're looking for. They leave the list when you add a copy to your library.", Modifier.padding(24.dp))
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(wants, key = { it.card.oracleId }) { w ->
                    SwipeToDelete(onDelete = { scope.launch { store.removeWant(w.card.oracleId) } }) {
                        SimpleCardRow(w.card, format(w.card.price()), onClick = {
                            Browse.ids = wants.map { it.card.id }
                            onCard(w.card.id)
                        })
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { add = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        ) { Icon(Icons.Default.Add, "Add to wishlist") }
    }
    if (add) {
        AddByNameDialog(onDismiss = { add = false }, addToLibrary = false) { card -> scope.launch { store.addWant(card) } }
    }
}

@Composable
private fun StagedTab(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val store = context.tradeStore
    val list by store.stagedSummaries.collectAsStateWithLifecycle(emptyList())
    var picked by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) picked = uri to fileName(context, uri)
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
            item {
                Text(
                    "Import a friend's CSV export to see their cards. Your library and binder stay as they are.",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (store.stagedBusy) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) }
            store.stagedStatus?.let { item { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium) } }
            if (list.isEmpty()) item { Text("No staged binders yet. Tap Import CSV.", Modifier.padding(24.dp)) }
            items(list, key = { it.id }) { st ->
                ListItem(
                    modifier = Modifier.clickable { onOpen(st.id) },
                    headlineContent = { Text(st.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("${st.copies} cards · ${euro(st.price)} · ${shortDate(st.updatedAt)}") },
                )
            }
        }
        ExtendedFloatingActionButton(
            onClick = { importer.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) },
            icon = { Icon(Icons.Default.Add, null) },
            text = { Text("Import CSV") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        )
    }
    picked?.let { (uri, name) ->
        NameDialog(title = "Name this binder", initial = name, onDismiss = { picked = null }) { chosen ->
            picked = null
            store.importStaged(context.appScope, chosen) {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readLines() } ?: error("Cannot read file")
                }
            }
        }
    }
}

private fun fileName(context: Context, uri: Uri): String {
    val raw = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
    return raw?.substringBeforeLast(".")?.takeIf { it.isNotBlank() } ?: "Friend's binder"
}

@Composable
fun SimpleCardRow(card: CardEntity, trailing: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { CardThumb(card.imageSmall) },
        headlineContent = { Text(card.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(card.typeLine, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = { Text(trailing) },
    )
}

@Composable
private fun FriendsTab(enabled: Boolean, onLibrary: (String) -> Unit) {
    val context = LocalContext.current
    val store = context.tradeStore
    val link = context.tradeLink
    val scope = rememberCoroutineScope()
    val friends by store.friends.collectAsStateWithLifecycle(emptyList())
    val libraries by store.friendLibraries.collectAsStateWithLifecycle(emptyMap())
    if (friends.isEmpty()) {
        Text("No friends yet. Scan a friend's code once. After that, tap them here to reconnect.", Modifier.padding(24.dp))
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Text(
                "Your friend needs the Trade tab open too. Shared libraries update each time you connect and stay here offline.",
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(friends, key = { it.id }) { f ->
            SwipeToDelete(onDelete = { scope.launch { store.removeFriend(f.id) } }) {
                ListItem(
                    headlineContent = { Text(f.name) },
                    supportingContent = {
                        Column {
                            Text("Last seen ${shortDate(f.lastSeen)}")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Send them a copy of my library", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = f.shareLibrary, onCheckedChange = { on -> scope.launch { store.setShare(f.id, on) } })
                            }
                            val lib = libraries[f.id]
                            if (lib != null) {
                                TextButton(onClick = { onLibrary(f.id) }) {
                                    Text("Their library · ${lib.count} cards · ${shortDate(lib.receivedAt)}")
                                }
                            }
                        }
                    },
                    trailingContent = {
                        Button(onClick = { link.connect(f.id, f.name) }, enabled = enabled) { Text("Connect") }
                    },
                )
            }
        }
    }
}

@Composable
private fun TradesTab(trades: List<TradeView>) {
    val store = LocalContext.current.tradeStore
    val scope = rememberCoroutineScope()
    var finish by remember { mutableStateOf<TradeView?>(null) }
    var cancel by remember { mutableStateOf<TradeView?>(null) }
    if (trades.isEmpty()) {
        Text("No trades yet.", Modifier.padding(24.dp))
        return
    }
    val pending = trades.filter { it.trade.status == STATUS_PENDING }
    val history = trades.filter { it.trade.status != STATUS_PENDING }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (pending.isNotEmpty()) {
            item { Header("Pending") }
            items(pending, key = { it.trade.id }) { t ->
                TradeItem(t, onDone = { finish = t }, onCancel = { cancel = t })
            }
        }
        if (history.isNotEmpty()) {
            item { Header("History") }
            items(history, key = { it.trade.id }) { t -> TradeItem(t) }
        }
    }
    finish?.let { t ->
        val out = t.give.sumOf { it.quantity }
        val inn = t.get.sumOf { it.quantity }
        ConfirmDialog(
            title = "Mark as traded?",
            text = "Do this once the cards changed hands. Your library loses $out and gains $inn ${if (inn == 1) "card" else "cards"}.",
            confirm = "Mark traded",
            onDismiss = { finish = null },
        ) {
            scope.launch { store.complete(t.trade.id) }
            finish = null
        }
    }
    cancel?.let { t ->
        ConfirmDialog(
            title = "Cancel this trade?",
            text = "Your cards unlock. ${t.trade.friendName} must cancel on their phone too.",
            confirm = "Cancel trade",
            onDismiss = { cancel = null },
        ) {
            scope.launch { store.cancel(t.trade.id) }
            cancel = null
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun TradeItem(t: TradeView, onDone: (() -> Unit)? = null, onCancel: (() -> Unit)? = null) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.trade.friendName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                val status = when (t.trade.status) {
                    STATUS_DONE -> "Traded ${shortDate(t.trade.closedAt ?: t.trade.createdAt)}"
                    STATUS_CANCELLED -> "Cancelled"
                    else -> "Agreed ${shortDate(t.trade.createdAt)}"
                }
                Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LineGroup("You give", t.give)
            LineGroup("You get", t.get)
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
private fun LineGroup(title: String, lines: List<LineCard>) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    if (lines.isEmpty()) {
        Text("Nothing", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    lines.forEach { l ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${l.quantity}× ${l.card.name}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (l.foil) Text("✦ foil", style = MaterialTheme.typography.labelMedium, color = FOIL_GOLD)
        }
    }
}
