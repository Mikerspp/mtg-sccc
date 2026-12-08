package com.mikerspp.mtglibrary.data

enum class Sort(val label: String) {
    NAME("Name"),
    PRICE("Price"),
    MANA("Mana value"),
    RECENT("Recently added"),
    SET("Set"),
    POWER("Power"),
}

val CARD_TYPES = listOf("Creature", "Instant", "Sorcery", "Artifact", "Enchantment", "Planeswalker", "Land", "Battle")

data class Filters(
    val query: String = "",
    val colors: Set<Char> = emptySet(),
    val types: Set<String> = emptySet(),
    val subtypes: Set<String> = emptySet(),
    val roles: Set<TagRole> = emptySet(),
    val mana: Int? = null,
    val power: Int? = null,
    val toughness: Int? = null,
    val rulesText: Boolean = false,
    val set: String? = null,
    val unconfirmed: Boolean = false,
    val legendary: Boolean = false,
    val foilOnly: Boolean = false,
    val sort: Sort = Sort.NAME,
) {
    val activeCount: Int
        get() = listOf(
            colors.isNotEmpty(), types.isNotEmpty(), subtypes.isNotEmpty(), roles.isNotEmpty(), legendary, mana != null, power != null, toughness != null,
            set != null, unconfirmed, foilOnly,
        ).count { it }

    fun cleared() = Filters(query = query, sort = sort, rulesText = rulesText)

    fun withType(t: String): Filters {
        val next = if (t in types) types - t else types + t
        return copy(types = next, subtypes = if (next.isEmpty()) emptySet() else subtypes)
    }
}

fun applyFilters(all: List<OwnedCard>, f: Filters, roles: Map<String, Int> = emptyMap()): List<OwnedCard> {
    val q = f.query.trim()
    val mana = f.mana
    val list = all.filter { o ->
        val c = o.card
        matchesQuery(c, q, f.rulesText) &&
            matchesColors(c.colors, f.colors) &&
            (f.types.isEmpty() || f.types.any { c.typeLine.contains(it, ignoreCase = true) }) &&
            matchesSubtypes(c.typeLine, f.subtypes) &&
            matchesRoles(roles[c.oracleId], f.roles) &&
            (mana == null || (if (mana >= 7) c.cmc >= 7 else c.cmc.toInt() == mana)) &&
            matchesStat(c.power, f.power) &&
            matchesStat(c.toughness, f.toughness) &&
            (f.set == null || c.setCode == f.set) &&
            (!f.legendary || c.typeLine.contains("Legendary", ignoreCase = true)) &&
            (!f.unconfirmed || !o.printingChosen) &&
            (!f.foilOnly || o.foilQuantity > 0)
    }
    return when (f.sort) {
        Sort.NAME -> list.sortedBy { it.card.name.lowercase() }
        Sort.PRICE -> list.sortedByDescending { it.value / maxOf(it.total, 1) }
        Sort.MANA -> list.sortedWith(compareBy({ it.card.cmc }, { it.card.name.lowercase() }))
        Sort.RECENT -> list.sortedByDescending { it.addedAt }
        Sort.SET -> list.sortedWith(compareBy({ it.card.setName }, { it.card.collectorNumber.padStart(6, '0') }))
        Sort.POWER -> list.sortedWith(
            compareByDescending<OwnedCard> { ptValue(it.card.power) ?: Int.MIN_VALUE }
                .thenByDescending { ptValue(it.card.toughness) ?: Int.MIN_VALUE }
                .thenBy { it.card.name.lowercase() }
        )
    }
}

fun matchesQuery(c: CardEntity, q: String, rulesText: Boolean): Boolean {
    if (q.isEmpty() || c.name.contains(q, ignoreCase = true)) return true
    return rulesText && (c.oracleText.contains(q, ignoreCase = true) || c.typeLine.contains(q, ignoreCase = true))
}

fun matchesStat(value: String?, wanted: Int?): Boolean {
    if (wanted == null) return true
    val n = ptValue(value) ?: return false
    return if (wanted >= 7) n >= 7 else n == wanted
}

fun setsOf(all: List<OwnedCard>): List<Pair<String, String>> =
    all.map { it.card.setCode to it.card.setName }.distinct().sortedBy { it.second }
