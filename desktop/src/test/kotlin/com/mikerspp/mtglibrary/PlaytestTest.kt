package com.mikerspp.mtglibrary

import com.mikerspp.mtglibrary.data.BOARD_MAIN
import com.mikerspp.mtglibrary.data.BOARD_SIDE
import com.mikerspp.mtglibrary.data.DeckLine
import com.mikerspp.mtglibrary.data.DeckReport
import com.mikerspp.mtglibrary.data.FORMAT_COMMANDER
import com.mikerspp.mtglibrary.data.Game
import com.mikerspp.mtglibrary.data.Stage
import com.mikerspp.mtglibrary.data.Zone
import com.mikerspp.mtglibrary.data.copyAsToken
import com.mikerspp.mtglibrary.data.deckForPlaytest
import com.mikerspp.mtglibrary.data.draw
import com.mikerspp.mtglibrary.data.keep
import com.mikerspp.mtglibrary.data.lifeBy
import com.mikerspp.mtglibrary.data.mill
import com.mikerspp.mtglibrary.data.move
import com.mikerspp.mtglibrary.data.mulligan
import com.mikerspp.mtglibrary.data.newGame
import com.mikerspp.mtglibrary.data.nextTurn
import com.mikerspp.mtglibrary.data.putOnBottom
import com.mikerspp.mtglibrary.data.toggleTap
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaytestTest {
    private val deck = (1..40).map { card(it) }
    private fun game(commander: Boolean = false) = newGame(deck, emptyList(), commander, Random(1))
    private fun total(g: Game) = Zone.entries.sumOf { g.cards(it).size }

    @Test
    fun opensWithSeven() {
        val g = game()
        assertEquals(7, g.cards(Zone.HAND).size)
        assertEquals(33, g.cards(Zone.LIBRARY).size)
        assertEquals(Stage.MULLIGAN, g.stage)
        assertEquals(20, g.life)
    }

    @Test
    fun londonMulliganPutsCardsOnBottom() {
        val g = game().mulligan(Random(2)).mulligan(Random(3))
        assertEquals(7, g.cards(Zone.HAND).size)
        assertEquals(2, g.mulligans)
        val k = g.keep()
        assertEquals(Stage.BOTTOM, k.stage)
        assertEquals(2, k.bottomLeft)
        val first = k.cards(Zone.HAND)[0]
        val done = k.putOnBottom(first.uid).let { it.putOnBottom(it.cards(Zone.HAND)[0].uid) }
        assertEquals(Stage.PLAY, done.stage)
        assertEquals(5, done.cards(Zone.HAND).size)
        assertEquals(first.uid, done.cards(Zone.LIBRARY)[done.cards(Zone.LIBRARY).size - 2].uid)
        assertEquals(40, total(done))
    }

    @Test
    fun commanderFirstMulliganIsFree() {
        val g = game(commander = true)
        assertEquals(40, g.life)
        val k = g.mulligan(Random(2)).keep()
        assertEquals(Stage.PLAY, k.stage)
        assertEquals(7, k.cards(Zone.HAND).size)
    }

    @Test
    fun nextTurnUntapsAndDraws() {
        var g = game().keep()
        val pc = g.cards(Zone.HAND)[0]
        g = g.move(pc.uid, Zone.BATTLEFIELD).toggleTap(pc.uid)
        assertTrue(g.find(pc.uid)!!.tapped)
        g = g.nextTurn()
        assertEquals(2, g.turn)
        assertEquals(7, g.cards(Zone.HAND).size)
        assertTrue(!g.find(pc.uid)!!.tapped)
    }

    @Test
    fun tokensVanishOffTheBattlefield() {
        var g = game().keep()
        val pc = g.cards(Zone.HAND)[0]
        g = g.move(pc.uid, Zone.BATTLEFIELD).copyAsToken(pc.uid)
        val token = g.cards(Zone.BATTLEFIELD).first { it.token }
        g = g.move(token.uid, Zone.GRAVEYARD)
        assertNull(g.find(token.uid))
        assertEquals(1, g.cards(Zone.BATTLEFIELD).size)
    }

    @Test
    fun movesToTopOrBottomOfLibrary() {
        var g = game().keep()
        val a = g.cards(Zone.HAND)[0]
        val b = g.cards(Zone.HAND)[1]
        g = g.move(a.uid, Zone.LIBRARY).move(b.uid, Zone.LIBRARY, bottom = true)
        assertEquals(a.uid, g.cards(Zone.LIBRARY).first().uid)
        assertEquals(b.uid, g.cards(Zone.LIBRARY).last().uid)
    }

    @Test
    fun emptyLibrarySaysSo() {
        val g = game().keep().mill(100)
        assertEquals(0, g.cards(Zone.LIBRARY).size)
        assertNotNull(g.draw().note)
    }

    @Test
    fun commanderGoesToCommandZone() {
        val cmd = card(99, type = "Legendary Creature — Elf")
        val lines = listOf(
            DeckLine(cmd, 1, 1),
            DeckLine(card(1), 3, 3),
            DeckLine(card(2), 2, 2, board = BOARD_SIDE),
        )
        val (library, commanders) = deckForPlaytest(DeckReport(lines, FORMAT_COMMANDER, cmd.oracleId, null))
        assertEquals(listOf(cmd), commanders)
        assertEquals(3, library.size)
        assertTrue(library.all { it.oracleId == "or1" })
        val g = newGame(library, commanders, true, Random(0))
        assertEquals(1, g.cards(Zone.COMMAND).size)
        assertEquals(BOARD_MAIN, lines[0].board)
    }

    @Test
    fun tracksLandDrops() {
        val lands = (1..20).map { card(it, type = "Basic Land — Forest") }
        var g = newGame(lands, emptyList(), false, Random(1)).keep()
        val hand = g.cards(Zone.HAND)
        g = g.move(hand[0].uid, Zone.BATTLEFIELD)
        assertEquals(1, g.landsThisTurn)
        assertNull(g.note)
        g = g.move(hand[1].uid, Zone.BATTLEFIELD)
        assertEquals(2, g.landsThisTurn)
        assertNotNull(g.note)
        assertEquals(0, g.nextTurn().landsThisTurn)
    }

    @Test
    fun logsByTurn() {
        var g = game().keep()
        val pc = g.cards(Zone.HAND).first()
        g = g.move(pc.uid, Zone.BATTLEFIELD).nextTurn()
        assertEquals(listOf(0, 1, 2), g.log.map { it.turn })
        assertEquals("Played ${pc.card.name}", g.log[1].text)
        assertTrue(g.log[2].text.startsWith("Drew "))
    }

    @Test
    fun mergesLifeChanges() {
        var g = game().keep().lifeBy(-1).lifeBy(-2)
        assertEquals("Life 20 → 17", g.log.last().text)
        assertEquals(2, g.log.size)
        g = g.lifeBy(3)
        assertEquals(1, g.log.size)
    }
}
