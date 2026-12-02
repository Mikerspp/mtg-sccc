package com.mikerspp.mtglibrary.trade

import com.mikerspp.mtglibrary.data.SyncCodec
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class Offer(
    val tradeId: String,
    val rev: Int,
    val from: String,
    val give: List<TradeLine>,
    val get: List<TradeLine>,
)

sealed interface Msg {
    data class Hello(val binder: List<TradeCard>, val wants: Set<String>) : Msg
    data class Propose(val offer: Offer) : Msg
    data class Accept(val tradeId: String, val rev: Int) : Msg
    data class Confirm(val tradeId: String, val rev: Int) : Msg
    data class Decline(val tradeId: String, val reason: String) : Msg
    data class Library(val cards: List<TradeCard>?) : Msg
}

object TradeCodec {
    fun encode(m: Msg): String {
        val o = JSONObject()
        when (m) {
            is Msg.Hello -> o.put("type", "hello")
                .put("binder", cardsJson(m.binder))
                .put("wants", JSONArray(m.wants.toList()))
            is Msg.Propose -> o.put("type", "propose")
                .put("tradeId", m.offer.tradeId)
                .put("rev", m.offer.rev)
                .put("from", m.offer.from)
                .put("give", lines(m.offer.give))
                .put("get", lines(m.offer.get))
            is Msg.Accept -> o.put("type", "accept").put("tradeId", m.tradeId).put("rev", m.rev)
            is Msg.Confirm -> o.put("type", "confirm").put("tradeId", m.tradeId).put("rev", m.rev)
            is Msg.Decline -> o.put("type", "decline").put("tradeId", m.tradeId).put("reason", m.reason)
            is Msg.Library -> o.put("type", "library").put("shared", m.cards != null).put("cards", cardsJson(m.cards.orEmpty()))
        }
        return o.toString()
    }

    fun decode(text: String): Msg? {
        val o = JSONObject(text)
        return when (o.optString("type")) {
            "hello" -> Msg.Hello(
                binder = readCards(o, "binder"),
                wants = o.optJSONArray("wants")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet(),
            )
            "propose" -> Msg.Propose(
                Offer(
                    tradeId = o.getString("tradeId"),
                    rev = o.optInt("rev"),
                    from = o.optString("from"),
                    give = readLines(o, "give"),
                    get = readLines(o, "get"),
                )
            )
            "accept" -> Msg.Accept(o.getString("tradeId"), o.optInt("rev"))
            "confirm" -> Msg.Confirm(o.getString("tradeId"), o.optInt("rev"))
            "decline" -> Msg.Decline(o.getString("tradeId"), o.optString("reason"))
            "library" -> Msg.Library(if (o.optBoolean("shared")) readCards(o, "cards") else null)
            else -> null
        }
    }

    fun cardsJson(list: List<TradeCard>) = JSONArray(list.map {
        JSONObject().put("card", SyncCodec.cardJson(it.card)).put("normal", it.normal).put("foil", it.foil).put("listed", it.listed)
    })

    fun readCards(o: JSONObject, key: String) = o.objects(key).map {
        TradeCard(SyncCodec.cardFromJson(it.getJSONObject("card")), it.optInt("normal"), it.optInt("foil"), it.optBoolean("listed", true))
    }

    private fun lines(list: List<TradeLine>) = JSONArray(list.map {
        JSONObject().put("card", SyncCodec.cardJson(it.card)).put("foil", it.foil).put("quantity", it.quantity)
    })

    private fun readLines(o: JSONObject, key: String) = o.objects(key).map {
        TradeLine(SyncCodec.cardFromJson(it.getJSONObject("card")), it.optBoolean("foil"), it.optInt("quantity"))
    }.filter { it.quantity > 0 }

    private fun JSONObject.objects(key: String): List<JSONObject> {
        val arr = optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }
}

private const val HEADER = 8
private const val CHUNK = 30_000

object Frames {
    private var nextId = 0

    fun split(text: String): List<ByteArray> {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray()) }
        val data = out.toByteArray()
        val id = nextId++
        val count = maxOf((data.size + CHUNK - 1) / CHUNK, 1)
        return (0 until count).map { i ->
            val start = i * CHUNK
            val end = minOf(start + CHUNK, data.size)
            ByteBuffer.allocate(HEADER + end - start)
                .putInt(id)
                .putShort(i.toShort())
                .putShort(count.toShort())
                .put(data, start, end - start)
                .array()
        }
    }

    class Joiner {
        private val parts = HashMap<Int, Array<ByteArray?>>()

        fun add(bytes: ByteArray): String? {
            if (bytes.size < HEADER) return null
            val buf = ByteBuffer.wrap(bytes)
            val id = buf.int
            val index = buf.short.toInt()
            val count = buf.short.toInt()
            if (count <= 0 || index !in 0 until count) return null
            val slots = parts.getOrPut(id) { arrayOfNulls(count) }
            if (slots.size != count) return null
            slots[index] = bytes.copyOfRange(HEADER, bytes.size)
            if (slots.any { it == null }) return null
            parts.remove(id)
            val all = ByteArrayOutputStream()
            slots.forEach { all.write(it!!) }
            return GZIPInputStream(ByteArrayInputStream(all.toByteArray())).use { it.readBytes().decodeToString() }
        }

        fun clear() = parts.clear()
    }
}
