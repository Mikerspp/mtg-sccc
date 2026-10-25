package com.mikerspp.mtglibrary.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.Kinds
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

data class Lib(
    val cards: Map<String, CardEntity> = emptyMap(),
    val entries: Map<String, SyncEntry> = emptyMap(),
    val decks: Map<String, SyncDeck> = emptyMap(),
    val deckCards: Map<String, SyncDeckCard> = emptyMap(),
    val tombstones: Map<String, Tombstone> = emptyMap(),
) {
    fun toState() = SyncState(
        cards.values.toList(),
        entries.values.toList(),
        decks.values.toList(),
        deckCards.values.toList(),
        tombstones.values.toList(),
    )

    fun putCard(card: CardEntity) = copy(cards = cards + (card.id to card))

    fun putCards(list: List<CardEntity>) = copy(cards = cards + list.associateBy { it.id })

    fun putEntry(e: SyncEntry) = copy(
        entries = entries + (e.cardId to e),
        tombstones = tombstones - stoneKey(Kinds.ENTRY, e.cardId),
    )

    fun dropEntry(cardId: String, now: Long) = if (cardId !in entries) this else copy(
        entries = entries - cardId,
        tombstones = tombstones + (stoneKey(Kinds.ENTRY, cardId) to Tombstone(Kinds.ENTRY, cardId, now)),
    )

    fun putDeck(d: SyncDeck) = copy(
        decks = decks + (d.uid to d),
        tombstones = tombstones - stoneKey(Kinds.DECK, d.uid),
    )

    fun dropDeck(uid: String, now: Long) = copy(
        decks = decks - uid,
        deckCards = deckCards.filterValues { it.deckUid != uid },
        tombstones = tombstones + (stoneKey(Kinds.DECK, uid) to Tombstone(Kinds.DECK, uid, now)),
    )

    fun putDeckCard(dc: SyncDeckCard) = copy(
        deckCards = deckCards + (dc.key to dc),
        tombstones = tombstones - stoneKey(Kinds.DECK_CARD, dc.key),
    )

    fun dropDeckCard(key: String, now: Long) = if (key !in deckCards) this else copy(
        deckCards = deckCards - key,
        tombstones = tombstones + (stoneKey(Kinds.DECK_CARD, key) to Tombstone(Kinds.DECK_CARD, key, now)),
    )
}

fun SyncState.toLib() = Lib(
    cards = cards.associateBy { it.id },
    entries = entries.associateBy { it.cardId },
    decks = decks.associateBy { it.uid },
    deckCards = deckCards.associateBy { it.key },
    tombstones = tombstones.associateBy { stoneKey(it.kind, it.key) },
)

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
            .put("devices", JSONArray(devices.values.map {
                JSONObject().put("token", it.token).put("name", it.name).put("pairedAt", it.pairedAt).put("lastSync", it.lastSync)
            }))
        writeAtomically(file, o.toString(2))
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
