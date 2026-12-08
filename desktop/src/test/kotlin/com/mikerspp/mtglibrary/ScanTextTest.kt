package com.mikerspp.mtglibrary

import com.mikerspp.mtglibrary.data.parseCollectorLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScanTextTest {
    @Test
    fun readsSetAndNumber() {
        val c = parseCollectorLine("0003 C\n2X2 • EN Some Artist".lines())!!
        assertEquals("2x2", c.set.lowercase())
        assertEquals("3", c.number.trimStart('0'))
    }

    @Test
    fun acceptsMisreadBullet() {
        val c = parseCollectorLine("0123/281 R\nDMU © EN Artist".lines())!!
        assertEquals("dmu", c.set.lowercase())
    }

    @Test
    fun ignoresNoise() {
        assertNull(parseCollectorLine("Some flavor text here".lines()))
    }
}
