package com.mikerspp.mtglibrary.data

import org.json.JSONArray
import org.json.JSONObject

const val SYNC_PORT = 8765
const val SYNC_SERVICE = "_mtglib._tcp"

object Kinds {
    const val ENTRY = "entry"
    const val DECK = "deck"
    const val DECK_CARD = "deck_card"
}

data class SyncEntry(
    val cardId: String,
    val quantity: Int,
    val foilQuantity: Int,
    val printingChosen: Boolean,
    val addedAt: Long,
    val updatedAt: Long,
)

data class SyncDeck(
    val uid: String,
    val name: String,
    val createdAt: Long,
    val format: String,
    val commander1: String?,
    val commander2: String?,
    val updatedAt: Long,
)

data class SyncDeckCard(
    val deckUid: String,
    val oracleId: String,
    val cardId: String,
    val quantity: Int,
    val updatedAt: Long,
) {
    val key: String get() = deckCardKey(deckUid, oracleId)
}

fun deckCardKey(deckUid: String, oracleId: String) = "$deckUid|$oracleId"

data class Tombstone(val kind: String, val key: String, val deletedAt: Long)

data class SyncState(
    val cards: List<CardEntity> = emptyList(),
    val entries: List<SyncEntry> = emptyList(),
    val decks: List<SyncDeck> = emptyList(),
    val deckCards: List<SyncDeckCard> = emptyList(),
    val tombstones: List<Tombstone> = emptyList(),
)

fun mergeStates(a: SyncState, b: SyncState): SyncState {
    val cards = (a.cards + b.cards).groupBy { it.id }.values.map { list -> list.maxBy { it.updatedAt } }
    val stones = (a.tombstones + b.tombstones)
        .groupBy { it.kind to it.key }
        .mapValues { (_, list) -> list.maxBy { it.deletedAt } }

    fun <T> pick(items: List<T>, kind: String, key: (T) -> String, time: (T) -> Long): List<T> =
        items.groupBy(key).mapNotNull { (k, list) ->
            val best = list.maxBy(time)
            val stone = stones[kind to k]
            if (stone != null && stone.deletedAt >= time(best)) null else best
        }

    val entries = pick(a.entries + b.entries, Kinds.ENTRY, { it.cardId }, { it.updatedAt })
    val decks = pick(a.decks + b.decks, Kinds.DECK, { it.uid }, { it.updatedAt })
    val liveDecks = decks.map { it.uid }.toSet()
    val deckCards = pick(a.deckCards + b.deckCards, Kinds.DECK_CARD, { it.key }, { it.updatedAt })
        .filter { it.deckUid in liveDecks }

    val live = mapOf(
        Kinds.ENTRY to entries.map { it.cardId }.toSet(),
        Kinds.DECK to liveDecks,
        Kinds.DECK_CARD to deckCards.map { it.key }.toSet(),
    )
    val tombstones = stones.values.filter { s -> s.key !in (live[s.kind] ?: emptySet()) }
    return SyncState(cards, entries, decks, deckCards, tombstones)
}

object SyncCodec {
    fun encode(s: SyncState): String = JSONObject()
        .put("version", 1)
        .put("cards", JSONArray(s.cards.map { cardJson(it) }))
        .put("entries", JSONArray(s.entries.map { e ->
            JSONObject()
                .put("cardId", e.cardId)
                .put("quantity", e.quantity)
                .put("foilQuantity", e.foilQuantity)
                .put("printingChosen", e.printingChosen)
                .put("addedAt", e.addedAt)
                .put("updatedAt", e.updatedAt)
        }))
        .put("decks", JSONArray(s.decks.map { d ->
            JSONObject()
                .put("uid", d.uid)
                .put("name", d.name)
                .put("createdAt", d.createdAt)
                .put("format", d.format)
                .put("commander1", d.commander1 ?: JSONObject.NULL)
                .put("commander2", d.commander2 ?: JSONObject.NULL)
                .put("updatedAt", d.updatedAt)
        }))
        .put("deckCards", JSONArray(s.deckCards.map { dc ->
            JSONObject()
                .put("deckUid", dc.deckUid)
                .put("oracleId", dc.oracleId)
                .put("cardId", dc.cardId)
                .put("quantity", dc.quantity)
                .put("updatedAt", dc.updatedAt)
        }))
        .put("tombstones", JSONArray(s.tombstones.map { t ->
            JSONObject().put("kind", t.kind).put("key", t.key).put("deletedAt", t.deletedAt)
        }))
        .toString()

    fun decode(text: String): SyncState {
        val o = JSONObject(text)
        return SyncState(
            cards = o.objects("cards").map { cardFromJson(it) },
            entries = o.objects("entries").map { e ->
                SyncEntry(
                    cardId = e.getString("cardId"),
                    quantity = e.optInt("quantity"),
                    foilQuantity = e.optInt("foilQuantity"),
                    printingChosen = e.optBoolean("printingChosen"),
                    addedAt = e.optLong("addedAt"),
                    updatedAt = e.optLong("updatedAt"),
                )
            },
            decks = o.objects("decks").map { d ->
                SyncDeck(
                    uid = d.getString("uid"),
                    name = d.optString("name"),
                    createdAt = d.optLong("createdAt"),
                    format = d.optString("format", FORMAT_NORMAL),
                    commander1 = d.nullableString("commander1"),
                    commander2 = d.nullableString("commander2"),
                    updatedAt = d.optLong("updatedAt"),
                )
            },
            deckCards = o.objects("deckCards").map { dc ->
                SyncDeckCard(
                    deckUid = dc.getString("deckUid"),
                    oracleId = dc.getString("oracleId"),
                    cardId = dc.getString("cardId"),
                    quantity = dc.optInt("quantity"),
                    updatedAt = dc.optLong("updatedAt"),
                )
            },
            tombstones = o.objects("tombstones").map { t ->
                Tombstone(t.getString("kind"), t.getString("key"), t.optLong("deletedAt"))
            },
        )
    }

    private fun cardJson(c: CardEntity): JSONObject = JSONObject()
        .put("id", c.id)
        .put("oracleId", c.oracleId)
        .put("name", c.name)
        .put("setCode", c.setCode)
        .put("setName", c.setName)
        .put("collectorNumber", c.collectorNumber)
        .put("rarity", c.rarity)
        .put("manaCost", c.manaCost)
        .put("cmc", c.cmc)
        .put("typeLine", c.typeLine)
        .put("colors", c.colors)
        .put("colorIdentity", c.colorIdentity)
        .put("imageSmall", c.imageSmall ?: JSONObject.NULL)
        .put("imageNormal", c.imageNormal ?: JSONObject.NULL)
        .put("priceEur", c.priceEur ?: JSONObject.NULL)
        .put("priceEurFoil", c.priceEurFoil ?: JSONObject.NULL)
        .put("releasedAt", c.releasedAt)
        .put("updatedAt", c.updatedAt)

    private fun cardFromJson(o: JSONObject) = CardEntity(
        id = o.getString("id"),
        oracleId = o.optString("oracleId"),
        name = o.optString("name"),
        setCode = o.optString("setCode"),
        setName = o.optString("setName"),
        collectorNumber = o.optString("collectorNumber"),
        rarity = o.optString("rarity"),
        manaCost = o.optString("manaCost"),
        cmc = o.optDouble("cmc", 0.0).let { if (it.isNaN()) 0.0 else it },
        typeLine = o.optString("typeLine"),
        colors = o.optString("colors"),
        colorIdentity = o.optString("colorIdentity"),
        imageSmall = o.nullableString("imageSmall"),
        imageNormal = o.nullableString("imageNormal"),
        priceEur = if (o.isNull("priceEur")) null else o.optDouble("priceEur"),
        priceEurFoil = if (o.isNull("priceEurFoil")) null else o.optDouble("priceEurFoil"),
        releasedAt = o.optString("releasedAt"),
        updatedAt = o.optLong("updatedAt"),
    )

    private fun JSONObject.objects(key: String): List<JSONObject> {
        val arr = optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }

    private fun JSONObject.nullableString(key: String): String? = if (isNull(key)) null else optString(key)
}
