package com.mikerspp.mtglibrary.data

private val SPACES = Regex("\\s+")

private val NOT_CREATURE = setOf(
    "Saga", "Aura", "Equipment", "Vehicle", "Class", "Case", "Room", "Shrine", "Background", "Curse", "Food", "Clue", "Treasure", "Blood",
)

fun creatureTypes(typeLine: String): Set<String> =
    typeLine.split("//").flatMap { face ->
        val main = face.substringBefore("—")
        if (!face.contains("—") || main.split(SPACES).none { it == "Creature" }) {
            emptyList()
        } else {
            face.substringAfter("—").trim().split(SPACES).filter { it.isNotBlank() && it !in NOT_CREATURE }
        }
    }.toSet()

fun matchesCreatureTypes(typeLine: String, selected: Set<String>): Boolean =
    selected.isEmpty() || creatureTypes(typeLine).any { it in selected }

fun creatureTypeCounts(cards: List<CardEntity>): List<Pair<String, Int>> =
    cards.distinctBy { it.oracleId }
        .flatMap { creatureTypes(it.typeLine) }
        .groupingBy { it }
        .eachCount()
        .toList()
        .sortedBy { it.first.lowercase() }
