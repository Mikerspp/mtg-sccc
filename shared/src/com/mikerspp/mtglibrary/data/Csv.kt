package com.mikerspp.mtglibrary.data

import java.io.Writer
import org.json.JSONObject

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

fun writeLibraryCsv(w: Writer, cards: List<OwnedCard>) {
    w.write("name,set,collector_number,quantity,foil,scryfall_id,price_eur,price_usd\n")
    cards.sortedBy { it.card.name.lowercase() }.forEach { o ->
        val c = o.card
        fun row(count: Int, foil: Boolean) {
            if (count <= 0) return
            val fields = listOf(
                c.name, c.setCode, c.collectorNumber, count.toString(),
                if (foil) "foil" else "", c.id,
                c.priceIn(Money.EUR, foil)?.toString() ?: "", c.priceIn(Money.USD, foil)?.toString() ?: "",
            )
            w.write(fields.joinToString(",") { Csv.escape(it) })
            w.write("\n")
        }
        row(o.quantity, false)
        row(o.foilQuantity, true)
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

suspend fun Scryfall.resolve(
    rows: List<ImportRow>,
    store: suspend (List<CardEntity>) -> Unit,
): Pair<List<Pair<ImportRow, CardEntity>>, Int> {
    val found = ArrayList<Pair<ImportRow, CardEntity>>()
    var failed = 0
    rows.chunked(75).forEach { chunk ->
        val identifiers = chunk.map { r ->
            when {
                r.id != null -> JSONObject().put("id", r.id)
                r.set != null && r.number != null -> JSONObject().put("set", r.set).put("collector_number", r.number)
                else -> JSONObject().put("name", r.name).also { o -> if (r.set != null) o.put("set", r.set) }
            }
        }
        val cards = collection(identifiers)
        store(cards)
        val byId = cards.associateBy { it.id }
        val bySetNumber = cards.associateBy { "${it.setCode}|${it.collectorNumber}".lowercase() }
        val byName = HashMap<String, CardEntity>()
        cards.forEach {
            byName[it.name.lowercase()] = it
            byName[it.name.substringBefore(" // ").lowercase()] = it
        }
        for (r in chunk) {
            val card = when {
                r.id != null -> byId[r.id]
                r.set != null && r.number != null -> bySetNumber["${r.set}|${r.number}".lowercase()]
                else -> byName[r.name.orEmpty().lowercase()]
            }
            if (card == null) failed++ else found.add(r to card)
        }
    }
    return found to failed
}

fun stagedFrom(found: List<Pair<ImportRow, CardEntity>>): List<StagedCard> =
    found.groupBy { it.second.id }.map { (id, list) ->
        StagedCard(id, list.filter { !it.first.foil }.sumOf { it.first.quantity }, list.filter { it.first.foil }.sumOf { it.first.quantity })
    }
