package com.mikerspp.mtglibrary

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.mikerspp.mtglibrary.data.AppDatabase
import com.mikerspp.mtglibrary.data.Repository
import com.mikerspp.mtglibrary.data.Scryfall

class App : Application() {
    val repo: Repository by lazy {
        val db = Room.databaseBuilder(this, AppDatabase::class.java, "mtg.db").build()
        Repository(db, Scryfall())
    }
}

val Context.repo: Repository
    get() = (applicationContext as App).repo
