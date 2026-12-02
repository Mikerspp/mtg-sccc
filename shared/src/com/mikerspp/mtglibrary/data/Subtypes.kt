package com.mikerspp.mtglibrary.data

private val SPACES = Regex("\\s+")

private fun faces(typeLine: String) = typeLine.split("//").map { it.trim() }

fun subtypes(typeLine: String, types: Set<String> = emptySet()): Set<String> =
    faces(typeLine).flatMap { face ->
        if (!face.contains("—")) return@flatMap emptyList()
        val main = face.substringBefore("—").split(SPACES)
        if (types.isNotEmpty() && types.none { it in main }) return@flatMap emptyList()
        face.substringAfter("—").trim().split(SPACES).filter { it.isNotBlank() }
    }.toSet()

fun matchesSubtypes(typeLine: String, selected: Set<String>): Boolean =
    selected.isEmpty() || subtypes(typeLine).any { it in selected }

fun subtypeCounts(cards: List<CardEntity>, types: Set<String>): List<Pair<String, Int>> =
    cards.distinctBy { it.oracleId }
        .flatMap { subtypes(it.typeLine, types) }
        .groupingBy { it }
        .eachCount()
        .toList()
        .sortedBy { it.first.lowercase() }

private val NOT_CREATURE = setOf(
    "Saga", "Aura", "Equipment", "Vehicle", "Class", "Case", "Room", "Shrine", "Background", "Curse", "Food", "Clue", "Treasure", "Blood",
)

fun creatureTypes(typeLine: String): Set<String> =
    subtypes(typeLine, setOf("Creature")).filter { it !in NOT_CREATURE }.toSet()
