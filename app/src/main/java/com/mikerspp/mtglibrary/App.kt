package com.mikerspp.mtglibrary

import com.mikerspp.mtglibrary.ui.PickerView
import android.app.Application
import android.content.Context
import androidx.room.Room
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.mikerspp.mtglibrary.data.AppDatabase
import com.mikerspp.mtglibrary.data.DeckImportService
import com.mikerspp.mtglibrary.data.MIGRATION_1_2
import com.mikerspp.mtglibrary.data.MIGRATION_2_3
import com.mikerspp.mtglibrary.data.MIGRATION_3_4
import com.mikerspp.mtglibrary.data.MIGRATION_7_8
import com.mikerspp.mtglibrary.data.MIGRATION_8_9
import com.mikerspp.mtglibrary.data.MIGRATION_9_10
import com.mikerspp.mtglibrary.data.PriceTrend
import com.mikerspp.mtglibrary.data.PriceWorker
import com.mikerspp.mtglibrary.data.Repository
import com.mikerspp.mtglibrary.data.Scryfall
import com.mikerspp.mtglibrary.data.Spellbook
import com.mikerspp.mtglibrary.data.USER_AGENT
import com.mikerspp.mtglibrary.sync.SyncClient
import com.mikerspp.mtglibrary.trade.MIGRATION_4_5
import com.mikerspp.mtglibrary.trade.MIGRATION_5_6
import com.mikerspp.mtglibrary.trade.MIGRATION_6_7
import com.mikerspp.mtglibrary.trade.TradeLink
import com.mikerspp.mtglibrary.trade.TradeStore
import com.mikerspp.mtglibrary.ui.ThemeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class App : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        PriceWorker.schedule(this)
        val prefs = getSharedPreferences("views", Context.MODE_PRIVATE)
        PriceTrend.enabled = prefs.getString("priceTrend", "on") != "off"
        PriceTrend.onToggle = { on -> prefs.edit().putString("priceTrend", if (on) "on" else "off").apply() }
        PriceTrend.history = { id -> repo.cardPrices(id) }
        PickerView.gallery = prefs.getString("pickerGallery", "off") == "on"
        PickerView.onChange = { on -> prefs.edit().putString("pickerGallery", if (on) "on" else "off").apply() }
        scope.launch { repo.priceBaselines().collect { PriceTrend.baselines = it } }
    }

    private val db: AppDatabase by lazy {
        Room.databaseBuilder(this, AppDatabase::class.java, "mtg.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
            .build()
    }

    val repo: Repository by lazy { Repository(db, Scryfall()) }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val tradeStore: TradeStore by lazy { TradeStore(this, db, repo) }

    val tradeLink: TradeLink by lazy { TradeLink(this, tradeStore, scope) }

    val syncClient: SyncClient by lazy { SyncClient(this, repo) }

    val importService: DeckImportService by lazy { DeckImportService(Scryfall()) }

    val spellbook: Spellbook by lazy { Spellbook() }

    val themeState: ThemeState by lazy { ThemeState(getSharedPreferences("app", MODE_PRIVATE)) }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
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
            .crossfade(true)
            .build()
    }
}

val Context.repo: Repository
    get() = (applicationContext as App).repo

val Context.syncClient: SyncClient
    get() = (applicationContext as App).syncClient

val Context.importService: DeckImportService
    get() = (applicationContext as App).importService

val Context.spellbook: Spellbook
    get() = (applicationContext as App).spellbook

val Context.appScope: CoroutineScope
    get() = (applicationContext as App).scope

val Context.themeState: ThemeState
    get() = (applicationContext as App).themeState

val Context.tradeStore: TradeStore
    get() = (applicationContext as App).tradeStore

val Context.tradeLink: TradeLink
    get() = (applicationContext as App).tradeLink
