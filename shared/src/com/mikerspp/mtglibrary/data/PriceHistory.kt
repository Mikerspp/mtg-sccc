package com.mikerspp.mtglibrary.data

import java.time.LocalDate
import java.util.NavigableMap

data class PricePoint(
    val cardId: String,
    val day: String,
    val eur: Double?,
    val eurFoil: Double?,
    val usd: Double?,
    val usdFoil: Double?,
    val at: Long,
)

data class DayValue(val day: String, val value: Double)

fun today(): String = LocalDate.now().toString()

fun CardEntity.pricePoint(day: String, at: Long) = PricePoint(id, day, priceEur, priceEurFoil, priceUsd, priceUsdFoil, at)

fun PricePoint.priceIn(money: Money, foil: Boolean = false): Double? = when (money) {
    Money.EUR -> if (foil) eurFoil ?: eur else eur
    Money.USD -> if (foil) usdFoil ?: usd else usd
}

fun cardSeries(points: List<PricePoint>, money: Money, foil: Boolean): List<DayValue> =
    points.sortedBy { it.day }.mapNotNull { p ->
        val v = if (foil) (if (money == Money.EUR) p.eurFoil else p.usdFoil) else p.priceIn(money)
        v?.let { DayValue(p.day, it) }
    }

fun valueSeries(perDay: List<DayValue>, firsts: List<DayValue>, untracked: Double): List<DayValue> {
    val sortedFirsts = firsts.sortedBy { it.day }
    var later = sortedFirsts.sumOf { it.value }
    var i = 0
    return perDay.sortedBy { it.day }.map { d ->
        while (i < sortedFirsts.size && sortedFirsts[i].day <= d.day) {
            later -= sortedFirsts[i].value
            i++
        }
        DayValue(d.day, d.value + later + untracked)
    }
}

fun libraryHistory(
    owned: List<OwnedCard>,
    days: List<String>,
    history: (String) -> NavigableMap<String, PricePoint>?,
    money: Money,
): List<DayValue> {
    val tracked = owned.mapNotNull { o -> history(o.card.id)?.takeIf { it.isNotEmpty() }?.let { o to it } }
    val untracked = owned.filter { o -> tracked.none { it.first === o } }.sumOf { it.valueIn(money) }
    return days.sorted().map { day ->
        val total = tracked.sumOf { (o, h) ->
            val p = (h.floorEntry(day) ?: h.firstEntry()).value
            o.quantity * (p.priceIn(money) ?: 0.0) + o.foilQuantity * (p.priceIn(money, foil = true) ?: 0.0)
        }
        DayValue(day, total + untracked)
    }
}
