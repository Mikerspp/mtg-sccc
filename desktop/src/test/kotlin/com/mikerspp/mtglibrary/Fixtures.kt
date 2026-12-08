package com.mikerspp.mtglibrary

import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.OwnedCard

fun card(
    n: Int,
    name: String = "Card $n",
    type: String = "Creature — Elf",
    colors: String = "G",
    power: String? = "",
    toughness: String? = "",
    text: String = "",
) = CardEntity(
    id = "id$n", oracleId = "or$n", name = name, setCode = "tst", setName = "Test", collectorNumber = "$n",
    rarity = "common", manaCost = "{G}", cmc = 1.0, typeLine = type, colors = colors, colorIdentity = colors,
    imageSmall = null, imageNormal = null, priceEur = 1.0, priceEurFoil = 2.0, releasedAt = "2024-01-01", updatedAt = 1,
    oracleText = text, power = power, toughness = toughness,
)

fun owned(c: CardEntity, n: Int = 1, foil: Int = 0) = OwnedCard(c, n, foil, true, 0)
