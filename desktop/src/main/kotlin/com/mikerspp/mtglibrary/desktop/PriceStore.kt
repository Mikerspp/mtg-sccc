package com.mikerspp.mtglibrary.desktop

import com.mikerspp.mtglibrary.data.baselineFor
import com.mikerspp.mtglibrary.data.PricePoint
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.NavigableMap
import java.util.TreeMap

class PriceStore(dir: File) {
    private val file = File(dir, "price-history.csv")
    private val byDay = HashMap<String, HashMap<String, PricePoint>>()
    private val byCard = HashMap<String, TreeMap<String, PricePoint>>()
    val version = MutableStateFlow(0)

    init {
        load()
    }

    private fun load() {
        if (!file.exists()) return
        var lines = 0
        runCatching {
            file.forEachLine(Charsets.UTF_8) { line ->
                lines++
                parse(line)?.let { put(it) }
            }
        }
        val points = byDay.values.sumOf { it.size }
        if (lines > points * 1.3 + 100) rewrite()
    }

    private fun parse(line: String): PricePoint? {
        val f = line.split(",")
        if (f.size < 7) return null
        fun d(i: Int) = f[i].takeIf { it.isNotEmpty() }?.toDoubleOrNull()
        return PricePoint(f[1], f[0], d(2), d(3), d(4), d(5), f[6].toLongOrNull() ?: 0L)
    }

    private fun line(p: PricePoint) =
        listOf(p.day, p.cardId, p.eur, p.eurFoil, p.usd, p.usdFoil, p.at).joinToString(",") { it?.toString() ?: "" }

    private fun put(p: PricePoint) {
        byDay.getOrPut(p.day) { HashMap() }[p.cardId] = p
        byCard.getOrPut(p.cardId) { TreeMap() }[p.day] = p
    }

    private fun rewrite() {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.bufferedWriter(Charsets.UTF_8).use { w ->
            byDay.values.forEach { day -> day.values.forEach { w.write(line(it)); w.write("\n") } }
        }
        tmp.copyTo(file, overwrite = true)
        tmp.delete()
    }

    @Synchronized
    fun merge(points: List<PricePoint>): Set<String> {
        val fresh = points.filter { p -> byDay[p.day]?.get(p.cardId)?.let { p.at > it.at } ?: true }
        if (fresh.isEmpty()) return emptySet()
        fresh.forEach { put(it) }
        file.appendText(fresh.joinToString("") { line(it) + "\n" }, Charsets.UTF_8)
        version.value++
        return fresh.map { it.day }.toSet()
    }

    @Synchronized
    fun onDays(days: Collection<String>): List<PricePoint> = days.flatMap { byDay[it]?.values.orEmpty() }

    @Synchronized
    fun all(): List<PricePoint> = byDay.values.flatMap { it.values }

    @Synchronized
    fun card(cardId: String): List<PricePoint> = byCard[cardId]?.values?.toList().orEmpty()

    @Synchronized
    fun history(cardId: String): NavigableMap<String, PricePoint>? = byCard[cardId]?.let { TreeMap(it) }

    @Synchronized
    fun baseline(cardId: String, day: String): PricePoint? = byCard[cardId]?.let { baselineFor(it, day) }

    @Synchronized
    fun days(): List<String> = byDay.keys.sorted()

    @Synchronized
    fun lastDay(): String? = byDay.keys.maxOrNull()
}
