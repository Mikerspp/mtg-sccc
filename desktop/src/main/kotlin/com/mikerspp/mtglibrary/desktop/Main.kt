package com.mikerspp.mtglibrary.desktop

import com.mikerspp.mtglibrary.ui.PickerView
import kotlinx.coroutines.flow.map
import java.util.prefs.Preferences
import com.mikerspp.mtglibrary.data.PriceTrend
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.mikerspp.mtglibrary.data.Money
import com.mikerspp.mtglibrary.data.Prices
import com.mikerspp.mtglibrary.data.USER_AGENT
import com.mikerspp.mtglibrary.data.collectBatches
import com.mikerspp.mtglibrary.data.wishlistNotice
import com.mikerspp.mtglibrary.ui.LocalHiResImages
import com.mikerspp.mtglibrary.desktop.ui.DecksPage
import com.mikerspp.mtglibrary.desktop.ui.LibraryPage
import com.mikerspp.mtglibrary.desktop.ui.ScanPage
import com.mikerspp.mtglibrary.desktop.scan.Scanner
import com.mikerspp.mtglibrary.desktop.ui.SyncPage
import com.mikerspp.mtglibrary.desktop.ui.TradePage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import java.io.File

class DesktopApp(val repo: DesktopRepository, val server: SyncServer, val settings: Settings, val scanner: Scanner)

private fun imageLoader(context: PlatformContext, dir: File): ImageLoader {
    val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "image/*,*/*")
                    .build()
            )
        }
        .build()
    return ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
        .diskCache {
            DiskCache.Builder()
                .directory(File(dir, "image-cache").toOkioPath())
                .maxSizeBytes(512L * 1024 * 1024)
                .build()
        }
        .crossfade(true)
        .build()
}

fun main() {
    val dir = appDir()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = Settings(File(dir, "settings.json"))
    val repo = DesktopRepository(dir, scope)
    val server = SyncServer(repo, settings)
    val scanner = Scanner(repo, dir, scope)
    val app = DesktopApp(repo, server, settings, scanner)
    SingletonImageLoader.setSafe { context -> imageLoader(context, dir) }
    val viewPrefs = Preferences.userRoot().node("mtglibrary/views")
    PriceTrend.enabled = viewPrefs.get("priceTrend", "on") != "off"
    PriceTrend.onToggle = { on -> viewPrefs.put("priceTrend", if (on) "on" else "off") }
    PriceTrend.history = { id -> repo.prices.version.map { repo.prices.card(id) } }
    PickerView.gallery = viewPrefs.get("pickerGallery", "off") == "on"
    PickerView.onChange = { on -> viewPrefs.put("pickerGallery", if (on) "on" else "off") }
    scope.launch { repo.priceBaselines.collect { PriceTrend.baselines = it } }
    server.start()
    scope.launch {
        try {
            repo.refreshStale()
        } catch (e: Exception) {
            Unit
        }
    }

    application {
        Window(
            onCloseRequest = {
                server.stop()
                scanner.shutdown()
                repo.flush()
                exitApplication()
            },
            title = "MTG Library",
            state = rememberWindowState(width = 1320.dp, height = 860.dp),
            icon = rememberVectorPainter(Icons.Default.Style),
            onPreviewKeyEvent = { e ->
                KeyMods.ctrl = e.isCtrlPressed
                KeyMods.shift = e.isShiftPressed
                false
            },
        ) {
            AppTheme(settings.theme) { Shell(app) }
        }
    }
}

@Composable
fun AppTheme(choice: ThemeChoice, content: @Composable () -> Unit) {
    val dark = when (choice) {
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK, ThemeChoice.BLACK -> true
    }
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = if (choice == ThemeChoice.BLACK) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF080808),
            surfaceContainer = Color(0xFF0E0E0E),
            surfaceContainerHigh = Color(0xFF161616),
            surfaceContainerHighest = Color(0xFF1E1E1E),
        )
    } else {
        base
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalHiResImages provides true, content = content)
    }
}

private enum class Page { LIBRARY, DECKS, SCAN, TRADE, SYNC }

@Composable
private fun Shell(app: DesktopApp) {
    var page by remember { mutableStateOf(Page.LIBRARY) }
    var deckToOpen by remember { mutableStateOf<String?>(null) }
    var themeMenu by remember { mutableStateOf(false) }
    var moneyMenu by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        collectBatches(app.repo.wishlistHits) { snackbar.showSnackbar(wishlistNotice(it)) }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Row(Modifier.fillMaxSize()) {
            NavigationRail(Modifier.fillMaxHeight()) {
                NavigationRailItem(
                    selected = page == Page.LIBRARY,
                    onClick = { page = Page.LIBRARY },
                    icon = { Icon(Icons.Default.LocalLibrary, null) },
                    label = { Text("Library") },
                )
                NavigationRailItem(
                    selected = page == Page.DECKS,
                    onClick = { page = Page.DECKS },
                    icon = { Icon(Icons.Default.Style, null) },
                    label = { Text("Decks") },
                )
                NavigationRailItem(
                    selected = page == Page.SCAN,
                    onClick = { page = Page.SCAN },
                    icon = { Icon(Icons.Default.CameraAlt, null) },
                    label = { Text("Scan") },
                )
                NavigationRailItem(
                    selected = page == Page.TRADE,
                    onClick = { page = Page.TRADE },
                    icon = { Icon(Icons.Default.SwapHoriz, null) },
                    label = { Text("Trade") },
                )
                NavigationRailItem(
                    selected = page == Page.SYNC,
                    onClick = { page = Page.SYNC },
                    icon = { Icon(Icons.Default.Sync, null) },
                    label = { Text("Sync") },
                )
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { moneyMenu = true }) { Icon(Icons.Default.Paid, "Main currency") }
                    DropdownMenu(expanded = moneyMenu, onDismissRequest = { moneyMenu = false }) {
                        Money.entries.forEach { m ->
                            DropdownMenuItem(
                                text = { Text("${m.label} · ${m.source}") },
                                trailingIcon = { if (Prices.main == m) Icon(Icons.Default.Check, null) },
                                onClick = {
                                    app.settings.updateCurrency(m)
                                    moneyMenu = false
                                },
                            )
                        }
                    }
                }
                Box(Modifier.padding(bottom = 12.dp)) {
                    IconButton(onClick = { themeMenu = true }) { Icon(Icons.Default.Palette, "Theme") }
                    DropdownMenu(expanded = themeMenu, onDismissRequest = { themeMenu = false }) {
                        ThemeChoice.entries.forEach { t ->
                            DropdownMenuItem(
                                text = { Text(t.label) },
                                trailingIcon = { if (app.settings.theme == t) Icon(Icons.Default.Check, null) },
                                onClick = {
                                    app.settings.updateTheme(t)
                                    themeMenu = false
                                },
                            )
                        }
                    }
                }
            }
            VerticalDivider()
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                when (page) {
                    Page.LIBRARY -> LibraryPage(app.repo, onOpenDeck = { uid ->
                        deckToOpen = uid
                        page = Page.DECKS
                    })
                    Page.DECKS -> DecksPage(app.repo, open = deckToOpen, onOpened = { deckToOpen = null })
                    Page.SCAN -> ScanPage(app.repo, app.scanner)
                    Page.TRADE -> TradePage(app.repo)
                    Page.SYNC -> SyncPage(app.server, app.settings)
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}
