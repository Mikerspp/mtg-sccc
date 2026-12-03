package com.mikerspp.mtglibrary.ui

import com.mikerspp.mtglibrary.ui.views.CardItem

fun searchDeckItems(
    pinned: Pair<String, List<CardItem>>?,
    items: List<CardItem>,
    query: String,
): Pair<Pair<String, List<CardItem>>?, List<CardItem>> {
    val q = query.trim()
    if (q.isEmpty()) return pinned to items
    fun hit(i: CardItem) = i.card.name.contains(q, ignoreCase = true)
    val shownPinned = pinned?.let { (label, list) -> list.filter(::hit).takeIf { it.isNotEmpty() }?.let { label to it } }
    return shownPinned to items.filter(::hit)
}
