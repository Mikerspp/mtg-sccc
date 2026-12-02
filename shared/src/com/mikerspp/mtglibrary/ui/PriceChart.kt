@file:OptIn(ExperimentalLayoutApi::class)

package com.mikerspp.mtglibrary.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.mikerspp.mtglibrary.data.DayValue
import com.mikerspp.mtglibrary.data.Money
import com.mikerspp.mtglibrary.data.PricePoint
import com.mikerspp.mtglibrary.data.cardSeries
import com.mikerspp.mtglibrary.data.format
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

data class ChartSeries(val label: String, val points: List<DayValue>)

enum class ChartRange(val label: String, val days: Long?) {
    MONTH("1M", 30),
    QUARTER("3M", 90),
    YEAR("1Y", 365),
    ALL("All", null),
}

private val SERIES_LIGHT = listOf(Color(0xFF257DE0), Color(0xFFF47230))
private val SERIES_DARK = listOf(Color(0xFF338CED), Color(0xFFE76624))
private val SHORT_DATE = DateTimeFormatter.ofPattern("d MMM")
private val LONG_DATE = DateTimeFormatter.ofPattern("d MMM yyyy")

private fun epoch(day: String) = LocalDate.parse(day).toEpochDay()

private fun valueAt(points: List<DayValue>, day: Long): DayValue? =
    points.lastOrNull { epoch(it.day) <= day } ?: points.firstOrNull()

@Composable
fun PriceHistory(title: String, series: List<ChartSeries>, money: Money, modifier: Modifier = Modifier) {
    var range by remember { mutableStateOf(ChartRange.QUARTER) }
    val all = series.filter { it.points.isNotEmpty() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        val days = all.flatMap { s -> s.points.map { it.day } }.distinct()
        if (days.size < 2) {
            Text(
                "Prices are saved once a day. The graph shows from the second day.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChartRange.entries.forEach { r ->
                FilterChip(selected = range == r, onClick = { range = r }, label = { Text(r.label) })
            }
        }
        val last = days.maxOf { epoch(it) }
        val from = range.days?.let { last - it }
        val visible = all.map { s -> s.copy(points = s.points.filter { from == null || epoch(it.day) >= from }.sortedBy { it.day }) }
            .filter { it.points.isNotEmpty() }
        val main = visible.firstOrNull()
        if (main == null || visible.sumOf { it.points.size } < 2) {
            Text("No prices in this range.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        val start = main.points.first()
        val end = main.points.last()
        val change = end.value - start.value
        Text(format(end.value, money), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            buildString {
                if (visible.size > 1) append("${main.label} · ")
                append(if (change >= 0) "▲ +" else "▼ −")
                append(format(abs(change), money))
                if (start.value > 0) append(" (%+.1f%%)".format(change / start.value * 100))
                append(" since ")
                append(LocalDate.parse(start.day).format(LONG_DATE))
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        val colors = if (dark) SERIES_DARK else SERIES_LIGHT
        if (visible.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                visible.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(width = 16.dp, height = 8.dp)) {
                            drawLine(colors[i % colors.size], Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), StrokeCap.Round)
                        }
                        Text(s.label, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
        Chart(visible, colors, money)
    }
}

@Composable
private fun Chart(series: List<ChartSeries>, colors: List<Color>, money: Money) {
    val measurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val tipStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surface
    val tipBack = MaterialTheme.colorScheme.surfaceContainerHighest
    val crosshair = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    var touchX by remember { mutableStateOf<Float?>(null) }
    var hoverX by remember { mutableStateOf<Float?>(null) }

    val values = series.flatMap { s -> s.points.map { it.value } }
    var lo = values.min()
    var hi = values.max()
    val pad = if (hi > lo) (hi - lo) * 0.1 else maxOf(hi * 0.05, 0.01)
    lo = maxOf(lo - pad, 0.0)
    hi += pad
    val dayLo = series.minOf { s -> epoch(s.points.first().day) }
    val dayHi = series.maxOf { s -> epoch(s.points.last().day) }
    val main = series.first()
    val description = "${main.label}: ${format(main.points.first().value, money)} on ${main.points.first().day}, " +
        "${format(main.points.last().value, money)} on ${main.points.last().day}"

    Box(
        Modifier
            .fillMaxWidth()
            .height(200.dp)
            .semantics { contentDescription = description }
            .pointerInput(series) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        when (e.type) {
                            PointerEventType.Move -> if (e.changes.none { it.pressed }) hoverX = e.changes.firstOrNull()?.position?.x
                            PointerEventType.Exit -> hoverX = null
                        }
                    }
                }
            }
            .pointerInput(series) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    touchX = down.position.x
                    var dx = 0f
                    var dy = 0f
                    var tracking = true
                    while (true) {
                        val event = awaitPointerEvent()
                        val c = event.changes.firstOrNull() ?: break
                        if (!c.pressed) break
                        dx += abs(c.position.x - c.previousPosition.x)
                        dy += abs(c.position.y - c.previousPosition.y)
                        if (tracking && dy > viewConfiguration.touchSlop && dy > dx) {
                            tracking = false
                            touchX = null
                        }
                        if (tracking) {
                            touchX = c.position.x
                            c.consume()
                        }
                    }
                    touchX = null
                }
            },
    ) {
        Canvas(Modifier.fillMaxWidth().height(200.dp)) {
            val hiText = measurer.measure(format(hi, money), axisStyle)
            val loText = measurer.measure(format(lo, money), axisStyle)
            val left = maxOf(hiText.size.width, loText.size.width) + 8.dp.toPx()
            val bottomBand = axisStyle.fontSize.toPx() * 1.6f + 6.dp.toPx()
            val top = 4.dp.toPx()
            val plotW = size.width - left
            val plotH = size.height - top - bottomBand
            val hair = 1.dp.toPx()

            fun x(day: Long) = if (dayHi == dayLo) left + plotW / 2 else left + plotW * (day - dayLo).toFloat() / (dayHi - dayLo)
            fun y(v: Double) = top + plotH * (1f - ((v - lo) / (hi - lo)).toFloat())

            listOf(hi, (hi + lo) / 2, lo).forEach { v -> drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), hair) }
            drawText(hiText, topLeft = Offset(0f, y(hi) - hiText.size.height / 2f))
            drawText(loText, topLeft = Offset(0f, y(lo) - loText.size.height / 2f))
            val first = measurer.measure(LocalDate.ofEpochDay(dayLo).format(SHORT_DATE), axisStyle)
            val lastLabel = measurer.measure(LocalDate.ofEpochDay(dayHi).format(SHORT_DATE), axisStyle)
            val labelY = size.height - first.size.height.toFloat()
            drawText(first, topLeft = Offset(left, labelY))
            drawText(lastLabel, topLeft = Offset(size.width - lastLabel.size.width, labelY))

            series.forEachIndexed { i, s ->
                val color = colors[i % colors.size]
                val pts = s.points.map { Offset(x(epoch(it.day)), y(it.value)) }
                val line = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                }
                if (series.size == 1 && pts.size > 1) {
                    val area = Path().apply {
                        addPath(line)
                        lineTo(pts.last().x, top + plotH)
                        lineTo(pts.first().x, top + plotH)
                        close()
                    }
                    drawPath(area, color.copy(alpha = 0.10f))
                }
                drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (pts.size == 1) drawCircle(color, 4.dp.toPx(), pts[0])
            }

            val tx = touchX ?: hoverX
            if (tx != null) {
                val day = if (dayHi == dayLo) dayLo else (dayLo + ((tx - left) / plotW * (dayHi - dayLo)).toLong()).coerceIn(dayLo, dayHi)
                val snapped = main.points.minByOrNull { abs(epoch(it.day) - day) }?.let { epoch(it.day) } ?: day
                val cx = x(snapped)
                drawLine(crosshair, Offset(cx, top), Offset(cx, top + plotH), hair)
                val parts = mutableListOf(LocalDate.ofEpochDay(snapped).format(LONG_DATE))
                series.forEachIndexed { i, s ->
                    val p = valueAt(s.points, snapped) ?: return@forEachIndexed
                    val py = y(p.value)
                    drawCircle(surface, 6.dp.toPx(), Offset(cx, py))
                    drawCircle(colors[i % colors.size], 4.dp.toPx(), Offset(cx, py))
                    parts += if (series.size > 1) "${s.label} ${format(p.value, money)}" else format(p.value, money)
                }
                val tip = measurer.measure(parts.joinToString(" · "), tipStyle)
                val padH = 8.dp.toPx()
                val padV = 4.dp.toPx()
                val w = tip.size.width + padH * 2
                val h = tip.size.height + padV * 2
                val bx = (cx - w / 2).coerceIn(left, maxOf(left, size.width - w))
                drawRoundRect(tipBack, Offset(bx, top), Size(w, h), CornerRadius(6.dp.toPx()))
                drawText(tip, topLeft = Offset(bx + padH, top + padV))
            }
        }
    }
    Text(
        "Touch or hover the graph to see a day.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

fun cardChartSeries(points: List<PricePoint>, money: Money): List<ChartSeries> =
    listOf(
        ChartSeries("Normal", cardSeries(points, money, foil = false)),
        ChartSeries("Foil", cardSeries(points, money, foil = true)),
    ).filter { it.points.isNotEmpty() }

const val VALUE_NOTE = "What the cards you own now were worth each day. New cards count at their first saved price, so adding cards is not growth."
