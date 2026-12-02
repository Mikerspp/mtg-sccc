package com.mikerspp.mtglibrary.data

enum class Sort(val label: String) {
    NAME("Name"),
    PRICE("Price"),
    MANA("Mana value"),
    RECENT("Recently added"),
    SET("Set"),
}

val CARD_TYPES = listOf("Creature", "Instant", "Sorcery", "Artifact", "Enchantment", "Planeswalker", "Land", "Battle")

data class Filters(
    val query: String = "",
    val colors: Set<Char> = emptySet(),
    val types: Set<String> = emptySet(),
    val subtypes: Set<String> = emptySet(),
    val roles: Set<TagRole> = emptySet(),
    val mana: Int? = null,
    val set: String? = null,
    val unconfirmed: Boolean = false,
    val legendary: Boolean = false,
    val foilOnly: Boolean = false,
    val sort: Sort = Sort.NAME,
) {
    val activeCount: Int
        get() = listOf(
            colors.isNotEmpty(), types.isNotEmpty(), subtypes.isNotEmpty(), roles.isNotEmpty(), legendary, mana != null, set != null, unconfirmed, foilOnly,
        ).count { it }

    fun cleared() = Filters(query = query, sort = sort)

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
        (q.isEmpty() || c.name.contains(q, ignoreCase = true)) &&
            matchesColors(c.colors, f.colors) &&
            (f.types.isEmpty() || f.types.any { c.typeLine.contains(it, ignoreCase = true) }) &&
            matchesSubtypes(c.typeLine, f.subtypes) &&
            matchesRoles(roles[c.oracleId], f.roles) &&
            (mana == null || (if (mana >= 7) c.cmc >= 7 else c.cmc.toInt() == mana)) &&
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
    }
}

fun setsOf(all: List<OwnedCard>): List<Pair<String, String>> =
    all.map { it.card.setCode to it.card.setName }.distinct().sortedBy { it.second }
