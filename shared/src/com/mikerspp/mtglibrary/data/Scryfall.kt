package com.mikerspp.mtglibrary.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

const val USER_AGENT = "MTGLibrary/1.0 (Android)"

class ScryfallBusy : IOException("Scryfall is busy")

private fun failure(code: Int): IOException = if (code == 429) ScryfallBusy() else IOException("Scryfall error $code")

class Scryfall(private val background: Boolean = false) {
    private val base = "https://api.scryfall.com"

    private companion object {
        val lock = Mutex()
        @Volatile var last = 0L
        @Volatile var lastForeground = 0L
        @Volatile var coolUntil = 0L
        const val FOREGROUND_GAP = 100L
        const val BACKGROUND_GAP = 700L
        const val YIELD_MS = 6_000L
    }

    private fun now() = System.currentTimeMillis()

    private suspend fun waitTurn() {
        if (!background) {
            lastForeground = now()
            return
        }
        while (true) {
            val t = now()
            val pause = maxOf(lastForeground + YIELD_MS - t, coolUntil - t)
            if (pause <= 0) return
            delay(pause)
        }
    }

    private suspend fun call(url: String, body: String? = null): Pair<Int, String> {
        var attempt = 0
        while (true) {
            waitTurn()
            val (code, text, retryAfter) = lock.withLock {
                val gap = if (background) BACKGROUND_GAP else FOREGROUND_GAP
                val wait = gap - (now() - last)
                if (wait > 0) delay(wait)
                try {
                    request(url, body)
                } finally {
                    last = now()
                }
            }
            if (code != 429 || attempt >= 3) return code to text
            val pause = (retryAfter ?: (1L shl attempt)) * 1000
            coolUntil = maxOf(coolUntil, now() + maxOf(pause, 30_000L))
            delay(pause)
            attempt++
        }
    }

    private suspend fun request(url: String, body: String?): Triple<Int, String, Long?> = withContext(Dispatchers.IO) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
            if (body != null) {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            Triple(code, stream?.bufferedReader()?.use { it.readText() } ?: "", conn.getHeaderField("Retry-After")?.toLongOrNull())
        } finally {
            conn.disconnect()
        }
    }

    suspend fun named(name: String): CardEntity? {
        val (code, text) = call("$base/cards/named?fuzzy=" + enc(name))
        return when (code) {
            200 -> parseCard(JSONObject(text))
            404 -> null
            else -> throw failure(code)
        }
    }

    suspend fun getText(url: String): String {
        val (code, text) = call(url)
        if (code != 200) throw if (code == 429) ScryfallBusy() else IOException("Download failed ($code)")
        return text
    }

    suspend fun printing(set: String, number: String): CardEntity? {
        val (code, text) = call("$base/cards/${enc(set.lowercase())}/${enc(number)}")
        return when (code) {
            200 -> parseCard(JSONObject(text))
            404 -> null
            else -> throw failure(code)
        }
    }

    suspend fun printedName(set: String, number: String, lang: String): String? {
        val (code, text) = call("$base/cards/${enc(set.lowercase())}/${enc(number)}/${enc(lang)}")
        return when (code) {
            200 -> printedName(JSONObject(text))
            404 -> null
            else -> throw failure(code)
        }
    }

    suspend fun foreignNamed(name: String, lang: String): CardEntity? {
        val words = name.replace('-', ' ').trim()
        if (words.isEmpty()) return null
        val (code, text) = call("$base/cards/search?include_multilingual=true&unique=prints&q=" + enc("lang:$lang $words"))
        if (code == 404) return null
        if (code != 200) throw failure(code)
        val data = JSONObject(text).getJSONArray("data")
        val best = (0 until data.length()).map { data.getJSONObject(it) }
            .maxByOrNull { similarity(printedName(it), name) } ?: return null
        return if (similarity(printedName(best), name) >= 0.6) parseCard(best) else null
    }

    suspend fun autocomplete(query: String): List<String> {
        if (query.length < 2) return emptyList()
        val (code, text) = call("$base/cards/autocomplete?q=" + enc(query))
        if (code != 200) return emptyList()
        return JSONObject(text).getJSONArray("data").strings()
    }

    suspend fun prints(oracleId: String): List<CardEntity> {
        val out = ArrayList<CardEntity>()
        var url: String? = "$base/cards/search?order=released&dir=desc&unique=prints&q=" + enc("oracleid:$oracleId game:paper")
        var pages = 0
        while (url != null && pages < 20) {
            val (code, text) = call(url)
            if (code == 404) break
            if (code != 200) throw failure(code)
            val page = JSONObject(text)
            val data = page.getJSONArray("data")
            for (i in 0 until data.length()) out.add(parseCard(data.getJSONObject(i)))
            url = if (page.optBoolean("has_more")) page.str("next_page") else null
            pages++
        }
        return out
    }

    suspend fun taggedAmong(tag: String, oracleIds: List<String>): Set<String> {
        if (oracleIds.isEmpty()) return emptySet()
        val q = "otag:$tag (" + oracleIds.joinToString(" or ") { "oracleid:$it" } + ")"
        val (code, text) = call("$base/cards/search?unique=cards&q=" + enc(q))
        if (code == 404) return emptySet()
        if (code != 200) throw failure(code)
        val data = JSONObject(text).getJSONArray("data")
        return (0 until data.length()).mapNotNull { i ->
            val o = data.getJSONObject(i)
            o.str("oracle_id") ?: o.optJSONArray("card_faces")?.optJSONObject(0)?.str("oracle_id")
        }.toSet()
    }

    suspend fun search(query: String): List<CardEntity> {
        val (code, text) = call("$base/cards/search?order=name&q=" + enc(query))
        return when (code) {
            200 -> JSONObject(text).getJSONArray("data").let { data -> (0 until data.length()).map { parseCard(data.getJSONObject(it)) } }
            404 -> emptyList()
            else -> throw failure(code)
        }
    }

    suspend fun collection(identifiers: List<JSONObject>): List<CardEntity> {
        val body = JSONObject().put("identifiers", JSONArray(identifiers)).toString()
        val (code, text) = call("$base/cards/collection", body)
        if (code != 200) throw failure(code)
        val data = JSONObject(text).getJSONArray("data")
        return (0 until data.length()).map { parseCard(data.getJSONObject(it)) }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}

private fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key)

private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }

private fun printedName(o: JSONObject): String =
    (o.str("printed_name") ?: o.optJSONArray("card_faces")?.optJSONObject(0)?.str("printed_name") ?: o.optString("name"))
        .substringBefore(" // ")

fun parseCard(o: JSONObject): CardEntity {
    val faces = o.optJSONArray("card_faces")
    val front = faces?.optJSONObject(0)
    val faceList = if (faces == null) emptyList() else (0 until faces.length()).map { faces.getJSONObject(it) }
    val images = o.optJSONObject("image_uris") ?: front?.optJSONObject("image_uris")
    val prices = o.optJSONObject("prices")
    val colors = o.optJSONArray("colors")?.strings()
        ?: faceList.flatMap { it.optJSONArray("colors")?.strings() ?: emptyList() }.distinct()
    val mana = o.str("mana_cost")?.takeIf { it.isNotEmpty() }
        ?: faceList.mapNotNull { it.str("mana_cost")?.takeIf { m -> m.isNotEmpty() } }.joinToString(" // ")
    val id = o.getString("id")
    return CardEntity(
        id = id,
        oracleId = o.str("oracle_id") ?: front?.str("oracle_id") ?: id,
        name = o.optString("name"),
        setCode = o.optString("set"),
        setName = o.optString("set_name"),
        collectorNumber = o.optString("collector_number"),
        rarity = o.optString("rarity"),
        manaCost = mana,
        cmc = o.optDouble("cmc", 0.0).let { if (it.isNaN()) 0.0 else it },
        typeLine = o.str("type_line") ?: front?.str("type_line") ?: "",
        colors = colors.sortedBy { "WUBRG".indexOf(it) }.joinToString(""),
        colorIdentity = (o.optJSONArray("color_identity")?.strings() ?: emptyList()).sortedBy { "WUBRG".indexOf(it) }.joinToString(""),
        imageSmall = images?.str("small"),
        imageNormal = images?.str("normal"),
        priceEur = prices?.str("eur")?.toDoubleOrNull(),
        priceEurFoil = (prices?.str("eur_foil") ?: prices?.str("eur_etched"))?.toDoubleOrNull(),
        releasedAt = o.optString("released_at"),
        updatedAt = System.currentTimeMillis(),
        legalities = encodeLegalities(o.optJSONObject("legalities")),
        backImage = if (o.has("image_uris")) "" else faceList.getOrNull(1)?.optJSONObject("image_uris")?.str("normal") ?: "",
        oracleText = o.str("oracle_text") ?: faceList.mapNotNull { it.str("oracle_text") }.joinToString("\n//\n"),
        keywords = o.optJSONArray("keywords")?.strings()?.joinToString(",") ?: "",
        edhrecRank = if (o.has("edhrec_rank") && !o.isNull("edhrec_rank")) o.optInt("edhrec_rank") else null,
        priceUsd = prices?.str("usd")?.toDoubleOrNull(),
        priceUsdFoil = (prices?.str("usd_foil") ?: prices?.str("usd_etched"))?.toDoubleOrNull(),
        power = o.str("power") ?: front?.str("power") ?: "",
        toughness = o.str("toughness") ?: front?.str("toughness") ?: "",
    )
}

private fun encodeLegalities(o: JSONObject?): String {
    if (o == null) return ""
    return DeckFormat.entries.filter { it.checked }.joinToString(",") { f ->
        val code = when (o.optString(f.id)) {
            "legal" -> 'l'
            "banned" -> 'b'
            "restricted" -> 'r'
            else -> 'n'
        }
        "${f.id}:$code"
    }
}
