package com.mikerspp.mtglibrary.data

object Csv {
    fun escape(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' }) "\"" + value.replace("\"", "\"\"") + "\"" else value

    fun parseLine(line: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        quoted = false
                    }
                } else {
                    sb.append(c)
                }
            } else {
                when (c) {
                    '"' -> quoted = true
                    ',' -> {
                        out.add(sb.toString())
                        sb.clear()
                    }
                    else -> sb.append(c)
                }
            }
            i++
        }
        out.add(sb.toString())
        return out
    }
}

data class ImportRow(val id: String?, val name: String?, val set: String?, val number: String?, val quantity: Int, val foil: Boolean)

fun parseImport(lines: List<String>): List<ImportRow> {
    if (lines.isEmpty()) return emptyList()
    val header = Csv.parseLine(lines.first().removePrefix("﻿")).map { it.trim().lowercase() }
    fun col(vararg names: String) = header.indexOfFirst { it in names }
    val idCol = col("scryfall_id", "scryfall id", "id")
    val nameCol = col("name", "card name", "card")
    val setCol = col("set", "set_code", "set code")
    val numCol = col("collector_number", "collector number", "number", "cn")
    val qtyCol = col("quantity", "qty", "count", "amount")
    val foilCol = col("foil", "finish", "printing", "foil/variant")
    return lines.drop(1).filter { it.isNotBlank() }.mapNotNull { line ->
        val f = Csv.parseLine(line)
        fun get(i: Int) = f.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() }
        val row = ImportRow(
            id = get(idCol),
            name = get(nameCol),
            set = get(setCol)?.lowercase(),
            number = get(numCol),
            quantity = get(qtyCol)?.toIntOrNull() ?: 1,
            foil = (get(foilCol)?.lowercase() ?: "") in setOf("foil", "true", "yes", "y", "1", "etched"),
        )
        if (row.quantity > 0 && (row.id != null || row.name != null || (row.set != null && row.number != null))) row else null
    }
}
