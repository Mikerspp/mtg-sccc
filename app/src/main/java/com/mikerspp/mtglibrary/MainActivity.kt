@file:OptIn(ExperimentalLayoutApi::class, FlowPreview::class)

package com.mikerspp.mtglibrary

import android.widget.Toast
import com.mikerspp.mtglibrary.ui.value.ValueScreen
import com.mikerspp.mtglibrary.ui.lands.LandsScreen
import com.mikerspp.mtglibrary.ui.decks.IdeasScreen
import com.mikerspp.mtglibrary.trade.FriendLibraryScreen
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.onStart
import com.mikerspp.mtglibrary.data.collectBatches
import com.mikerspp.mtglibrary.data.wishlistNotice

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mikerspp.mtglibrary.sync.SyncScreen
import com.mikerspp.mtglibrary.ui.AppTheme
import kotlinx.coroutines.launch
import com.mikerspp.mtglibrary.ui.Browse
import com.mikerspp.mtglibrary.ui.isDark
import com.mikerspp.mtglibrary.ui.card.CardScreen
import com.mikerspp.mtglibrary.ui.collection.CollectionScreen
import com.mikerspp.mtglibrary.ui.decks.DashboardScreen
import com.mikerspp.mtglibrary.ui.decks.PlaytestScreen
import com.mikerspp.mtglibrary.ui.decks.DeckScreen
import com.mikerspp.mtglibrary.ui.decks.DecksScreen
import com.mikerspp.mtglibrary.ui.decks.ImportDeckScreen
import com.mikerspp.mtglibrary.ui.scan.ScanScreen
import com.mikerspp.mtglibrary.trade.StagedScreen
import com.mikerspp.mtglibrary.trade.TradeScanScreen
import com.mikerspp.mtglibrary.trade.TradeScreen
import com.mikerspp.mtglibrary.trade.TradeSessionScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val mode = themeState.mode
            val dark = isDark(mode)
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                )
            }
            AppTheme(mode) { AppNav() }
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("collection", "Library", Icons.Default.LocalLibrary),
    Tab("scan", "Scan", Icons.Default.CameraAlt),
    Tab("decks", "Decks", Icons.Default.Style),
    Tab("trade", "Trade", Icons.Default.SwapHoriz),
)

private fun NavController.openTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun AppNav() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("backfill_v3", false)) {
            try {
                context.repo.refreshAllCards()
                prefs.edit().putBoolean("backfill_v3", true).apply()
            } catch (e: Exception) {
                Unit
            }
        }
        try {
            context.repo.refreshStale()
        } catch (e: Exception) {
            Unit
        }
    }
    LaunchedEffect(Unit) {
        context.appScope.launch {
            runCatching { if (context.repo.pricesDueToday()) context.repo.refreshPrices { _, _ -> } }
        }
    }
    LaunchedEffect(Unit) {
        context.repo.changes.onStart { emit(Unit) }.debounce(4_000).collectLatest { context.repo.tagRoles() }
    }
    LaunchedEffect(Unit) {
        collectBatches(context.repo.wishlistHits) { Toast.makeText(context, wishlistNotice(it), Toast.LENGTH_SHORT).show() }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val client = context.syncClient
            if (client.paired != null) {
                when (event) {
                    Lifecycle.Event.ON_START -> client.startLive(context.appScope)
                    Lifecycle.Event.ON_STOP -> {
                        client.stopLive()
                        context.appScope.launch { client.sync(manual = false) }
                    }
                    else -> Unit
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val openSingle: (String) -> Unit = {
        Browse.ids = listOf(it)
        nav.navigate("card/$it")
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = { nav.openTab(t.route) },
                            icon = { Icon(t.icon, null) },
                            label = { Text(t.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "collection",
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding),
        ) {
            composable("collection") {
                CollectionScreen(
                    onCard = { nav.navigate("card/$it") },
                    onSync = { nav.navigate("sync") },
                    onDeck = { nav.navigate("deck/$it") },
                    onValue = { nav.navigate("value") },
                    onLands = { nav.navigate("lands") },
                )
            }
            composable("lands") {
                LandsScreen(onBack = { nav.popBackStack() })
            }
            composable("value") {
                ValueScreen(onBack = { nav.popBackStack() })
            }
            composable("sync") {
                SyncScreen(onBack = { nav.popBackStack() })
            }
            composable("scan") {
                ScanScreen(onCard = openSingle)
            }
            composable("scan/{deckId}", arguments = listOf(navArgument("deckId") { type = NavType.LongType })) { e ->
                ScanScreen(
                    initialDeckId = e.arguments?.getLong("deckId"),
                    onCard = openSingle,
                    onBack = { nav.popBackStack() },
                )
            }
            composable("decks") {
                DecksScreen(onDeck = { nav.navigate("deck/$it") }, onImport = { nav.navigate("import") }, onIdeas = { nav.navigate("ideas") })
            }
            composable("ideas") {
                IdeasScreen(
                    onBack = { nav.popBackStack() },
                    onDeck = { id ->
                        nav.popBackStack()
                        nav.navigate("deck/$id")
                    },
                )
            }
            composable("trade") {
                TradeScreen(
                    onSession = { nav.navigate("trade/session") { launchSingleTop = true } },
                    onScan = { nav.navigate("trade/scan") },
                    onCard = { nav.navigate("card/$it") },
                    onStaged = { nav.navigate("trade/staged/$it") },
                    onFriend = { nav.navigate("friend/$it") },
                )
            }
            composable("trade/staged/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                StagedScreen(
                    id = e.arguments?.getString("id").orEmpty(),
                    onBack = { nav.popBackStack() },
                    onCard = { nav.navigate("card/$it") },
                )
            }
            composable("friend/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                FriendLibraryScreen(
                    friendId = e.arguments?.getString("id").orEmpty(),
                    onBack = { nav.popBackStack() },
                    onCard = { nav.navigate("card/$it") },
                )
            }
            composable("trade/session") {
                TradeSessionScreen(onBack = { nav.popBackStack() })
            }
            composable("trade/scan") {
                TradeScanScreen(onBack = { nav.popBackStack() })
            }
            composable("import") {
                ImportDeckScreen(
                    onBack = { nav.popBackStack() },
                    onDone = { id ->
                        nav.popBackStack()
                        nav.navigate("deck/$id")
                    },
                )
            }
            composable(
                "card/{id}?deck={deck}",
                arguments = listOf(
                    navArgument("id") { type = NavType.StringType },
                    navArgument("deck") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                ),
            ) { e ->
                CardScreen(
                    initialId = e.arguments?.getString("id").orEmpty(),
                    deckId = e.arguments?.getLong("deck")?.takeIf { it >= 0 },
                    onBack = { nav.popBackStack() },
                    onDeck = { nav.navigate("deck/$it") },
                )
            }
            composable("deck/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                DeckScreen(
                    deckId = e.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() },
                    onCard = { nav.navigate("card/$it?deck=${e.arguments?.getLong("id") ?: 0L}") },
                    onScan = { nav.navigate("scan/${e.arguments?.getLong("id") ?: 0L}") },
                    onDeck = { id ->
                        nav.popBackStack()
                        nav.navigate("deck/$id")
                    },
                    onDashboard = { nav.navigate("dashboard/${e.arguments?.getLong("id") ?: 0L}") },
                    onPlaytest = { nav.navigate("playtest/${e.arguments?.getLong("id") ?: 0L}") },
                )
            }
            composable("playtest/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                PlaytestScreen(deckId = e.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
            }
            composable("dashboard/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                DashboardScreen(deckId = e.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
            }
        }
    }
}
