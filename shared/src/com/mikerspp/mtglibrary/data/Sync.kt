package com.mikerspp.mtglibrary.data

import org.json.JSONArray
import org.json.JSONObject

const val SYNC_PORT = 8765
const val SYNC_SERVICE = "_mtglib._tcp"

const val STATUS_PENDING = "pending"
const val STATUS_DONE = "done"
const val STATUS_CANCELLED = "cancelled"

object Kinds {
    const val ENTRY = "entry"
    const val DECK = "deck"
    const val DECK_CARD = "deck_card"
    const val BINDER = "binder"
    const val WANT = "want"
    const val STAGED = "staged"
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
    val bracket: Int? = null,
)

data class SyncDeckCard(
    val deckUid: String,
    val oracleId: String,
    val cardId: String,
    val quantity: Int,
    val updatedAt: Long,
    val board: String = BOARD_MAIN,
) {
    val key: String get() = deckCardKey(deckUid, oracleId, board)
}

fun deckCardKey(deckUid: String, oracleId: String, board: String = BOARD_MAIN) =
    if (board == BOARD_MAIN) "$deckUid|$oracleId" else "$deckUid|$oracleId|$board"

data class DeckCardRef(val deckUid: String, val oracleId: String, val board: String)

fun parseDeckCardKey(key: String): DeckCardRef {
    val parts = key.split("|")
    return DeckCardRef(parts[0], parts.getOrElse(1) { "" }, parts.getOrElse(2) { BOARD_MAIN })
}

data class Tombstone(val kind: String, val key: String, val deletedAt: Long)

data class SyncBinder(val cardId: String, val quantity: Int, val foilQuantity: Int, val updatedAt: Long)

data class SyncWant(val oracleId: String, val cardId: String, val addedAt: Long, val updatedAt: Long)

data class SyncTradeLine(val cardId: String, val foil: Boolean, val outgoing: Boolean, val quantity: Int)

data class SyncTrade(
    val id: String,
    val friendId: String,
    val friendName: String,
    val status: String,
    val createdAt: Long,
    val closedAt: Long?,
    val updatedAt: Long,
    val lines: List<SyncTradeLine>,
)

data class SyncFriendLib(val friendId: String, val name: String, val receivedAt: Long, val json: String)

data class FriendCard(val card: CardEntity, val normal: Int, val foil: Int)

fun parseFriendCards(json: String): List<FriendCard> {
    val arr = JSONObject(json).optJSONArray("cards") ?: return emptyList()
    return (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        FriendCard(SyncCodec.cardFromJson(o.getJSONObject("card")), o.optInt("normal"), o.optInt("foil"))
    }
}

data class StagedCard(val cardId: String, val quantity: Int, val foilQuantity: Int)

data class SyncStaged(
    val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val cards: List<StagedCard>,
)

fun tradeWins(remote: SyncTrade, local: SyncTrade?): Boolean = when {
    local == null -> true
    local.status != STATUS_PENDING && remote.status == STATUS_PENDING -> false
    local.status == STATUS_PENDING && remote.status != STATUS_PENDING -> true
    else -> remote.updatedAt > local.updatedAt
}

fun lockedByCard(trades: Collection<SyncTrade>): Map<String, Int> =
    trades.filter { it.status == STATUS_PENDING }
        .flatMap { t -> t.lines.filter { it.outgoing } }
        .groupBy { it.cardId }
        .mapValues { (_, l) -> l.sumOf { it.quantity } }

data class SyncState(
    val cards: List<CardEntity> = emptyList(),
    val entries: List<SyncEntry> = emptyList(),
    val decks: List<SyncDeck> = emptyList(),
    val deckCards: List<SyncDeckCard> = emptyList(),
    val tombstones: List<Tombstone> = emptyList(),
    val binder: List<SyncBinder> = emptyList(),
    val wants: List<SyncWant> = emptyList(),
    val trades: List<SyncTrade> = emptyList(),
    val staged: List<SyncStaged> = emptyList(),
    val prices: List<PricePoint> = emptyList(),
    val friendLibs: List<SyncFriendLib> = emptyList(),
    val friendIds: List<String>? = null,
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

    val binder = pick(a.binder + b.binder, Kinds.BINDER, { it.cardId }, { it.updatedAt })
    val wants = pick(a.wants + b.wants, Kinds.WANT, { it.oracleId }, { it.updatedAt })
    val trades = (a.trades + b.trades).groupBy { it.id }.values.map { list ->
        list.reduce { best, t -> if (tradeWins(t, best)) t else best }
    }
    val staged = pick(a.staged + b.staged, Kinds.STAGED, { it.id }, { it.updatedAt })

    val live = mapOf(
        Kinds.ENTRY to entries.map { it.cardId }.toSet(),
        Kinds.DECK to liveDecks,
        Kinds.DECK_CARD to deckCards.map { it.key }.toSet(),
        Kinds.BINDER to binder.map { it.cardId }.toSet(),
        Kinds.WANT to wants.map { it.oracleId }.toSet(),
        Kinds.STAGED to staged.map { it.id }.toSet(),
    )
    val tombstones = stones.values.filter { s -> s.key !in (live[s.kind] ?: emptySet()) }
    return SyncState(cards, entries, decks, deckCards, tombstones, binder, wants, trades, staged)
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
                .put("bracket", d.bracket ?: JSONObject.NULL)
        }))
        .put("deckCards", JSONArray(s.deckCards.map { dc ->
            JSONObject()
                .put("deckUid", dc.deckUid)
                .put("oracleId", dc.oracleId)
                .put("cardId", dc.cardId)
                .put("quantity", dc.quantity)
                .put("updatedAt", dc.updatedAt)
                .put("board", dc.board)
        }))
        .put("tombstones", JSONArray(s.tombstones.map { t ->
            JSONObject().put("kind", t.kind).put("key", t.key).put("deletedAt", t.deletedAt)
        }))
        .put("binder", JSONArray(s.binder.map { b ->
            JSONObject()
                .put("cardId", b.cardId)
                .put("quantity", b.quantity)
                .put("foilQuantity", b.foilQuantity)
                .put("updatedAt", b.updatedAt)
        }))
        .put("wants", JSONArray(s.wants.map { w ->
            JSONObject()
                .put("oracleId", w.oracleId)
                .put("cardId", w.cardId)
                .put("addedAt", w.addedAt)
                .put("updatedAt", w.updatedAt)
        }))
        .put("trades", JSONArray(s.trades.map { t ->
            JSONObject()
                .put("id", t.id)
                .put("friendId", t.friendId)
                .put("friendName", t.friendName)
                .put("status", t.status)
                .put("createdAt", t.createdAt)
                .put("closedAt", t.closedAt ?: JSONObject.NULL)
                .put("updatedAt", t.updatedAt)
                .put("lines", JSONArray(t.lines.map { l ->
                    JSONObject()
                        .put("cardId", l.cardId)
                        .put("foil", l.foil)
                        .put("outgoing", l.outgoing)
                        .put("quantity", l.quantity)
                }))
        }))
        .put("staged", JSONArray(s.staged.map { b ->
            JSONObject()
                .put("id", b.id)
                .put("name", b.name)
                .put("createdAt", b.createdAt)
                .put("updatedAt", b.updatedAt)
                .put("cards", JSONArray(b.cards.map { c ->
                    JSONObject().put("cardId", c.cardId).put("quantity", c.quantity).put("foilQuantity", c.foilQuantity)
                }))
        }))
        .put("friendLibs", JSONArray(s.friendLibs.map { f ->
            JSONObject().put("friendId", f.friendId).put("name", f.name).put("receivedAt", f.receivedAt).put("json", f.json)
        }))
        .apply { s.friendIds?.let { put("friendIds", JSONArray(it)) } }
        .put("prices", JSONArray(s.prices.groupBy { it.day }.map { (day, list) ->
            JSONObject().put("day", day).put("rows", JSONArray(list.map { p ->
                JSONArray().put(p.cardId).put(p.eur.orNull()).put(p.eurFoil.orNull()).put(p.usd.orNull()).put(p.usdFoil.orNull()).put(p.at)
            }))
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
                    bracket = if (d.has("bracket") && !d.isNull("bracket")) d.optInt("bracket") else null,
                )
            },
            deckCards = o.objects("deckCards").map { dc ->
                SyncDeckCard(
                    deckUid = dc.getString("deckUid"),
                    oracleId = dc.getString("oracleId"),
                    cardId = dc.getString("cardId"),
                    quantity = dc.optInt("quantity"),
                    updatedAt = dc.optLong("updatedAt"),
                    board = dc.optString("board", BOARD_MAIN).ifEmpty { BOARD_MAIN },
                )
            },
            tombstones = o.objects("tombstones").map { t ->
                Tombstone(t.getString("kind"), t.getString("key"), t.optLong("deletedAt"))
            },
            binder = o.objects("binder").map { b ->
                SyncBinder(b.getString("cardId"), b.optInt("quantity"), b.optInt("foilQuantity"), b.optLong("updatedAt"))
            },
            wants = o.objects("wants").map { w ->
                SyncWant(w.getString("oracleId"), w.optString("cardId"), w.optLong("addedAt"), w.optLong("updatedAt"))
            },
            trades = o.objects("trades").map { t ->
                SyncTrade(
                    id = t.getString("id"),
                    friendId = t.optString("friendId"),
                    friendName = t.optString("friendName"),
                    status = t.optString("status", STATUS_PENDING),
                    createdAt = t.optLong("createdAt"),
                    closedAt = if (t.isNull("closedAt")) null else t.optLong("closedAt"),
                    updatedAt = t.optLong("updatedAt"),
                    lines = t.objects("lines").map { l ->
                        SyncTradeLine(l.getString("cardId"), l.optBoolean("foil"), l.optBoolean("outgoing"), l.optInt("quantity"))
                    },
                )
            },
            staged = o.objects("staged").map { b ->
                SyncStaged(
                    id = b.getString("id"),
                    name = b.optString("name"),
                    createdAt = b.optLong("createdAt"),
                    updatedAt = b.optLong("updatedAt"),
                    cards = b.objects("cards").map { c ->
                        StagedCard(c.getString("cardId"), c.optInt("quantity"), c.optInt("foilQuantity"))
                    },
                )
            },
            friendLibs = o.objects("friendLibs").map { f ->
                SyncFriendLib(f.getString("friendId"), f.optString("name"), f.optLong("receivedAt"), f.optString("json"))
            },
            friendIds = o.optJSONArray("friendIds")?.let { a -> (0 until a.length()).map { a.getString(it) } },
            prices = o.objects("prices").flatMap { d ->
                val day = d.getString("day")
                val rows = d.optJSONArray("rows") ?: JSONArray()
                (0 until rows.length()).map { i ->
                    val r = rows.getJSONArray(i)
                    PricePoint(r.getString(0), day, r.num(1), r.num(2), r.num(3), r.num(4), r.optLong(5))
                }
            },
        )
    }

    private fun Double?.orNull(): Any = this ?: JSONObject.NULL

    private fun JSONArray.num(i: Int): Double? = if (isNull(i)) null else optDouble(i).takeIf { !it.isNaN() }

    fun cardJson(c: CardEntity): JSONObject = JSONObject()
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
        .put("legalities", c.legalities)
        .put("backImage", c.backImage ?: JSONObject.NULL)
        .put("oracleText", c.oracleText)
        .put("keywords", c.keywords)
        .put("edhrecRank", c.edhrecRank ?: JSONObject.NULL)
        .put("priceUsd", c.priceUsd ?: JSONObject.NULL)
        .put("priceUsdFoil", c.priceUsdFoil ?: JSONObject.NULL)
        .put("power", c.power ?: JSONObject.NULL)
        .put("toughness", c.toughness ?: JSONObject.NULL)

    fun cardFromJson(o: JSONObject) = CardEntity(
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
        legalities = o.optString("legalities"),
        backImage = o.nullableString("backImage"),
        oracleText = o.optString("oracleText"),
        keywords = o.optString("keywords"),
        edhrecRank = if (o.has("edhrecRank") && !o.isNull("edhrecRank")) o.optInt("edhrecRank") else null,
        priceUsd = if (o.isNull("priceUsd")) null else o.optDouble("priceUsd"),
        priceUsdFoil = if (o.isNull("priceUsdFoil")) null else o.optDouble("priceUsdFoil"),
        power = o.nullableString("power"),
        toughness = o.nullableString("toughness"),
    )

    private fun JSONObject.objects(key: String): List<JSONObject> {
        val arr = optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }

    private fun JSONObject.nullableString(key: String): String? = if (isNull(key)) null else optString(key)
}
