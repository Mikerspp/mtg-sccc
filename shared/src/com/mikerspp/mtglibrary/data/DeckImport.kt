package com.mikerspp.mtglibrary.data

import org.json.JSONObject

data class DeckLineIn(
    val quantity: Int,
    val name: String,
    val set: String? = null,
    val number: String? = null,
    val commander: Boolean = false,
    val foil: Boolean = false,
    val scryfallId: String? = null,
    val board: String = BOARD_MAIN,
)

data class ParsedDeck(val name: String?, val lines: List<DeckLineIn>)

data class PreconInfo(val code: String, val fileName: String, val name: String, val releaseDate: String, val type: String) {
    val isCommander: Boolean get() = type.contains("Commander", ignoreCase = true)
}

data class ImportLine(
    val card: CardEntity,
    val quantity: Int,
    val foil: Boolean,
    val commander: Boolean,
    val exact: Boolean,
    val board: String = BOARD_MAIN,
)

data class ImportPlan(
    val name: String,
    val format: String,
    val lines: List<ImportLine>,
    val missing: List<String>,
) {
    val commanderDeck: Boolean get() = format == FORMAT_COMMANDER
    val commanders: List<String> get() = lines.filter { it.commander }.map { it.card.oracleId }.distinct().take(2)
    val total: Int get() = lines.sumOf { it.quantity }
}

private val SECTIONS_SKIP = setOf("tokens", "token", "companion", "attractions", "stickers")
private val SECTIONS_SIDE = setOf("sideboard", "side", "side board")
private val SECTIONS_MAYBE = setOf("maybeboard", "maybe", "considering", "maybe board")
private val SECTIONS_MAIN = setOf("deck", "main", "mainboard", "main deck", "maindeck", "library")
private val SECTIONS_COMMANDER = setOf("commander", "commanders", "command zone")
private val QTY = Regex("^(\\d+)\\s*[xX]?\\s+(.+)$")
private val SET_NUMBER = Regex("^(.*?)\\s+\\(([A-Za-z0-9]{2,6})\\)\\s*([A-Za-z0-9\\-★]*)\\s*$")

fun parseDecklist(text: String): ParsedDeck {
    var section = "main"
    var name: String? = null
    val out = ArrayList<DeckLineIn>()
    text.lines().forEach { raw ->
        var line = raw.trim()
        if (line.isEmpty()) return@forEach
        if (line.startsWith("//") || line.startsWith("#")) {
            val header = line.trimStart('/', '#', ' ').lowercase().trimEnd(':').trim()
            when {
                header in SECTIONS_COMMANDER -> section = "commander"
                header in SECTIONS_MAIN -> section = "main"
                header in SECTIONS_SIDE -> section = BOARD_SIDE
                header in SECTIONS_MAYBE -> section = BOARD_MAYBE
                header in SECTIONS_SKIP -> section = "skip"
                header.startsWith("name ") -> name = line.trimStart('/', '#', ' ').removeRange(0, 5).trim()
            }
            return@forEach
        }
        val header = line.lowercase().trimEnd(':').trim()
        when {
            header in SECTIONS_COMMANDER -> {
                section = "commander"
                return@forEach
            }
            header in SECTIONS_MAIN -> {
                section = "main"
                return@forEach
            }
            header in SECTIONS_SIDE -> {
                section = BOARD_SIDE
                return@forEach
            }
            header in SECTIONS_MAYBE -> {
                section = BOARD_MAYBE
                return@forEach
            }
            header in SECTIONS_SKIP -> {
                section = "skip"
                return@forEach
            }
            header.startsWith("name ") && !QTY.matches(line) -> {
                name = line.substring(5).trim()
                return@forEach
            }
        }
        if (section == "skip") return@forEach
        val lower = line.lowercase()
        val commander = section == "commander" || lower.contains("[commander") || lower.contains("*cmdr*")
        val foil = lower.contains("*f*") || lower.contains("*foil*") || lower.contains("(foil)") || lower.contains("*e*")
        line = line
            .replace(Regex("\\[[^\\]]*\\]"), " ")
            .replace(Regex("\\*[^*]*\\*"), " ")
            .replace(Regex("\\((?i:foil)\\)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val qtyMatch = QTY.find(line)
        val quantity = qtyMatch?.groupValues?.get(1)?.toIntOrNull() ?: 1
        val rest = qtyMatch?.groupValues?.get(2) ?: line
        val sn = SET_NUMBER.find(rest)
        val cardName = (sn?.groupValues?.get(1) ?: rest).trim()
        if (cardName.isEmpty() || quantity <= 0) return@forEach
        out.add(
            DeckLineIn(
                quantity = quantity,
                name = cardName,
                set = sn?.groupValues?.get(2)?.lowercase(),
                number = sn?.groupValues?.get(3)?.takeIf { it.isNotEmpty() },
                commander = commander,
                foil = foil,
                board = if (section == BOARD_SIDE || section == BOARD_MAYBE) section else BOARD_MAIN,
            )
        )
    }
    return ParsedDeck(name, out)
}

private class Ident(val json: JSONObject, val matches: (CardEntity) -> Boolean, val exact: Boolean)

private fun sameName(card: CardEntity, name: String): Boolean {
    val n = name.lowercase()
    val front = n.substringBefore(" // ")
    val cardName = card.name.lowercase()
    return cardName == n || cardName.substringBefore(" // ") == front || cardName == front
}

class DeckImportService(private val api: Scryfall) {
    private var catalog: List<PreconInfo>? = null

    suspend fun precons(): List<PreconInfo> {
        catalog?.let { return it }
        val o = JSONObject(api.getText("https://mtgjson.com/api/v5/DeckList.json"))
        val arr = o.getJSONArray("data")
        val list = (0 until arr.length()).map { i ->
            val d = arr.getJSONObject(i)
            PreconInfo(
                code = d.optString("code"),
                fileName = d.optString("fileName"),
                name = d.optString("name"),
                releaseDate = d.optString("releaseDate"),
                type = d.optString("type"),
            )
        }.filter { it.fileName.isNotEmpty() }.sortedByDescending { it.releaseDate }
        catalog = list
        return list
    }

    suspend fun preconLines(p: PreconInfo): ParsedDeck {
        val data = JSONObject(api.getText("https://mtgjson.com/api/v5/decks/${p.fileName}.json")).getJSONObject("data")
        val out = ArrayList<DeckLineIn>()
        fun read(key: String, commander: Boolean, board: String = BOARD_MAIN) {
            val arr = data.optJSONArray(key) ?: return
            for (i in 0 until arr.length()) {
                val c = arr.getJSONObject(i)
                val name = c.optString("name")
                if (name.isEmpty()) continue
                out.add(
                    DeckLineIn(
                        quantity = c.optInt("count", 1).coerceAtLeast(1),
                        name = name,
                        set = c.optString("setCode").lowercase().ifEmpty { null },
                        number = c.optString("number").ifEmpty { null },
                        commander = commander,
                        foil = c.optBoolean("isFoil") || c.optString("finish") == "foil",
                        scryfallId = c.optJSONObject("identifiers")?.optString("scryfallId")?.ifEmpty { null },
                        board = board,
                    )
                )
            }
        }
        read("commander", true)
        read("mainBoard", false)
        read("sideBoard", false, BOARD_SIDE)
        return ParsedDeck(data.optString("name", p.name), out)
    }

    private fun identifier(line: DeckLineIn, pass: Int): Ident? = when (pass) {
        0 -> line.scryfallId?.let { id -> Ident(JSONObject().put("id", id), { it.id == id }, true) }
        1 -> if (line.set != null && line.number != null) {
            Ident(
                JSONObject().put("set", line.set).put("collector_number", line.number),
                { it.setCode.equals(line.set, true) && it.collectorNumber.equals(line.number, true) },
                true,
            )
        } else {
            null
        }
        2 -> line.set?.let { set ->
            Ident(JSONObject().put("name", line.name).put("set", set), { it.setCode.equals(set, true) && sameName(it, line.name) }, false)
        }
        else -> Ident(JSONObject().put("name", line.name), { sameName(it, line.name) }, false)
    }

    suspend fun resolve(parsed: ParsedDeck, name: String, format: String?): ImportPlan {
        val lines = parsed.lines
        val found = arrayOfNulls<CardEntity>(lines.size)
        val exact = BooleanArray(lines.size)
        for (pass in 0..3) {
            val pending = lines.indices.filter { found[it] == null }.mapNotNull { i -> identifier(lines[i], pass)?.let { i to it } }
            pending.chunked(75).forEach { chunk ->
                val cards = api.collection(chunk.map { it.second.json })
                chunk.forEach { (i, ident) ->
                    val hit = cards.firstOrNull(ident.matches)
                    if (hit != null) {
                        found[i] = hit
                        exact[i] = ident.exact
                    }
                }
            }
        }
        val resolved = lines.indices.mapNotNull { i ->
            found[i]?.let { ImportLine(it, lines[i].quantity, lines[i].foil, lines[i].commander, exact[i], lines[i].board) }
        }
        val missing = lines.indices.filter { found[it] == null }.map { lines[it].name }
        return ImportPlan(
            name = name,
            format = format ?: if (resolved.any { it.commander }) FORMAT_COMMANDER else FORMAT_NORMAL,
            lines = resolved,
            missing = missing,
        )
    }
}
