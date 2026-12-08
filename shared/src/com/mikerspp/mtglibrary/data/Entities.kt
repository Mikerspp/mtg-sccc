package com.mikerspp.mtglibrary.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

const val FORMAT_NORMAL = "normal"
const val FORMAT_COMMANDER = "commander"

const val BOARD_MAIN = "main"
const val BOARD_SIDE = "side"
const val BOARD_MAYBE = "maybe"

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
    val colorIdentity: String,
    val imageSmall: String?,
    val imageNormal: String?,
    val priceEur: Double?,
    val priceEurFoil: Double?,
    val releasedAt: String,
    val updatedAt: Long,
    val legalities: String = "",
    val backImage: String? = null,
    val oracleText: String = "",
    val keywords: String = "",
    val edhrecRank: Int? = null,
    val priceUsd: Double? = null,
    val priceUsdFoil: Double? = null,
    val power: String? = null,
    val toughness: String? = null,
)

val CardEntity.pt: String? get() = power?.takeIf { it.isNotEmpty() }?.let { "$it/${toughness.orEmpty()}" }

fun ptValue(s: String?): Int? {
    if (s.isNullOrEmpty()) return null
    return Regex("^-?\\d+").find(s)?.value?.toIntOrNull() ?: 0
}

@Entity(tableName = "entries")
data class EntryEntity(
    @PrimaryKey val cardId: String,
    val quantity: Int,
    val printingChosen: Boolean,
    val addedAt: Long,
    val foilQuantity: Int = 0,
    val updatedAt: Long = 0,
)

val EntryEntity.total: Int get() = quantity + foilQuantity

@Entity(tableName = "decks", indices = [Index(value = ["uid"], unique = true)])
data class DeckEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val format: String = FORMAT_NORMAL,
    val commander1: String? = null,
    val commander2: String? = null,
    val uid: String = UUID.randomUUID().toString(),
    val updatedAt: Long = 0,
    val bracket: Int? = null,
)

val DeckEntity.isCommander: Boolean get() = format == FORMAT_COMMANDER

@Entity(tableName = "deck_cards", primaryKeys = ["deckId", "oracleId", "board"])
data class DeckCardEntity(
    val deckId: Long,
    val oracleId: String,
    val cardId: String,
    val quantity: Int,
    val updatedAt: Long = 0,
    val board: String = BOARD_MAIN,
)

@Entity(tableName = "tombstones", primaryKeys = ["kind", "itemKey"])
data class TombstoneEntity(
    val kind: String,
    val itemKey: String,
    val deletedAt: Long,
)

data class OwnedCard(
    @Embedded val card: CardEntity,
    val quantity: Int,
    val foilQuantity: Int,
    val printingChosen: Boolean,
    val addedAt: Long,
)

val OwnedCard.total: Int get() = quantity + foilQuantity

val OwnedCard.value: Double
    get() = valueIn(Prices.main)

fun OwnedCard.valueIn(money: Money): Double =
    quantity * (card.priceIn(money) ?: 0.0) + foilQuantity * (card.priceIn(money, foil = true) ?: 0.0)

data class DeckLine(
    @Embedded val card: CardEntity,
    val quantity: Int,
    val owned: Int,
    val board: String = BOARD_MAIN,
    val needed: Int = 0,
)

data class DeckSummary(
    val id: Long,
    val name: String,
    val total: Int,
    val missing: Int,
    val format: String,
    val identity: String,
    val shared: Int,
)

val DeckSummary.isCommander: Boolean get() = format == FORMAT_COMMANDER

data class DeckUse(val id: Long, val name: String, val quantity: Int, val board: String = BOARD_MAIN)
