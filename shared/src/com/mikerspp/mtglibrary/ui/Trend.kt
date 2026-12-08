package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.PriceTrend
import com.mikerspp.mtglibrary.data.Prices
import com.mikerspp.mtglibrary.data.format
import com.mikerspp.mtglibrary.data.priceIn
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

val LocalShowTrend = compositionLocalOf { false }

private val UP = Color(0xFF43A047)
private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy")

fun trendText(pct: Double): String {
    val n = abs(pct)
    val num = if (n < 10) "%.1f".format(n) else "%.0f".format(n)
    return when {
        n < 0.05 -> "• 0%"
        pct > 0 -> "▲ $num%"
        else -> "▼ $num%"
    }
}

@Composable
fun trendColor(pct: Double): Color = when {
    abs(pct) < 0.05 -> MaterialTheme.colorScheme.onSurfaceVariant
    pct > 0 -> UP
    else -> MaterialTheme.colorScheme.error
}

@Composable
fun cardTrend(card: CardEntity, foilOnly: Boolean): Double? {
    if (!LocalShowTrend.current || !PriceTrend.enabled) return null
    return PriceTrend.of(card, foilOnly)
}

@Composable
fun TrendMark(pct: Double, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Text(
        trendText(pct),
        modifier
            .clip(RoundedCornerShape(6.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = trendColor(pct),
    )
}

@Composable
fun InlineHistory(card: CardEntity, modifier: Modifier = Modifier) {
    val flow = remember(card.id) { PriceTrend.history(card.id) }
    val points by flow.collectAsState(emptyList())
    PriceHistory("Price history", cardChartSeries(points, Prices.main), Prices.main, modifier)
}

@Composable
fun TrendSince(card: CardEntity, foilOnly: Boolean) {
    if (!PriceTrend.enabled) return
    val base = PriceTrend.baselines[card.id] ?: return
    val pct = PriceTrend.of(card, foilOnly) ?: return
    val from = base.priceIn(Prices.main, foilOnly)
    Text(
        "Since added (${LocalDate.parse(base.day).format(DATE)}): ${trendText(pct)} · ${format(from)} → ${format(card.priceIn(Prices.main, foilOnly))}",
        style = MaterialTheme.typography.bodyMedium,
        color = trendColor(pct),
    )
}
