package com.mikerspp.mtglibrary.data

enum class Role(val label: String) {
    RAMP("Ramp"),
    DRAW("Card draw"),
    REMOVAL("Removal"),
    WIPE("Board wipes"),
    COUNTER("Counterspells"),
    TUTOR("Tutors"),
    PROTECTION("Protection"),
}

private fun rx(vararg parts: String) = parts.map { Regex(it) }

private val ROLE_PATTERNS: Map<Role, List<Regex>> = mapOf(
    Role.RAMP to rx(
        "\\badd (\\{|one mana|two mana|three mana|x mana|mana|an amount of)",
        "search your library for [^.]*\\bland cards?\\b[^.]*(onto the battlefield|into your hand)",
        "put (a|an|up to \\w+) land cards? from your hand onto the battlefield",
        "you may play (an|two|three) additional lands?",
        "create (a|an|one|two|three|x|\\w+) (tapped )?treasure",
    ),
    Role.DRAW to rx(
        "\\bdraws? (a|an|one|two|three|four|five|six|seven|x|that many|\\w+) (additional )?cards?",
        "\\bdraws? cards\\b",
        "exile the top .{0,40}of your library.{0,120}you may (play|cast)",
        "\\binvestigate\\b",
        "create (a|an|one|two|\\w+) clue",
    ),
    Role.REMOVAL to rx(
        "(destroy|exile) (up to (one|two|three) )?(another )?target (\\w+ )*?(creature|artifact|enchantment|planeswalker|permanent|battle)",
        "deals? (\\d+|x|that much) damage to (any target|target creature|target planeswalker|target permanent|another target creature|up to one target)",
        "gets -(\\d+|x)/-(\\d+|x)",
        "\\bfights? (another )?(target|up to one target)",
        "return (up to one )?target (\\w+ )*?(creature|permanent|artifact|enchantment|planeswalker) to (its|their) owner'?s'? hands?",
        "target (player|opponent) sacrifices",
        "each opponent sacrifices (a|an) ",
        "put target .{0,60}on (the )?(top|bottom) of (its|their) owner'?s'? library",
    ),
    Role.WIPE to rx(
        "(destroy|exile) (all|each) (other )?(\\w+ )*?(creatures|permanents|artifacts|enchantments|planeswalkers)",
        "all (other )?creatures get -(\\d+|x)/-(\\d+|x)",
        "deals? (\\d+|x) damage to each (other )?creature",
        "return all (\\w+ )*?(creatures|permanents) to (their|its) owners?'? hands?",
        "each player sacrifices (all|\\w+) (\\w+ )*?(creatures|permanents)",
    ),
    Role.COUNTER to rx("counter target (\\w+ )*?(spell|ability)"),
    Role.PROTECTION to rx(
        "(creatures|permanents|commanders?) you control (gain|have|get) [^.]*(hexproof|indestructible|shroud|protection)",
        "target (\\w+ )*?(creature|permanent) you control gains [^.]*(hexproof|indestructible|shroud|protection)",
        "equipped creature (has|gets) [^.]*(hexproof|indestructible|shroud|protection)",
        "\\bphases? out\\b",
    ),
)

private val TUTOR = Regex("search your library for ([^.]*)")

fun isLand(card: CardEntity): Boolean = card.typeLine.substringBefore("//").contains("Land")

fun rolesOf(card: CardEntity): Set<Role> {
    if (isLand(card)) return emptySet()
    val text = card.oracleText.lowercase()
    if (text.isEmpty()) return emptySet()
    val out = ROLE_PATTERNS.filter { (_, list) -> list.any { it.containsMatchIn(text) } }.keys.toMutableSet()
    if (TUTOR.findAll(text).any { "land" !in it.groupValues[1] }) out += Role.TUTOR
    return out
}

class Theme(val name: String, private val text: Regex, private val type: ((String) -> Boolean)? = null) {
    fun inText(oracle: String): Boolean = text.containsMatchIn(oracle.lowercase())
    fun matches(card: CardEntity): Boolean = inText(card.oracleText) || type?.invoke(card.typeLine) == true
}

val THEMES = listOf(
    Theme("Tokens", Regex("create [^.]*tokens?|\\bpopulate\\b")),
    Theme("+1/+1 counters", Regex("\\+1/\\+1 counters?|\\bproliferate\\b")),
    Theme("Sacrifice", Regex("sacrifice (a|an|another|one or more) |\\bdies\\b")),
    Theme("Graveyard", Regex("from (your|a) graveyard|\\bmills?\\b|\\bsurveil\\b|into your graveyard")),
    Theme("Spells", Regex("instant or sorcery|noncreature spells?|\\bmagecraft\\b|\\bprowess\\b"), { it.contains("Instant") || it.contains("Sorcery") }),
    Theme("Artifacts", Regex("\\bartifacts?\\b"), { it.substringBefore("//").contains("Artifact") }),
    Theme("Enchantments", Regex("\\benchantments?\\b|\\bconstellation\\b"), { it.substringBefore("//").contains("Enchantment") }),
    Theme("Lifegain", Regex("gains? (\\d+|x|that much) life|whenever you gain life|\\blifelink\\b")),
    Theme("Landfall", Regex("\\blandfall\\b|whenever a land (you control )?enters|play (an )?additional lands?")),
    Theme("Equipment & Auras", Regex("equipped creature|enchanted creature|\\bequip\\b"), { it.contains("Equipment") || it.contains("Aura") }),
    Theme("Blink", Regex("return (it|that card|those cards|them) to the battlefield")),
    Theme("Card draw matters", Regex("whenever you draw|second card each turn")),
)

data class RoleTarget(val min: Int, val max: Int)

fun roleTargets(report: DeckReport): Map<Role, RoleTarget> =
    if (report.commanderFormat || report.total >= 90) {
        mapOf(
            Role.RAMP to RoleTarget(8, 12),
            Role.DRAW to RoleTarget(8, 12),
            Role.REMOVAL to RoleTarget(8, 12),
            Role.WIPE to RoleTarget(2, 4),
        )
    } else {
        emptyMap()
    }

fun landTarget(report: DeckReport): RoleTarget = when {
    report.commanderFormat || report.total >= 90 -> RoleTarget(35, 38)
    report.total in 1..89 -> RoleTarget(Math.round(report.total * 0.37).toInt(), Math.round(report.total * 0.43).toInt())
    else -> RoleTarget(22, 26)
}

data class ThemeCount(val name: String, val count: Int, val commander: Boolean)

data class Suggestion(val card: CardEntity, val reasons: List<String>, val score: Int)

class DeckInsights(val report: DeckReport) {
    private val main = report.board(BOARD_MAIN)
    private val spells = main.filter { !isLand(it.card) }
    private val nonCommander = spells.filter { !report.isCommander(it) }

    val lands: Int = main.filter { isLand(it.card) }.sumOf { it.quantity }
    val landTarget: RoleTarget = landTarget(report)
    val targets: Map<Role, RoleTarget> = roleTargets(report)
    val roles: Map<Role, Int> = Role.entries.associateWith { role -> spells.filter { role in rolesOf(it.card) }.sumOf { it.quantity } }
    val stale: Int = report.lines.count { it.card.legalities.isEmpty() }

    val tribes: List<String> = run {
        if (!report.hasCommander) return@run emptyList()
        val text = report.commanders.joinToString("\n") { it.card.oracleText }
        val known = (main.flatMap { creatureTypes(it.card.typeLine) }).toSet()
        known.filter { t -> Regex("\\b${Regex.escape(t)}s?\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) }.sorted()
    }

    val commanderThemes: List<Theme> =
        if (report.hasCommander) THEMES.filter { t -> report.commanders.any { t.inText(it.card.oracleText) } } else emptyList()

    fun onTheme(card: CardEntity): Boolean =
        commanderThemes.any { it.matches(card) } || creatureTypes(card.typeLine).any { it in tribes }

    val onThemeShare: Double? =
        if (commanderThemes.isEmpty() && tribes.isEmpty()) {
            null
        } else {
            val n = nonCommander.sumOf { it.quantity }
            if (n == 0) 0.0 else nonCommander.filter { onTheme(it.card) }.sumOf { it.quantity }.toDouble() / n
        }

    val themes: List<ThemeCount> = THEMES
        .map { t -> ThemeCount(t.name, nonCommander.filter { t.matches(it.card) }.sumOf { it.quantity }, t in commanderThemes) }
        .filter { it.count > 0 }
        .sortedWith(compareBy({ !it.commander }, { -it.count }))

    val topTypes: List<Pair<String, Int>> = spells
        .flatMap { l -> creatureTypes(l.card.typeLine).map { it to l.quantity } }
        .groupBy({ it.first }, { it.second })
        .map { (t, q) -> t to q.sum() }
        .sortedByDescending { it.second }
        .take(5)

    val lowRoles: List<Role> = targets.filter { (role, t) -> (roles[role] ?: 0) < t.min }.keys.toList()

    fun suggestions(owned: List<OwnedCard>, limit: Int = 30): List<Suggestion> {
        val inDeck = report.lines.map { it.card.oracleId }.toSet()
        val colors = if (report.hasCommander) report.identity else combineIdentity(main.map { it.card.colorIdentity })
        val anyColor = !report.hasCommander && colors.isEmpty()
        val needLands = lands < landTarget.min
        return owned.asSequence()
            .map { it.card }
            .distinctBy { it.oracleId }
            .filter { it.oracleId !in inDeck && !isBasicLand(it.typeLine) }
            .filter { anyColor || it.colorIdentity.all { c -> c in colors } }
            .filter { c -> c.legalityIn(report.format).let { it == null || it == Legality.LEGAL || it == Legality.RESTRICTED } }
            .mapNotNull { c ->
                val reasons = ArrayList<String>()
                var score = 0
                val roles = rolesOf(c)
                lowRoles.filter { it in roles }.forEach {
                    reasons += it.label.lowercase()
                    score += 2
                }
                if (needLands && isLand(c)) {
                    reasons += "land"
                    score += 1
                }
                commanderThemes.filter { it.matches(c) }.forEach {
                    reasons += "fits ${it.name.lowercase()}"
                    score += 1
                }
                creatureTypes(c.typeLine).filter { it in tribes }.forEach {
                    reasons += it
                    score += 1
                }
                if (score == 0) null else Suggestion(c, reasons.distinct(), score)
            }
            .sortedWith(compareBy({ -it.score }, { it.card.edhrecRank ?: Int.MAX_VALUE }, { it.card.name }))
            .take(limit)
            .toList()
    }
}

fun edhrecUrl(commanderName: String): String {
    val slug = commanderName.substringBefore(" // ").lowercase()
        .replace(Regex("[^a-z0-9 -]"), "")
        .trim()
        .replace(Regex("[ -]+"), "-")
    return "https://edhrec.com/commanders/$slug"
}
