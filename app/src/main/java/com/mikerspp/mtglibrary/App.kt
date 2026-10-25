package com.mikerspp.mtglibrary

import android.app.Application
import android.content.Context
import androidx.room.Room
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.mikerspp.mtglibrary.data.AppDatabase
import com.mikerspp.mtglibrary.data.MIGRATION_1_2
import com.mikerspp.mtglibrary.data.MIGRATION_2_3
import com.mikerspp.mtglibrary.data.Repository
import com.mikerspp.mtglibrary.data.Scryfall
import com.mikerspp.mtglibrary.data.USER_AGENT
import com.mikerspp.mtglibrary.ui.ThemeState
import okhttp3.OkHttpClient

class App : Application(), SingletonImageLoader.Factory {
    val repo: Repository by lazy {
        val db = Room.databaseBuilder(this, AppDatabase::class.java, "mtg.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .build()
        Repository(db, Scryfall())
    }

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

val Context.themeState: ThemeState
    get() = (applicationContext as App).themeState
