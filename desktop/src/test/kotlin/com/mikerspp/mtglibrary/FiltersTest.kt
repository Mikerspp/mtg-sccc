package com.mikerspp.mtglibrary

import com.mikerspp.mtglibrary.data.Filters
import com.mikerspp.mtglibrary.data.Sort
import com.mikerspp.mtglibrary.data.applyFilters
import com.mikerspp.mtglibrary.data.matchesColors
import com.mikerspp.mtglibrary.data.ptValue
import kotlin.test.Test
import kotlin.test.assertEquals

class FiltersTest {
    private val elf = card(1, "Llanowar Elves", power = "1", toughness = "1", text = "{T}: Add {G}.")
    private val giant = card(2, "Big Giant", type = "Creature — Giant", colors = "R", power = "7", toughness = "7", text = "Trample")
    private val star = card(3, "Tarmogoyf", power = "*", toughness = "1+*")
    private val bolt = card(4, "Lightning Bolt", type = "Instant", colors = "R", text = "Lightning Bolt deals 3 damage to any target.")
    private val all = listOf(elf, giant, star, bolt).map { owned(it) }

    private fun names(f: Filters) = applyFilters(all, f).map { it.card.name }

    @Test
    fun searchUsesNameOnlyByDefault() {
        assertEquals(emptyList(), names(Filters(query = "trample")))
        assertEquals(listOf("Big Giant"), names(Filters(query = "trample", rulesText = true)))
        assertEquals(listOf("Lightning Bolt"), names(Filters(query = "damage", rulesText = true)))
        assertEquals(listOf("Llanowar Elves"), names(Filters(query = "llanowar")))
    }

    @Test
    fun ptValues() {
        assertEquals(1, ptValue("1"))
        assertEquals(0, ptValue("*"))
        assertEquals(1, ptValue("1+*"))
        assertEquals(-1, ptValue("-1"))
        assertEquals(null, ptValue(""))
        assertEquals(null, ptValue(null))
    }

    @Test
    fun powerAndToughnessFilters() {
        assertEquals(listOf("Llanowar Elves"), names(Filters(power = 1)))
        assertEquals(listOf("Big Giant"), names(Filters(power = 7)))
        assertEquals(listOf("Tarmogoyf"), names(Filters(power = 0)))
        assertEquals(listOf("Llanowar Elves", "Tarmogoyf"), names(Filters(toughness = 1)))
    }

    @Test
    fun powerSortPutsBiggestFirstAndNonCreaturesLast() {
        assertEquals(listOf("Big Giant", "Llanowar Elves", "Tarmogoyf", "Lightning Bolt"), names(Filters(sort = Sort.POWER)))
    }

    @Test
    fun clearKeepsRulesTextChoice() {
        val f = Filters(query = "x", rulesText = true, power = 2).cleared()
        assertEquals(true, f.rulesText)
        assertEquals(null, f.power)
        assertEquals(0, f.activeCount)
    }

    @Test
    fun colorsMatchWithinSelection() {
        assertEquals(true, matchesColors("G", setOf('G', 'R')))
        assertEquals(false, matchesColors("GR", setOf('G')))
        assertEquals(true, matchesColors("", setOf('C')))
        assertEquals(true, matchesColors("WU", emptySet()))
    }
}
