package com.mikerspp.mtglibrary.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.NumberFormat
import java.util.Currency

enum class Money(val code: String, val label: String, val source: String) {
    EUR("EUR", "Euro (€)", "Cardmarket"),
    USD("USD", "US dollar ($)", "TCGplayer"),
}

object Prices {
    var main by mutableStateOf(Money.EUR)
        private set
    private val _flow = MutableStateFlow(Money.EUR)
    val flow: StateFlow<Money> = _flow

    fun set(value: Money) {
        main = value
        _flow.value = value
    }

    fun parse(name: String?): Money = Money.entries.firstOrNull { it.name == name } ?: Money.EUR
}

fun CardEntity.priceIn(money: Money, foil: Boolean = false): Double? = when (money) {
    Money.EUR -> if (foil) priceEurFoil ?: priceEur else priceEur
    Money.USD -> if (foil) priceUsdFoil ?: priceUsd else priceUsd
}

fun CardEntity.price(foil: Boolean = false): Double? = priceIn(Prices.main, foil)

private val formats = HashMap<Money, NumberFormat>()

fun format(value: Double?, money: Money = Prices.main): String {
    if (value == null) return "—"
    val f = synchronized(formats) {
        formats.getOrPut(money) { NumberFormat.getCurrencyInstance().apply { currency = Currency.getInstance(money.code) } }
    }
    return synchronized(f) { f.format(value) }
}
