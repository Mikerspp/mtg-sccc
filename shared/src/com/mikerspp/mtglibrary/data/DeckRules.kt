package com.mikerspp.mtglibrary.data

enum class DeckFormat(val id: String, val label: String, val minCards: Int, val maxCopies: Int, val checked: Boolean) {
    CASUAL(FORMAT_NORMAL, "Casual", 0, Int.MAX_VALUE, false),
    STANDARD("standard", "Standard", 60, 4, true),
    PIONEER("pioneer", "Pioneer", 60, 4, true),
    MODERN("modern", "Modern", 60, 4, true),
    LEGACY("legacy", "Legacy", 60, 4, true),
    VINTAGE("vintage", "Vintage", 60, 4, true),
    PAUPER("pauper", "Pauper", 60, 4, true),
    COMMANDER(FORMAT_COMMANDER, "Commander", 100, 1, true);

    val constructed: Boolean get() = checked && this != COMMANDER

    companion object {
        fun of(id: String?): DeckFormat = entries.firstOrNull { it.id == id } ?: CASUAL
    }
}

enum class Legality { LEGAL, NOT_LEGAL, BANNED, RESTRICTED }

fun CardEntity.legalityIn(format: DeckFormat): Legality? {
    if (!format.checked || legalities.isEmpty()) return null
    val code = legalities.split(',').firstOrNull { it.startsWith(format.id + ":") }?.substringAfter(':') ?: return null
    return when (code) {
        "l" -> Legality.LEGAL
        "b" -> Legality.BANNED
        "r" -> Legality.RESTRICTED
        else -> Legality.NOT_LEGAL
    }
}

fun isBasicLand(typeLine: String): Boolean = typeLine.contains("Basic", ignoreCase = true)

fun combineIdentity(parts: List<String?>): String =
    parts.filterNotNull().joinToString("").toSet().sortedBy { "WUBRG".indexOf(it) }.joinToString("")

fun boardLabel(board: String): String = when (board) {
    BOARD_SIDE -> "Sideboard"
    BOARD_MAYBE -> "Maybeboard"
    else -> "Main"
}

data class LineCheck(
    val short: Boolean,
    val shared: Boolean,
    val offColor: Boolean,
    val overLimit: Boolean,
    val illegal: Legality?,
) {
    val warn: Boolean get() = shared || offColor || overLimit || illegal != null
}

data class MissingCard(val card: CardEntity, val count: Int)

class DeckReport(val lines: List<DeckLine>, formatId: String, commander1: String?, commander2: String?) {
    val format = DeckFormat.of(formatId)
    val commanderFormat = format == DeckFormat.COMMANDER
    private val commanderIds = listOfNotNull(commander1, commander2)

    val commanders: List<DeckLine> =
        if (commanderFormat) lines.filter { it.board == BOARD_MAIN && it.card.oracleId in commanderIds } else emptyList()
    val identity: String = combineIdentity(commanders.map { it.card.colorIdentity })
    val hasCommander: Boolean get() = commanders.isNotEmpty()

    fun isCommander(l: DeckLine): Boolean = commanderFormat && l.board == BOARD_MAIN && l.card.oracleId in commanderIds

    private fun limited(l: DeckLine) = l.board == BOARD_MAIN || (l.board == BOARD_SIDE && format.constructed)

    private val copies: Map<String, Int> =
        lines.filter { limited(it) }.groupBy { it.card.oracleId }.mapValues { (_, l) -> l.sumOf { it.quantity } }
    private val need: Map<String, Int> =
        lines.filter { it.board != BOARD_MAYBE }.groupBy { it.card.oracleId }.mapValues { (_, l) -> l.sumOf { it.quantity } }
    private val owned: Map<String, Int> = lines.associate { it.card.oracleId to it.owned }

    fun check(l: DeckLine): LineCheck {
        val oracle = l.card.oracleId
        val inDeck = l.board != BOARD_MAYBE
        val have = owned[oracle] ?: 0
        val needHere = need[oracle] ?: 0
        val legality = if (limited(l)) l.card.legalityIn(format) else null
        val count = copies[oracle] ?: 0
        val basic = isBasicLand(l.card.typeLine)
        val over = limited(l) && !basic && when {
            legality == Legality.RESTRICTED -> count > 1
            else -> count > format.maxCopies
        }
        return LineCheck(
            short = if (inDeck) have < needHere else have < l.quantity,
            shared = inDeck && have >= needHere && l.needed > have,
            offColor = hasCommander && l.board == BOARD_MAIN && l.card.colorIdentity.any { it !in identity },
            overLimit = over,
            illegal = legality?.takeIf { it == Legality.BANNED || it == Legality.NOT_LEGAL },
        )
    }

    private val checks: Map<DeckLine, LineCheck> = lines.associateWith { check(it) }

    fun checkOf(l: DeckLine): LineCheck = checks[l] ?: check(l)

    fun board(board: String): List<DeckLine> = lines.filter { it.board == board }

    val total: Int = lines.filter { it.board == BOARD_MAIN }.sumOf { it.quantity }
    val sideTotal: Int = lines.filter { it.board == BOARD_SIDE }.sumOf { it.quantity }
    val maybeTotal: Int = lines.filter { it.board == BOARD_MAYBE }.sumOf { it.quantity }

    val missingCards: List<MissingCard> = need.mapNotNull { (oracle, n) ->
        val short = n - (owned[oracle] ?: 0)
        if (short <= 0) return@mapNotNull null
        val line = lines.filter { it.card.oracleId == oracle && it.board != BOARD_MAYBE }.minByOrNull { if (it.board == BOARD_MAIN) 0 else 1 }
        line?.let { MissingCard(it.card, short) }
    }.sortedBy { it.card.name.lowercase() }

    val missing: Int = missingCards.sumOf { it.count }
    val missingCost: Double = missingCards.sumOf { it.count * (it.card.price() ?: it.card.price(foil = true) ?: 0.0) }
    val shared: Int = lines.filter { checkOf(it).shared }.distinctBy { it.card.oracleId }.size
    val overLimit: Int = lines.filter { checkOf(it).overLimit }.distinctBy { it.card.oracleId }.size
    val offColor: Int = lines.count { checkOf(it).offColor }
    val banned: Int = lines.count { checkOf(it).illegal == Legality.BANNED }
    val notLegal: Int = lines.count { checkOf(it).illegal == Legality.NOT_LEGAL }

    val sizeNote: String? = when {
        format.constructed && total < format.minCards -> "under ${format.minCards}"
        format.constructed && sideTotal > 15 -> "sideboard over 15"
        commanderFormat && total > 100 -> "over 100"
        else -> null
    }

    val sizeText: String = if (commanderFormat) "$total/100" else "$total cards"
}

private fun exportLine(l: DeckLine): String =
    "${l.quantity} ${l.card.name} (${l.card.setCode.uppercase()}) ${l.card.collectorNumber}"

fun deckText(report: DeckReport): String {
    val sections = buildList {
        if (report.commanders.isNotEmpty()) add("Commander" to report.commanders)
        add("Deck" to report.board(BOARD_MAIN).filter { !report.isCommander(it) })
        add("Sideboard" to report.board(BOARD_SIDE))
        add("Maybeboard" to report.board(BOARD_MAYBE))
    }
    return sections.filter { it.second.isNotEmpty() }.joinToString("\n\n") { (title, list) ->
        title + "\n" + list.sortedBy { it.card.name.lowercase() }.joinToString("\n") { exportLine(it) }
    } + "\n"
}

fun missingText(cards: List<MissingCard>): String = cards.joinToString("\n") { "${it.count} ${it.card.name}" } + "\n"
