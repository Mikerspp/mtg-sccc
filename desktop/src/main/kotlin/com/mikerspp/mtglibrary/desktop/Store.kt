package com.mikerspp.mtglibrary.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.Kinds
import com.mikerspp.mtglibrary.data.Money
import com.mikerspp.mtglibrary.data.Prices
import com.mikerspp.mtglibrary.data.SyncBinder
import com.mikerspp.mtglibrary.data.SyncStaged
import com.mikerspp.mtglibrary.data.SyncTrade
import com.mikerspp.mtglibrary.data.SyncWant
import com.mikerspp.mtglibrary.data.tradeWins
import com.mikerspp.mtglibrary.data.SyncDeck
import com.mikerspp.mtglibrary.data.SyncDeckCard
import com.mikerspp.mtglibrary.data.SyncEntry
import com.mikerspp.mtglibrary.data.SyncState
import com.mikerspp.mtglibrary.data.Tombstone
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.InetAddress
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

fun appDir(): File {
    val base = System.getenv("APPDATA")?.let { File(it, "MTG Library") }
        ?: File(System.getProperty("user.home"), ".mtglibrary")
    base.mkdirs()
    return base
}

fun writeAtomically(file: File, text: String) {
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeText(text, Charsets.UTF_8)
    try {
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } catch (e: Exception) {
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

fun stoneKey(kind: String, key: String) = "$kind|$key"

private const val CARD = "card"
private const val TRADE = "trade"
private const val PRICE = "price"

data class Lib(
    val cards: Map<String, CardEntity> = emptyMap(),
    val entries: Map<String, SyncEntry> = emptyMap(),
    val decks: Map<String, SyncDeck> = emptyMap(),
    val deckCards: Map<String, SyncDeckCard> = emptyMap(),
    val tombstones: Map<String, Tombstone> = emptyMap(),
    val binder: Map<String, SyncBinder> = emptyMap(),
    val wants: Map<String, SyncWant> = emptyMap(),
    val trades: Map<String, SyncTrade> = emptyMap(),
    val staged: Map<String, SyncStaged> = emptyMap(),
    val seq: Map<String, Long> = emptyMap(),
    val maxSeq: Long = 0,
) {
    fun toState() = SyncState(
        cards.values.toList(),
        entries.values.toList(),
        decks.values.toList(),
        deckCards.values.toList(),
        tombstones.values.toList(),
        binder.values.toList(),
        wants.values.toList(),
        trades.values.toList(),
        staged.values.toList(),
    )

    private fun bump(keys: List<String>): Lib {
        if (keys.isEmpty()) return this
        var n = maxSeq
        val next = HashMap(seq)
        keys.forEach { next[it] = ++n }
        return copy(seq = next, maxSeq = n)
    }

    private fun bump(key: String) = bump(listOf(key))

    fun putCard(card: CardEntity) = copy(cards = cards + (card.id to card)).bump(stoneKey(CARD, card.id))

    fun putCards(list: List<CardEntity>) =
        copy(cards = cards + list.associateBy { it.id }).bump(list.map { stoneKey(CARD, it.id) })

    fun putEntry(e: SyncEntry): Lib {
        val key = stoneKey(Kinds.ENTRY, e.cardId)
        return copy(entries = entries + (e.cardId to e), tombstones = tombstones - key).bump(key)
    }

    fun dropEntry(cardId: String, at: Long): Lib {
        val key = stoneKey(Kinds.ENTRY, cardId)
        return copy(
            entries = entries - cardId,
            tombstones = tombstones + (key to Tombstone(Kinds.ENTRY, cardId, at)),
        ).bump(key)
    }

    fun putDeck(d: SyncDeck): Lib {
        val key = stoneKey(Kinds.DECK, d.uid)
        return copy(decks = decks + (d.uid to d), tombstones = tombstones - key).bump(key)
    }

    fun dropDeck(uid: String, at: Long): Lib {
        val key = stoneKey(Kinds.DECK, uid)
        return copy(
            decks = decks - uid,
            deckCards = deckCards.filterValues { it.deckUid != uid },
            tombstones = tombstones + (key to Tombstone(Kinds.DECK, uid, at)),
        ).bump(key)
    }

    fun putDeckCard(dc: SyncDeckCard): Lib {
        val key = stoneKey(Kinds.DECK_CARD, dc.key)
        return copy(deckCards = deckCards + (dc.key to dc), tombstones = tombstones - key).bump(key)
    }

    fun dropDeckCard(dcKey: String, at: Long): Lib {
        val key = stoneKey(Kinds.DECK_CARD, dcKey)
        return copy(
            deckCards = deckCards - dcKey,
            tombstones = tombstones + (key to Tombstone(Kinds.DECK_CARD, dcKey, at)),
        ).bump(key)
    }

    fun putBinder(b: SyncBinder): Lib {
        val key = stoneKey(Kinds.BINDER, b.cardId)
        return copy(binder = binder + (b.cardId to b), tombstones = tombstones - key).bump(key)
    }

    fun dropBinder(cardId: String, at: Long): Lib {
        val key = stoneKey(Kinds.BINDER, cardId)
        return copy(
            binder = binder - cardId,
            tombstones = tombstones + (key to Tombstone(Kinds.BINDER, cardId, at)),
        ).bump(key)
    }

    fun putWant(w: SyncWant): Lib {
        val key = stoneKey(Kinds.WANT, w.oracleId)
        return copy(wants = wants + (w.oracleId to w), tombstones = tombstones - key).bump(key)
    }

    fun dropWant(oracleId: String, at: Long): Lib {
        val key = stoneKey(Kinds.WANT, oracleId)
        return copy(
            wants = wants - oracleId,
            tombstones = tombstones + (key to Tombstone(Kinds.WANT, oracleId, at)),
        ).bump(key)
    }

    fun touchPrices(days: Collection<String>): Lib = bump(days.map { stoneKey(PRICE, it) })

    fun priceDaysSince(since: Long): List<String> =
        seq.filter { it.key.startsWith("$PRICE|") && it.value > since }.map { it.key.substringAfter("|") }

    fun putTrade(t: SyncTrade): Lib = copy(trades = trades + (t.id to t)).bump(stoneKey(TRADE, t.id))

    fun putStaged(b: SyncStaged): Lib {
        val key = stoneKey(Kinds.STAGED, b.id)
        return copy(staged = staged + (b.id to b), tombstones = tombstones - key).bump(key)
    }

    fun dropStaged(id: String, at: Long): Lib {
        val key = stoneKey(Kinds.STAGED, id)
        return copy(
            staged = staged - id,
            tombstones = tombstones + (key to Tombstone(Kinds.STAGED, id, at)),
        ).bump(key)
    }

    private fun stoneTime(kind: String, key: String) = tombstones[stoneKey(kind, key)]?.deletedAt ?: -1L

    fun mergeDelta(remote: SyncState): Lib {
        var l = this
        remote.cards.forEach { c ->
            val cur = l.cards[c.id]
            if (cur == null || c.updatedAt > cur.updatedAt) l = l.putCard(c)
        }
        remote.decks.forEach { d ->
            val cur = maxOf(l.decks[d.uid]?.updatedAt ?: -1L, l.stoneTime(Kinds.DECK, d.uid))
            if (d.updatedAt > cur) l = l.putDeck(d)
        }
        remote.entries.forEach { e ->
            val cur = maxOf(l.entries[e.cardId]?.updatedAt ?: -1L, l.stoneTime(Kinds.ENTRY, e.cardId))
            if (e.updatedAt > cur) l = l.putEntry(e)
        }
        remote.deckCards.forEach { dc ->
            if (dc.deckUid !in l.decks) return@forEach
            val cur = maxOf(l.deckCards[dc.key]?.updatedAt ?: -1L, l.stoneTime(Kinds.DECK_CARD, dc.key))
            if (dc.updatedAt > cur) l = l.putDeckCard(dc)
        }
        remote.binder.forEach { b ->
            val cur = maxOf(l.binder[b.cardId]?.updatedAt ?: -1L, l.stoneTime(Kinds.BINDER, b.cardId))
            if (b.updatedAt > cur) l = l.putBinder(b)
        }
        remote.wants.forEach { w ->
            val cur = maxOf(l.wants[w.oracleId]?.updatedAt ?: -1L, l.stoneTime(Kinds.WANT, w.oracleId))
            if (w.updatedAt > cur) l = l.putWant(w)
        }
        remote.trades.forEach { t ->
            val cur = l.trades[t.id]
            if (tradeWins(t, cur)) l = l.putTrade(if (cur != null && t.lines.isEmpty()) t.copy(lines = cur.lines) else t)
        }
        remote.staged.forEach { b ->
            val cur = maxOf(l.staged[b.id]?.updatedAt ?: -1L, l.stoneTime(Kinds.STAGED, b.id))
            if (b.updatedAt > cur) l = l.putStaged(b)
        }
        remote.tombstones.forEach { t ->
            if (t.deletedAt <= l.stoneTime(t.kind, t.key)) return@forEach
            val live = when (t.kind) {
                Kinds.ENTRY -> l.entries[t.key]?.updatedAt
                Kinds.DECK -> l.decks[t.key]?.updatedAt
                Kinds.DECK_CARD -> l.deckCards[t.key]?.updatedAt
                Kinds.BINDER -> l.binder[t.key]?.updatedAt
                Kinds.WANT -> l.wants[t.key]?.updatedAt
                Kinds.STAGED -> l.staged[t.key]?.updatedAt
                else -> return@forEach
            }
            if (live == null || t.deletedAt >= live) {
                l = when (t.kind) {
                    Kinds.ENTRY -> l.dropEntry(t.key, t.deletedAt)
                    Kinds.DECK -> l.dropDeck(t.key, t.deletedAt)
                    Kinds.BINDER -> l.dropBinder(t.key, t.deletedAt)
                    Kinds.WANT -> l.dropWant(t.key, t.deletedAt)
                    Kinds.STAGED -> l.dropStaged(t.key, t.deletedAt)
                    else -> l.dropDeckCard(t.key, t.deletedAt)
                }
            }
        }
        return l
    }

    fun deltaSince(since: Long): SyncState {
        fun fresh(key: String) = (seq[key] ?: 0L) > since
        val es = entries.values.filter { fresh(stoneKey(Kinds.ENTRY, it.cardId)) }
        val dcs = deckCards.values.filter { fresh(stoneKey(Kinds.DECK_CARD, it.key)) }
        val ds = (decks.values.filter { fresh(stoneKey(Kinds.DECK, it.uid)) } + dcs.mapNotNull { decks[it.deckUid] })
            .distinctBy { it.uid }
        val stones = tombstones.values.filter { fresh(stoneKey(it.kind, it.key)) }
        val bs = binder.values.filter { fresh(stoneKey(Kinds.BINDER, it.cardId)) }
        val ws = wants.values.filter { fresh(stoneKey(Kinds.WANT, it.oracleId)) }
        val ts = trades.values.filter { fresh(stoneKey(TRADE, it.id)) }
        val ss = staged.values.filter { fresh(stoneKey(Kinds.STAGED, it.id)) }
        val ids = es.map { it.cardId } + dcs.map { it.cardId } + bs.map { it.cardId } + ws.map { it.cardId } +
            ts.flatMap { t -> t.lines.map { it.cardId } } + ss.flatMap { b -> b.cards.map { it.cardId } }
        val cs = (cards.values.filter { fresh(stoneKey(CARD, it.id)) } + ids.mapNotNull { cards[it] }).distinctBy { it.id }
        return SyncState(cs, es, ds, dcs, stones, bs, ws, ts, ss)
    }

    fun seqJson(): String = JSONObject()
        .put("maxSeq", maxSeq)
        .put("seq", JSONObject(seq))
        .toString()
}

fun SyncState.toLib(seqText: String?): Lib {
    val base = Lib(
        cards = cards.associateBy { it.id },
        entries = entries.associateBy { it.cardId },
        decks = decks.associateBy { it.uid },
        deckCards = deckCards.associateBy { it.key },
        tombstones = tombstones.associateBy { stoneKey(it.kind, it.key) },
        binder = binder.associateBy { it.cardId },
        wants = wants.associateBy { it.oracleId },
        trades = trades.associateBy { it.id },
        staged = staged.associateBy { it.id },
    )
    val parsed = seqText?.let { runCatching { JSONObject(it) }.getOrNull() }
    if (parsed != null) {
        val map = parsed.optJSONObject("seq") ?: JSONObject()
        return base.copy(
            seq = map.keySet().associateWith { map.optLong(it) },
            maxSeq = parsed.optLong("maxSeq"),
        )
    }
    val keys = base.cards.keys.map { stoneKey(CARD, it) } +
        base.entries.keys.map { stoneKey(Kinds.ENTRY, it) } +
        base.decks.keys.map { stoneKey(Kinds.DECK, it) } +
        base.deckCards.keys.map { stoneKey(Kinds.DECK_CARD, it) } +
        base.binder.keys.map { stoneKey(Kinds.BINDER, it) } +
        base.wants.keys.map { stoneKey(Kinds.WANT, it) } +
        base.trades.keys.map { stoneKey(TRADE, it) } +
        base.staged.keys.map { stoneKey(Kinds.STAGED, it) } +
        base.tombstones.keys
    return base.copy(seq = keys.associateWith { 1L }, maxSeq = 1L)
}

enum class ThemeChoice(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark"),
    BLACK("Black (AMOLED)"),
}

data class PairedDevice(val token: String, val name: String, val pairedAt: Long, val lastSync: Long)

class Settings(private val file: File) {
    var pcId: String = UUID.randomUUID().toString()
        private set
    val pcName: String = System.getenv("COMPUTERNAME")
        ?: runCatching { InetAddress.getLocalHost().hostName }.getOrNull()
        ?: "PC"
    var theme by mutableStateOf(ThemeChoice.SYSTEM)
        private set
    val devices = mutableStateMapOf<String, PairedDevice>()

    init {
        if (file.exists()) {
            runCatching {
                val o = JSONObject(file.readText(Charsets.UTF_8))
                pcId = o.optString("pcId", pcId)
                theme = ThemeChoice.entries.firstOrNull { it.name == o.optString("theme") } ?: ThemeChoice.SYSTEM
                Prices.set(Prices.parse(o.optString("currency")))
                val arr = o.optJSONArray("devices") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val d = arr.getJSONObject(i)
                    val device = PairedDevice(d.getString("token"), d.optString("name"), d.optLong("pairedAt"), d.optLong("lastSync"))
                    devices[device.token] = device
                }
            }
        }
        save()
    }

    @Synchronized
    fun save() {
        val o = JSONObject()
            .put("pcId", pcId)
            .put("theme", theme.name)
            .put("currency", Prices.main.name)
            .put("devices", JSONArray(devices.values.map {
                JSONObject().put("token", it.token).put("name", it.name).put("pairedAt", it.pairedAt).put("lastSync", it.lastSync)
            }))
        writeAtomically(file, o.toString(2))
    }

    fun updateCurrency(value: Money) {
        Prices.set(value)
        save()
    }

    fun updateTheme(value: ThemeChoice) {
        theme = value
        save()
    }

    fun addDevice(token: String, name: String) {
        devices[token] = PairedDevice(token, name, System.currentTimeMillis(), 0L)
        save()
    }

    fun touch(token: String) {
        devices[token]?.let { devices[token] = it.copy(lastSync = System.currentTimeMillis()) }
        save()
    }

    fun removeDevice(token: String) {
        devices.remove(token)
        save()
    }
}
