package com.mikerspp.mtglibrary

import com.mikerspp.mtglibrary.data.Money
import com.mikerspp.mtglibrary.data.PricePoint
import com.mikerspp.mtglibrary.data.baselineFor
import com.mikerspp.mtglibrary.data.trendPct
import com.mikerspp.mtglibrary.ui.trendText
import java.util.TreeMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TrendTest {
    private fun point(day: String, eur: Double, foil: Double? = null) = PricePoint("id1", day, eur, foil, null, null, 0)

    @Test
    fun baselineIsFirstDayFromAdded() {
        val h = TreeMap(listOf("2026-01-01", "2026-02-01", "2026-03-01").associateWith { point(it, 1.0) })
        assertEquals("2026-02-01", baselineFor(h, "2026-01-15")!!.day)
        assertEquals("2026-01-01", baselineFor(h, "2025-12-01")!!.day)
        assertEquals("2026-03-01", baselineFor(h, "2026-04-01")!!.day)
    }

    @Test
    fun percentAgainstBaseline() {
        val c = card(1).copy(priceEur = 1.5, priceEurFoil = 3.0)
        assertEquals(50.0, trendPct(c, false, point("2026-01-01", 1.0), Money.EUR, "2026-02-01")!!, 0.001)
        assertEquals(-25.0, trendPct(c, true, point("2026-01-01", 1.0, 4.0), Money.EUR, "2026-02-01")!!, 0.001)
    }

    @Test
    fun noTrendOnFirstDayOrMissingPrice() {
        val c = card(1).copy(priceEur = 1.5)
        assertNull(trendPct(c, false, point("2026-02-01", 1.0), Money.EUR, "2026-02-01"))
        assertNull(trendPct(c, false, null, Money.EUR, "2026-02-01"))
        assertNull(trendPct(c.copy(priceEur = null), false, point("2026-01-01", 1.0), Money.EUR, "2026-02-01"))
    }

    @Test
    fun text() {
        assertEquals("▲ 2.5%", trendText(2.5))
        assertEquals("▼ 12%", trendText(-12.3))
        assertEquals("• 0%", trendText(0.0))
    }
}
