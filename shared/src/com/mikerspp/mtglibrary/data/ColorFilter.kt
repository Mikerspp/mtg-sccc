package com.mikerspp.mtglibrary.data

fun matchesColors(cardColors: String, selected: Set<Char>): Boolean {
    if (selected.isEmpty()) return true
    val have = cardColors.toSet()
    if (have.isEmpty()) return 'C' in selected
    return have == selected - 'C'
}
