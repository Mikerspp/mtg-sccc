package com.mikerspp.mtglibrary.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import java.text.NumberFormat
import java.util.Currency

const val CARD_RATIO = 63f / 88f

private val MANA_COLORS = mapOf(
    'W' to Color(0xFFE6D08C),
    'U' to Color(0xFF2F7FD1),
    'B' to Color(0xFF6A5D74),
    'R' to Color(0xFFD84A3A),
    'G' to Color(0xFF2E8B57),
)
private val COLORLESS = Color(0xFF9E9E9E)
val FOIL_GOLD = Color(0xFFC9A227)

fun manaColors(colors: String): List<Color> = colors.mapNotNull { MANA_COLORS[it] }.ifEmpty { listOf(COLORLESS) }

fun colorBrush(colors: String, alpha: Float): Brush {
    val list = manaColors(colors).map { it.copy(alpha = alpha) }
    return if (list.size == 1) SolidColor(list[0]) else Brush.horizontalGradient(list)
}

private val euroFormat: NumberFormat = NumberFormat.getCurrencyInstance().apply { currency = Currency.getInstance("EUR") }

fun euro(value: Double?): String = if (value == null) "—" else euroFormat.format(value)

val LocalHiResImages = staticCompositionLocalOf { false }

fun largeImage(url: String?): String? = url?.replace("/normal/", "/large/")
