package com.mikerspp.mtglibrary.data

data class Collector(val set: String, val number: String, val lang: String?)

fun cleanScanName(raw: String): String? {
    val t = raw.replace(Regex("[^\\p{L}',\\- ]"), " ").replace(Regex("\\s+"), " ").trim()
    return if (t.count { it.isLetter() } >= 3) t else null
}

private val LANGS = mapOf(
    "EN" to "en", "ES" to "es", "FR" to "fr", "DE" to "de", "IT" to "it", "PT" to "pt", "JP" to "ja", "JA" to "ja",
    "KO" to "ko", "RU" to "ru", "CS" to "zhs", "CT" to "zht", "PH" to "ph",
)

private val SET_LANG = Regex("\\b([A-Z0-9]{3,5})\\s*[^A-Z0-9\\s]{0,2}\\s*(EN|ES|FR|DE|IT|PT|JP|JA|KO|RU|CS|CT|PH)\\b")
private val NUMBER_SLASH = Regex("\\b(\\d{1,4})\\s*/\\s*\\d{1,4}\\b")
private val NUMBER_PLAIN = Regex("\\b(\\d{1,4})\\b")

fun parseCollectorLine(lines: List<String>): Collector? {
    if (lines.isEmpty()) return null
    val text = lines.joinToString(" ").uppercase()
    val setMatch = SET_LANG.findAll(text).firstOrNull { m -> m.groupValues[1].any { it.isLetter() } } ?: return null
    val set = setMatch.groupValues[1]
    val withoutSet = text.removeRange(setMatch.range)
    val number = (NUMBER_SLASH.find(withoutSet) ?: NUMBER_PLAIN.find(withoutSet))?.groupValues?.get(1) ?: return null
    return Collector(set.lowercase(), number.trimStart('0').ifEmpty { "0" }, LANGS[setMatch.groupValues[2]])
}
