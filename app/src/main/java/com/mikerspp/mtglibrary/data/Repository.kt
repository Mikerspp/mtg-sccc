package com.mikerspp.mtglibrary.data

import android.content.ContentResolver
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONObject

class Repository(private val db: AppDatabase, private val api: Scryfall) {
    private val dao = db.dao()

    val owned: Flow<List<OwnedCard>> = dao.owned()

    fun cardFlow(id: String) = dao.cardFlow(id)
    fun entryFlow(id: String) = dao.entryFlow(id)
    fun ownedCount(oracleId: String) = dao.ownedCount(oracleId)
    fun decksWithCard(oracleId: String) = dao.decksWithCard(oracleId)
    fun deckSummaries() = dao.deckSummaries()
    fun deckFlow(id: Long) = dao.deckFlow(id)
    fun deckLines(id: Long) = dao.deckLines(id)
    fun deckCardFlow(deckId: Long, oracleId: String) = dao.deckCardFlow(deckId, oracleId)

    suspend fun autocomplete(query: String) = api.autocomplete(query)
    suspend fun prints(oracleId: String) = api.prints(oracleId)
    suspend fun cacheCard(card: CardEntity) = dao.upsertCard(card)

    suspend fun lookupByName(text: String): CardEntity? {
        dao.ownedByName(text)?.let { return it }
        val card = api.named(text) ?: return null
        dao.ownedByOracle(card.oracleId)?.let { return it }
        dao.upsertCard(card)
        return card
    }

    suspend fun lookupScan(name: String, set: String?, number: String?): Pair<CardEntity, Boolean>? {
        if (set != null && number != null) {
            val exact = try {
                api.printing(set, number)
            } catch (e: java.io.IOException) {
                null
            }
            if (exact != null && similarity(exact.name.substringBefore(" // "), name) >= 0.6) {
                dao.upsertCard(exact)
                return exact to true
            }
        }
        return lookupByName(name)?.let { it to false }
    }

    suspend fun refreshAllCards() {
        dao.allCardIds().chunked(75).forEach { chunk ->
            dao.upsertCards(api.collection(chunk.map { JSONObject().put("id", it) }))
        }
    }

    suspend fun addByName(name: String): CardEntity? {
        val card = lookupByName(name) ?: return null
        add(card.id)
        return card
    }

    suspend fun add(cardId: String, n: Int = 1, chosen: Boolean = false, foil: Boolean = false): Int = db.withTransaction {
        val e = dao.entry(cardId)
        val normal = maxOf((e?.quantity ?: 0) + if (foil) 0 else n, 0)
        val foils = maxOf((e?.foilQuantity ?: 0) + if (foil) n else 0, 0)
        if (normal + foils == 0) {
            dao.deleteEntry(cardId)
        } else {
            dao.upsertEntry(
                EntryEntity(
                    cardId = cardId,
                    quantity = normal,
                    printingChosen = (e?.printingChosen ?: false) || chosen,
                    addedAt = e?.addedAt ?: System.currentTimeMillis(),
                    foilQuantity = foils,
                )
            )
        }
        normal + foils
    }

    suspend fun removeEntry(cardId: String): EntryEntity? = db.withTransaction {
        val e = dao.entry(cardId)
        if (e != null) dao.deleteEntry(cardId)
        e
    }

    suspend fun restoreEntry(entry: EntryEntity) = dao.upsertEntry(entry)

    suspend fun setQuantity(cardId: String, q: Int, foil: Boolean = false) {
        val e = dao.entry(cardId)
        val current = if (foil) e?.foilQuantity ?: 0 else e?.quantity ?: 0
        if (q != current) add(cardId, q - current, foil = foil)
    }

    suspend fun changePrinting(fromId: String, to: CardEntity) = db.withTransaction {
        dao.upsertCard(to)
        val from = dao.entry(fromId) ?: return@withTransaction
        if (fromId == to.id) {
            dao.upsertEntry(from.copy(printingChosen = true))
            return@withTransaction
        }
        val existing = dao.entry(to.id)
        dao.deleteEntry(fromId)
        dao.upsertEntry(
            EntryEntity(
                cardId = to.id,
                quantity = from.quantity + (existing?.quantity ?: 0),
                printingChosen = true,
                addedAt = from.addedAt,
                foilQuantity = from.foilQuantity + (existing?.foilQuantity ?: 0),
            )
        )
    }

    suspend fun refreshPrices(progress: (Int, Int) -> Unit) {
        val ids = (dao.ownedIds() + dao.deckCardIds()).distinct()
        ids.chunked(75).forEachIndexed { i, chunk ->
            dao.upsertCards(api.collection(chunk.map { JSONObject().put("id", it) }))
            progress(minOf((i + 1) * 75, ids.size), ids.size)
        }
    }

    suspend fun createDeck(name: String, commander: Boolean = false): Long =
        dao.insertDeck(
            DeckEntity(
                name = name,
                createdAt = System.currentTimeMillis(),
                format = if (commander) FORMAT_COMMANDER else FORMAT_NORMAL,
            )
        )

    suspend fun setCommanderFormat(id: Long, commander: Boolean) =
        dao.setFormat(id, if (commander) FORMAT_COMMANDER else FORMAT_NORMAL)

    suspend fun setCommander(deckId: Long, oracleId: String, on: Boolean) = db.withTransaction {
        val d = dao.deck(deckId) ?: return@withTransaction
        if (on) {
            when {
                d.commander1 == oracleId || d.commander2 == oracleId -> Unit
                d.commander1 == null -> dao.setCommanders(deckId, oracleId, d.commander2)
                else -> dao.setCommanders(deckId, d.commander1, oracleId)
            }
        } else {
            dropCommander(d, oracleId)
        }
    }

    private suspend fun dropCommander(d: DeckEntity, oracleId: String) {
        when (oracleId) {
            d.commander1 -> dao.setCommanders(d.id, d.commander2, null)
            d.commander2 -> dao.setCommanders(d.id, d.commander1, null)
        }
    }

    suspend fun renameDeck(id: Long, name: String) = dao.renameDeck(id, name)

    suspend fun deleteDeck(id: Long) = db.withTransaction {
        dao.clearDeck(id)
        dao.deleteDeck(id)
    }

    suspend fun addToDeck(deckId: Long, card: CardEntity, n: Int = 1): Int = db.withTransaction {
        val dc = dao.deckCard(deckId, card.oracleId)
        val q = (dc?.quantity ?: 0) + n
        if (q <= 0) {
            dao.deleteDeckCard(deckId, card.oracleId)
            dao.deck(deckId)?.let { dropCommander(it, card.oracleId) }
        } else {
            dao.upsertDeckCard(DeckCardEntity(deckId, card.oracleId, dc?.cardId ?: card.id, q))
        }
        maxOf(q, 0)
    }

    suspend fun ownedCopies(oracleId: String): Int = dao.ownedCountNow(oracleId)

    suspend fun setDeckQuantity(deckId: Long, oracleId: String, cardId: String, q: Int) = db.withTransaction {
        if (q <= 0) {
            dao.deleteDeckCard(deckId, oracleId)
            dao.deck(deckId)?.let { dropCommander(it, oracleId) }
        } else {
            dao.upsertDeckCard(DeckCardEntity(deckId, oracleId, cardId, q))
        }
    }

    suspend fun exportCsv(resolver: ContentResolver, uri: Uri): Int {
        val list = dao.ownedList().sortedBy { it.card.name.lowercase() }
        withContext(Dispatchers.IO) {
            val out = resolver.openOutputStream(uri) ?: error("Cannot write file")
            out.bufferedWriter().use { w ->
                w.write("name,set,collector_number,quantity,foil,scryfall_id,price_eur\n")
                list.forEach { o ->
                    val c = o.card
                    fun row(count: Int, foil: Boolean, price: Double?) {
                        if (count <= 0) return
                        val fields = listOf(
                            c.name, c.setCode, c.collectorNumber, count.toString(),
                            if (foil) "foil" else "", c.id, price?.toString() ?: "",
                        )
                        w.write(fields.joinToString(",") { Csv.escape(it) })
                        w.write("\n")
                    }
                    row(o.quantity, false, c.priceEur)
                    row(o.foilQuantity, true, c.priceEurFoil ?: c.priceEur)
                }
            }
        }
        return list.size
    }

    suspend fun importCsv(resolver: ContentResolver, uri: Uri): Pair<Int, Int> {
        val lines = withContext(Dispatchers.IO) {
            resolver.openInputStream(uri)?.bufferedReader()?.use { it.readLines() } ?: error("Cannot read file")
        }
        val rows = parseImport(lines)
        var ok = 0
        var failed = 0
        rows.chunked(75).forEach { chunk ->
            val identifiers = chunk.map { r ->
                when {
                    r.id != null -> JSONObject().put("id", r.id)
                    r.set != null && r.number != null -> JSONObject().put("set", r.set).put("collector_number", r.number)
                    else -> JSONObject().put("name", r.name).also { o -> if (r.set != null) o.put("set", r.set) }
                }
            }
            val cards = api.collection(identifiers)
            dao.upsertCards(cards)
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
                if (card == null) {
                    failed++
                } else {
                    add(card.id, r.quantity, chosen = r.id != null || r.number != null, foil = r.foil)
                    ok++
                }
            }
        }
        return ok to failed
    }
}
