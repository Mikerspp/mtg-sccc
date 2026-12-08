package com.mikerspp.mtglibrary.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import java.time.ZoneId
import java.util.NavigableMap

object PriceTrend {
    var enabled by mutableStateOf(true)
    var baselines by mutableStateOf<Map<String, PricePoint>>(emptyMap())
    var history: (String) -> Flow<List<PricePoint>> = { flowOf(emptyList()) }
    var onToggle: (Boolean) -> Unit = {}

    fun toggle() {
        enabled = !enabled
        onToggle(enabled)
    }

    fun of(card: CardEntity, foil: Boolean): Double? = trendPct(card, foil, baselines[card.id], Prices.main, today())
}

fun addedDay(addedAt: Long): String = Instant.ofEpochMilli(addedAt).atZone(ZoneId.systemDefault()).toLocalDate().toString()

fun baselineFor(points: NavigableMap<String, PricePoint>, addedDay: String): PricePoint? =
    (points.ceilingEntry(addedDay) ?: points.floorEntry(addedDay))?.value

fun trendPct(card: CardEntity, foil: Boolean, base: PricePoint?, money: Money, today: String): Double? {
    if (base == null || base.day >= today) return null
    val from = base.priceIn(money, foil)?.takeIf { it > 0.0 } ?: return null
    val to = card.priceIn(money, foil) ?: return null
    return (to - from) / from * 100
}
