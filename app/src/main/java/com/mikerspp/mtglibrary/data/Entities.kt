package com.mikerspp.mtglibrary.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "cards", indices = [Index("oracleId"), Index("name")])
data class CardEntity(
    @PrimaryKey val id: String,
    val oracleId: String,
    val name: String,
    val setCode: String,
    val setName: String,
    val collectorNumber: String,
    val rarity: String,
    val manaCost: String,
    val cmc: Double,
    val typeLine: String,
    val colors: String,
    val imageSmall: String?,
    val imageNormal: String?,
    val priceEur: Double?,
    val priceEurFoil: Double?,
    val releasedAt: String,
    val updatedAt: Long,
)

@Entity(tableName = "entries")
data class EntryEntity(
    @PrimaryKey val cardId: String,
    val quantity: Int,
    val printingChosen: Boolean,
    val addedAt: Long,
)

@Entity(tableName = "decks")
data class DeckEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(tableName = "deck_cards", primaryKeys = ["deckId", "oracleId"])
data class DeckCardEntity(
    val deckId: Long,
    val oracleId: String,
    val cardId: String,
    val quantity: Int,
)

data class OwnedCard(
    @Embedded val card: CardEntity,
    val quantity: Int,
    val printingChosen: Boolean,
    val addedAt: Long,
)

data class DeckLine(
    @Embedded val card: CardEntity,
    val quantity: Int,
    val owned: Int,
)

data class DeckSummary(val id: Long, val name: String, val total: Int, val missing: Int)

data class DeckUse(val id: Long, val name: String, val quantity: Int)
