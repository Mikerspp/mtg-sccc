package com.mikerspp.mtglibrary.data

fun matchesColors(cardColors: String, selected: Set<Char>): Boolean {
    if (selected.isEmpty()) return true
    if (cardColors.isEmpty()) return 'C' in selected
    return cardColors.all { it in selected }
}
