package com.mikerspp.mtglibrary.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

data class Combo(
    val id: String,
    val cards: List<String>,
    val produces: List<String>,
    val description: String,
    val prerequisites: String,
    val bracketTag: String,
    val popularity: Int?,
)

data class ComboResult(val included: List<Combo>, val almostIncluded: List<Combo>)

data class BracketResult(
    val tag: String,
    val gameChangers: List<String>,
    val massLandDenial: List<String>,
    val extraTurns: List<String>,
    val twoCardCombos: List<Combo>,
)

fun bracketTagLabel(tag: String): String = when (tag) {
    "R" -> "Ruthless"
    "S" -> "Spicy"
    "P" -> "Powerful"
    "O" -> "Oddball"
    "C" -> "Core"
    "E" -> "Exhibition"
    "B" -> "Banned"
    else -> tag
}

val BRACKET_NAMES = listOf("Exhibition", "Core", "Upgraded", "Optimized", "cEDH")

fun sameCardName(a: String, b: String): Boolean {
    val x = a.lowercase()
    val y = b.lowercase()
    return x == y || x.substringBefore(" // ") == y.substringBefore(" // ")
}

private fun JSONObject.list(key: String): List<JSONObject> {
    val arr = optJSONArray(key) ?: return emptyList()
    return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
}

fun parseCombo(v: JSONObject): Combo = Combo(
    id = v.optString("id"),
    cards = v.list("uses").mapNotNull { it.optJSONObject("card")?.optString("name")?.takeIf { n -> n.isNotEmpty() } },
    produces = v.list("produces").mapNotNull { it.optJSONObject("feature")?.optString("name")?.takeIf { n -> n.isNotEmpty() } },
    description = v.optString("description"),
    prerequisites = listOf(v.optString("easyPrerequisites"), v.optString("notablePrerequisites")).filter { it.isNotBlank() }.joinToString("\n"),
    bracketTag = v.optString("bracketTag"),
    popularity = if (v.has("popularity") && !v.isNull("popularity")) v.optInt("popularity") else null,
)

fun parseComboResult(text: String): ComboResult {
    val o = JSONObject(text)
    val r = o.optJSONObject("results") ?: o
    return ComboResult(r.list("included").map { parseCombo(it) }, r.list("almostIncluded").map { parseCombo(it) })
}

fun parseBracketResult(text: String): BracketResult {
    val o = JSONObject(text)
    val cards = o.list("cards")
    fun flagged(key: String) = cards.filter { it.optBoolean(key) }.mapNotNull { it.optJSONObject("card")?.optString("name") }.distinct()
    return BracketResult(
        tag = o.optString("bracketTag"),
        gameChangers = flagged("gameChanger"),
        massLandDenial = flagged("massLandDenial") +
            o.list("combos").filter { it.optBoolean("massLandDenial") }.mapNotNull { it.optJSONObject("combo")?.let { c -> parseCombo(c).cards.joinToString(" + ") } },
        extraTurns = flagged("extraTurn"),
        twoCardCombos = o.list("combos").filter { it.optBoolean("definitelyTwoCard") }.mapNotNull { it.optJSONObject("combo")?.let { c -> parseCombo(c) } },
    )
}

fun minimumBracket(r: BracketResult): Int = when {
    r.gameChangers.size > 3 || r.massLandDenial.isNotEmpty() || r.extraTurns.size >= 2 -> 4
    r.gameChangers.isNotEmpty() || r.twoCardCombos.isNotEmpty() -> 3
    else -> 2
}

data class BracketIssue(val text: String, val hard: Boolean)

fun bracketIssues(r: BracketResult, target: Int, tutors: Int): List<BracketIssue> = buildList {
    val gc = r.gameChangers.size
    if (target <= 2 && gc > 0) add(BracketIssue("$gc Game Changer${if (gc == 1) "" else "s"}. Brackets 1–2 allow none.", true))
    if (target == 3 && gc > 3) add(BracketIssue("$gc Game Changers. Bracket 3 allows up to 3.", true))
    if (target <= 3 && r.massLandDenial.isNotEmpty()) add(BracketIssue("Mass land denial. Not in Brackets 1–3.", true))
    if (target <= 3 && r.extraTurns.size >= 2) add(BracketIssue("${r.extraTurns.size} extra turn cards. Brackets 1–3 don't chain extra turns.", true))
    if (target <= 2 && r.twoCardCombos.isNotEmpty()) add(BracketIssue("Two-card combos. Not in Brackets 1–2.", true))
    if (target == 3 && r.twoCardCombos.isNotEmpty()) add(BracketIssue("Two-card combos. Bracket 3 allows them only late in the game.", false))
    if (target <= 2 && tutors > 3) add(BracketIssue("$tutors tutors. Brackets 1–2 expect few.", false))
}

class Spellbook {
    private val base = "https://backend.commanderspellbook.com"

    private fun body(commanders: List<Pair<String, Int>>, main: List<Pair<String, Int>>): String {
        fun arr(list: List<Pair<String, Int>>) = JSONArray(list.map { (name, q) -> JSONObject().put("card", name).put("quantity", q) })
        return JSONObject().put("commanders", arr(commanders)).put("main", arr(main)).toString()
    }

    private suspend fun post(path: String, json: String): String = withContext(Dispatchers.IO) {
        val conn = URI(base + path).toURL().openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(json.toByteArray()) }
            val code = conn.responseCode
            if (code == 429) throw IOException("Commander Spellbook is busy. Try again in a minute.")
            if (code !in 200..299) throw IOException("Commander Spellbook error $code")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun combos(commanders: List<Pair<String, Int>>, main: List<Pair<String, Int>>): ComboResult =
        parseComboResult(post("/find-my-combos?limit=200", body(commanders, main)))

    suspend fun libraryCombos(cards: List<CardEntity>, pagesPerBatch: Int = 3): ComboResult {
        val names = cards.sortedWith(compareBy({ it.colorIdentity.length }, { it.colorIdentity }, { it.name }))
            .map { it.name }.distinct()
        val included = LinkedHashMap<String, Combo>()
        val almost = LinkedHashMap<String, Combo>()
        names.chunked(600).forEach { batch ->
            val body = body(emptyList(), batch.map { it to 1 })
            var offset = 0
            for (page in 0 until pagesPerBatch) {
                val o = JSONObject(post("/find-my-combos?limit=200&offset=$offset", body))
                val r = o.optJSONObject("results") ?: o
                r.list("included").forEach { included.putIfAbsent(it.optString("id"), parseCombo(it)) }
                r.list("almostIncluded").forEach { almost.putIfAbsent(it.optString("id"), parseCombo(it)) }
                if (o.isNull("next") || !o.has("next")) break
                offset += 200
            }
        }
        return ComboResult(included.values.toList(), almost.values.filter { it.id !in included }.toList())
    }

    suspend fun bracket(commanders: List<Pair<String, Int>>, main: List<Pair<String, Int>>): BracketResult =
        parseBracketResult(post("/estimate-bracket", body(commanders, main)))
}
