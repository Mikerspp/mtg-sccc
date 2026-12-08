package com.mikerspp.mtglibrary

import com.mikerspp.mtglibrary.data.Kinds
import com.mikerspp.mtglibrary.data.SyncCodec
import com.mikerspp.mtglibrary.data.SyncEntry
import com.mikerspp.mtglibrary.data.SyncFriendLib
import com.mikerspp.mtglibrary.data.SyncState
import com.mikerspp.mtglibrary.data.Tombstone
import com.mikerspp.mtglibrary.data.mergeStates
import com.mikerspp.mtglibrary.data.parseCard
import com.mikerspp.mtglibrary.data.parseFriendCards
import com.mikerspp.mtglibrary.desktop.FriendStore
import org.json.JSONArray
import org.json.JSONObject
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SyncTest {
    @Test
    fun cardRoundTripKeepsPowerAndToughness() {
        val c = card(1, power = "2", toughness = "3")
        assertEquals(c, SyncCodec.cardFromJson(SyncCodec.cardJson(c)))
    }

    @Test
    fun oldCardJsonHasUnknownPower() {
        val o = SyncCodec.cardJson(card(1))
        o.remove("power")
        o.remove("toughness")
        assertNull(SyncCodec.cardFromJson(o).power)
    }

    @Test
    fun friendLibsRoundTrip() {
        val libJson = JSONObject().put(
            "cards",
            JSONArray().put(JSONObject().put("card", SyncCodec.cardJson(card(5))).put("normal", 2).put("foil", 1)),
        ).toString()
        val s = SyncState(friendLibs = listOf(SyncFriendLib("f1", "Ana", 10, libJson)), friendIds = listOf("f1"))
        val back = SyncCodec.decode(SyncCodec.encode(s))
        assertEquals(s.friendLibs, back.friendLibs)
        assertEquals(listOf("f1"), back.friendIds)
        assertNull(SyncCodec.decode(SyncCodec.encode(SyncState())).friendIds)
        val cards = parseFriendCards(back.friendLibs[0].json)
        assertEquals("Card 5", cards[0].card.name)
        assertEquals(2, cards[0].normal)
        assertEquals(1, cards[0].foil)
    }

    @Test
    fun newestEntryWinsAndTombstonesDelete() {
        val a = SyncState(entries = listOf(SyncEntry("c1", 1, 0, false, 0, 10), SyncEntry("c2", 1, 0, false, 0, 10)))
        val b = SyncState(
            entries = listOf(SyncEntry("c1", 4, 0, false, 0, 20)),
            tombstones = listOf(Tombstone(Kinds.ENTRY, "c2", 15)),
        )
        val m = mergeStates(a, b)
        assertEquals(listOf("c1" to 4), m.entries.map { it.cardId to it.quantity })
    }

    @Test
    fun friendStoreDropsRemovedFriendsOfThatPhoneOnly() {
        val dir = Files.createTempDirectory("friends").toFile()
        val store = FriendStore(dir)
        store.merge("phoneA", listOf(SyncFriendLib("f1", "Ana", 1, "{}"), SyncFriendLib("f2", "Bo", 1, "{}")), listOf("f1", "f2"))
        store.merge("phoneB", listOf(SyncFriendLib("f3", "Cy", 1, "{}")), listOf("f3"))
        store.merge("phoneA", emptyList(), listOf("f1"))
        assertEquals(setOf("f1", "f3"), store.libs.value.keys)
        store.merge("phoneA", listOf(SyncFriendLib("f1", "Ana", 0, "old")), null)
        assertEquals("{}", store.libs.value["f1"]?.json)
        assertEquals(setOf("f1", "f3"), FriendStore(dir).libs.value.keys)
    }

    @Test
    fun scryfallPowerFromFrontFace() {
        val dfc = JSONObject()
            .put("id", "x").put("name", "Front // Back")
            .put("card_faces", JSONArray().put(JSONObject().put("power", "3").put("toughness", "2")).put(JSONObject()))
        val c = parseCard(dfc)
        assertEquals("3", c.power)
        assertEquals("2", c.toughness)
        val spell = parseCard(JSONObject().put("id", "y").put("name", "Spell"))
        assertEquals("", spell.power)
    }
}
