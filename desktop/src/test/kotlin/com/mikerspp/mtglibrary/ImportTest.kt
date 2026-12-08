package com.mikerspp.mtglibrary

import com.mikerspp.mtglibrary.data.BOARD_SIDE
import com.mikerspp.mtglibrary.data.parseDecklist
import com.mikerspp.mtglibrary.data.parseImport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ImportTest {
    @Test
    fun decklistWithSectionsSetsAndFoils() {
        val deck = parseDecklist(
            """
            Commander
            1 Atraxa, Praetors' Voice (2X2) 190
            Deck
            1 Sol Ring (C21) 263 *F*
            4 Forest
            Sideboard
            2 Negate
            """.trimIndent()
        )
        val lines = deck.lines
        assertEquals(4, lines.size)
        assertTrue(lines[0].commander)
        assertEquals("Atraxa, Praetors' Voice", lines[0].name)
        assertEquals("c21", lines[1].set)
        assertEquals("263", lines[1].number)
        assertTrue(lines[1].foil)
        assertEquals(4, lines[2].quantity)
        assertEquals(BOARD_SIDE, lines[3].board)
    }

    @Test
    fun csvImportReadsColumnsAndFoil() {
        val rows = parseImport(
            listOf(
                "Name,Set,Collector Number,Quantity,Foil",
                "\"Lightning Bolt\",m10,146,3,",
                "Llanowar Elves,dom,168,1,foil",
                ",,,,",
            )
        )
        assertEquals(2, rows.size)
        assertEquals(3, rows[0].quantity)
        assertEquals("m10", rows[0].set)
        assertTrue(rows[1].foil)
    }
}
