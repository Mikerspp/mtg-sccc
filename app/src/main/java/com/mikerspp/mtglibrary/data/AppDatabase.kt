package com.mikerspp.mtglibrary.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [CardEntity::class, EntryEntity::class, DeckEntity::class, DeckCardEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): MtgDao
}
