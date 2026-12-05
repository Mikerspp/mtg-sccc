package com.mikerspp.mtglibrary.data

data class IdeaCard(val card: CardEntity, val owned: Int, val group: String, val reasons: List<String>, val score: Int)

data class DeckIdea(
    val key: String,
    val title: String,
    val format: DeckFormat,
    val colors: String,
    val commander: CardEntity?,
    val cards: List<IdeaCard>,
    val onTheme: Int,
    val roles: Map<Role, Int>,
    val score: Int,
) {
    val playable: Int get() = cards.count { !isLand(it.card) }
}

const val GROUP_THEME = "On theme"
const val GROUP_LANDS = "Lands"
const val GROUP_OTHER = "Other"

val IDEA_GROUPS = listOf(GROUP_THEME, Role.RAMP.label, Role.DRAW.label, Role.REMOVAL.label, Role.WIPE.label, GROUP_LANDS, GROUP_OTHER)

val COMMANDER_GOALS = mapOf(Role.RAMP to 10, Role.DRAW to 10, Role.REMOVAL to 8, Role.WIPE to 3)
val CONSTRUCTED_GOALS = mapOf(Role.REMOVAL to 8, Role.DRAW to 4)

private val GUILDS = mapOf(
    "WU" to "Azorius", "UB" to "Dimir", "BR" to "Rakdos", "RG" to "Gruul", "WG" to "Selesnya",
    "WB" to "Orzhov", "UR" to "Izzet", "BG" to "Golgari", "WR" to "Boros", "UG" to "Simic",
)
private val MONO = mapOf('W' to "Mono-white", 'U' to "Mono-blue", 'B' to "Mono-black", 'R' to "Mono-red", 'G' to "Mono-green")

fun colorName(colors: String): String = MONO[colors.singleOrNull()] ?: GUILDS[colors] ?: colors.ifEmpty { "Colorless" }

fun legalIn(card: CardEntity, format: DeckFormat): Boolean =
    card.legalityIn(format).let { it == null || it == Legality.LEGAL || it == Legality.RESTRICTED }

fun isCommanderCard(card: CardEntity): Boolean {
    val front = card.typeLine.substringBefore("//")
    return (front.contains("Legendary") && front.contains("Creature")) || card.oracleText.contains("can be your commander")
}

private fun distinctOwned(owned: List<OwnedCard>): List<Pair<CardEntity, Int>> =
    owned.groupBy { it.card.oracleId }.map { (_, list) -> list.maxBy { it.total }.card to list.sumOf { it.total } }

private class Facts(val card: CardEntity, val owned: Int) {
    val land = isLand(card)
    val roles: Set<Role> = rolesOf(card)
    val themes: Set<String> = THEMES.filter { it.matches(card) }.map { it.name }.toSet()
    val tribes: Set<String> = creatureTypes(card.typeLine)
}

private val WORD = Regex("[A-Za-z]+")

private fun plural(t: String) = if (t.endsWith("f")) t.dropLast(1) + "ves" else t + "s"

private fun mentionedTribes(text: String, known: Set<String>): Set<String> {
    val words = WORD.findAll(text).map { it.value }.toSet()
    return known.filter { it in words || plural(it) in words }.toSet()
}

private fun ideaCard(f: Facts, themes: Set<String>, tribes: Set<String>): IdeaCard {
    val themeHits = f.themes.filter { it in themes }.map { it.lowercase() }
    val tribeHits = f.tribes.filter { it in tribes }
    val onTheme = themeHits.isNotEmpty() || tribeHits.isNotEmpty()
    val group = when {
        f.land -> GROUP_LANDS
        onTheme -> GROUP_THEME
        Role.RAMP in f.roles -> Role.RAMP.label
        Role.DRAW in f.roles -> Role.DRAW.label
        Role.REMOVAL in f.roles -> Role.REMOVAL.label
        Role.WIPE in f.roles -> Role.WIPE.label
        else -> GROUP_OTHER
    }
    val reasons = (themeHits + tribeHits + f.roles.map { it.label.lowercase() }).distinct()
    return IdeaCard(f.card, f.owned, group, reasons, (if (onTheme) 3 else 0) + f.roles.size)
}

private fun sortCards(cards: List<IdeaCard>): List<IdeaCard> =
    cards.sortedWith(compareBy({ IDEA_GROUPS.indexOf(it.group) }, { -it.score }, { it.card.edhrecRank ?: Int.MAX_VALUE }, { it.card.name }))

private fun roleCounts(facts: List<Facts>): Map<Role, Int> =
    Role.entries.associateWith { r -> facts.count { r in it.roles } }

private fun coverage(roles: Map<Role, Int>, goals: Map<Role, Int>): Int =
    goals.entries.sumOf { (r, goal) -> minOf(roles[r] ?: 0, goal) }

private val byScore = compareBy<DeckIdea>({ -it.score }, { -it.onTheme }, { it.commander?.edhrecRank ?: Int.MAX_VALUE }, { it.title })

fun commanderIdeas(owned: List<OwnedCard>, limit: Int = 40): List<DeckIdea> {
    val pool = distinctOwned(owned)
        .filter { (c, _) -> legalIn(c, DeckFormat.COMMANDER) && !isBasicLand(c.typeLine) }
        .map { (c, n) -> Facts(c, n) }
    val known = pool.flatMap { it.tribes }.toSet()
    return pool.filter { isCommanderCard(it.card) }.map { cmd ->
        val identity = cmd.card.colorIdentity
        val fit = pool.filter { f -> f.card.oracleId != cmd.card.oracleId && f.card.colorIdentity.all { it in identity } }
        val text = cmd.card.oracleText
        val themes = THEMES.filter { it.inText(text) }.map { it.name }.toSet()
        val tribes = mentionedTribes(text, known)
        val cards = fit.map { ideaCard(it, themes, tribes) }
        val onTheme = cards.count { it.group == GROUP_THEME }
        val spells = fit.filter { !it.land }
        val roles = roleCounts(spells)
        DeckIdea(
            key = "cmd:${cmd.card.oracleId}",
            title = cmd.card.name,
            format = DeckFormat.COMMANDER,
            colors = identity,
            commander = cmd.card,
            cards = cards,
            onTheme = onTheme,
            roles = roles,
            score = 2 * minOf(onTheme, 45) + coverage(roles, COMMANDER_GOALS) + minOf(spells.size, 62) / 4,
        )
    }.sortedWith(byScore).take(limit).map { it.copy(cards = sortCards(it.cards)) }
}

fun constructedIdeas(owned: List<OwnedCard>, format: DeckFormat, limit: Int = 30): List<DeckIdea> {
    val pool = distinctOwned(owned)
        .filter { (c, _) -> legalIn(c, format) && !isBasicLand(c.typeLine) }
        .map { (c, n) -> Facts(c, n) }
    val ideas = ArrayList<DeckIdea>()
    (MONO.keys.map { it.toString() } + GUILDS.keys).forEach { colors ->
        val inColors = pool.filter { f ->
            if (f.land) f.card.colorIdentity.isNotEmpty() && f.card.colorIdentity.all { it in colors } else f.card.colors.all { it in colors }
        }
        val spells = inColors.filter { !it.land }
        fun eachColor(hits: List<Facts>) = colors.all { col -> hits.any { col in it.card.colors } }
        val themed = THEMES.map { t -> Triple(t.name, setOf(t.name), emptySet<String>()) }
        val tribal = spells.flatMap { it.tribes }.groupingBy { it }.eachCount().filter { it.value >= 6 }.keys
            .map { Triple(it, emptySet<String>(), setOf(it)) }
        (themed + tribal).forEach { (name, themes, tribes) ->
            val hits = spells.filter { f -> f.themes.any { it in themes } || f.tribes.any { it in tribes } }
            if (hits.size < 6 || !eachColor(hits)) return@forEach
            val roles = roleCounts(spells)
            ideas += DeckIdea(
                key = "${format.id}:$colors:$name",
                title = "${colorName(colors)} · $name",
                format = format,
                colors = colors,
                commander = null,
                cards = inColors.map { ideaCard(it, themes, tribes) },
                onTheme = hits.size,
                roles = roles,
                score = 3 * minOf(hits.size, 40) + coverage(roles, CONSTRUCTED_GOALS),
            )
        }
    }
    val perColors = HashMap<String, Int>()
    val perTheme = HashMap<String, Int>()
    return ideas.sortedWith(byScore).filter { idea ->
        val theme = idea.title.substringAfter(" · ")
        val okColors = (perColors[idea.colors] ?: 0) < 2
        val okTheme = (perTheme[theme] ?: 0) < 3
        if (okColors && okTheme) {
            perColors[idea.colors] = (perColors[idea.colors] ?: 0) + 1
            perTheme[theme] = (perTheme[theme] ?: 0) + 1
        }
        okColors && okTheme
    }.take(limit).map { it.copy(cards = sortCards(it.cards)) }
}

fun deckIdeas(owned: List<OwnedCard>, format: DeckFormat): List<DeckIdea> =
    if (format == DeckFormat.COMMANDER) commanderIdeas(owned) else constructedIdeas(owned, format)

data class ComboIdea(val combo: Combo, val owned: List<CardEntity>, val missing: List<String>)

fun comboIdeas(result: ComboResult, owned: List<OwnedCard>, format: DeckFormat): Pair<List<ComboIdea>, List<ComboIdea>> {
    val cards = distinctOwned(owned).map { it.first }
    fun idea(c: Combo): ComboIdea {
        val have = c.cards.mapNotNull { name -> cards.firstOrNull { sameCardName(it.name, name) } }
        val missing = c.cards.filter { name -> have.none { sameCardName(it.name, name) } }
        return ComboIdea(c, have, missing)
    }
    fun ok(i: ComboIdea) = i.owned.all { legalIn(it, format) }
    val all = (result.included + result.almostIncluded).distinctBy { it.id }.map { idea(it) }.filter { ok(it) }
    val ready = all.filter { it.missing.isEmpty() }
    val close = all.filter { it.missing.size == 1 }
    return ready.sortedByDescending { it.combo.popularity ?: 0 } to close.sortedByDescending { it.combo.popularity ?: 0 }
}
