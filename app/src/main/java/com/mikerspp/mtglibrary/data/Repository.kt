package com.mikerspp.mtglibrary.data

import android.content.ContentResolver
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import com.mikerspp.mtglibrary.trade.BinderEntity
import com.mikerspp.mtglibrary.trade.StagedCardEntity
import com.mikerspp.mtglibrary.trade.StagedEntity
import com.mikerspp.mtglibrary.trade.TradeEntity
import com.mikerspp.mtglibrary.trade.TradeLineEntity
import com.mikerspp.mtglibrary.trade.WantEntity
import org.json.JSONObject

private val SCAN_LANGS = listOf("pt", "de")

class Repository(private val db: AppDatabase, private val api: Scryfall) {
    private val bg = Scryfall(background = true)
    private val dao = db.dao()

    private fun now() = System.currentTimeMillis()

    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 64)
    val changes: SharedFlow<Unit> = _changes

    private fun touched() {
        _changes.tryEmit(Unit)
    }

    fun notifyChanged() = touched()

    val wishlistHits = MutableSharedFlow<String>(extraBufferCapacity = 256)

    suspend fun isWished(oracleId: String) = tdao.want(oracleId) != null

    suspend fun restoreWish(card: CardEntity) {
        tdao.putWant(WantEntity(card.oracleId, card.id, now(), now()))
        dao.clearTombstone(Kinds.WANT, card.oracleId)
        touched()
    }

    private suspend fun fulfilWish(cardId: String) {
        val card = dao.card(cardId) ?: return
        if (tdao.want(card.oracleId) == null) return
        tdao.dropWant(card.oracleId)
        stone(Kinds.WANT, card.oracleId)
        wishlistHits.tryEmit(card.name)
    }

    private val tdao get() = db.tradeDao()

    private suspend fun stone(kind: String, key: String) {
        dao.upsertTombstone(TombstoneEntity(kind, key, now()))
        touched()
    }

    private suspend fun putEntry(e: EntryEntity) {
        dao.upsertEntry(e.copy(updatedAt = now()))
        dao.clearTombstone(Kinds.ENTRY, e.cardId)
        touched()
    }

    private suspend fun dropEntry(cardId: String) {
        dao.deleteEntry(cardId)
        stone(Kinds.ENTRY, cardId)
    }

    private suspend fun deckUid(deckId: Long): String? = dao.deck(deckId)?.uid

    private suspend fun putDeckCard(dc: DeckCardEntity) {
        dao.upsertDeckCard(dc.copy(updatedAt = now()))
        deckUid(dc.deckId)?.let { dao.clearTombstone(Kinds.DECK_CARD, deckCardKey(it, dc.oracleId, dc.board)) }
        touched()
    }

    private suspend fun dropDeckCard(deckId: Long, oracleId: String, board: String) {
        dao.deleteDeckCard(deckId, oracleId, board)
        deckUid(deckId)?.let { stone(Kinds.DECK_CARD, deckCardKey(it, oracleId, board)) }
    }

    val owned: Flow<List<OwnedCard>> = dao.owned()

    suspend fun ownedNow(): List<OwnedCard> = dao.ownedList()
    val roles: Flow<Map<String, Int>> = dao.roles().map { list -> list.associate { it.oracleId to it.roles } }
    val roleStatus = MutableStateFlow<String?>(null)
    private val roleLock = Mutex()

    suspend fun tagRoles() = roleLock.withLock {
        val fresh = dao.rolesCheckedSince(now() - ROLE_RECHECK_MS).toSet()
        val todo = dao.ownedOracleIds().filter { it !in fresh }
        if (todo.isEmpty()) return@withLock
        try {
            fetchRoleTags(bg, todo, onProgress = { done, total -> roleStatus.value = "Checking roles on Scryfall… $done/$total" }) { masks ->
                val t = now()
                dao.upsertRoles(masks.map { CardRoleEntity(it.key, it.value, t) })
            }
            roleStatus.value = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            roleStatus.value = "Some cards have no roles yet. Needs internet."
        }
    }

    fun cardFlow(id: String) = dao.cardFlow(id)
    fun entryFlow(id: String) = dao.entryFlow(id)
    fun ownedCount(oracleId: String) = dao.ownedCount(oracleId)
    fun decksWithCard(oracleId: String) = dao.decksWithCard(oracleId)
    fun deckFlow(id: Long) = dao.deckFlow(id)
    fun deckLines(id: Long) = dao.deckLines(id)
    fun deckCardsFlow(deckId: Long, oracleId: String) = dao.deckCardsFlow(deckId, oracleId)

    fun deckSummaries(): Flow<List<DeckSummary>> = combine(dao.decksFlow(), dao.allDeckLines()) { decks, rows ->
        val byDeck = rows.groupBy({ it.deckId }, { it.line })
        decks.map { d ->
            val r = DeckReport(byDeck[d.id].orEmpty(), d.format, d.commander1, d.commander2)
            DeckSummary(d.id, d.name, r.total, r.missing, d.format, r.identity, r.shared)
        }
    }

    suspend fun autocomplete(query: String) = api.autocomplete(query)
    suspend fun searchCards(query: String) = api.search(query)

    suspend fun commanderSuggestions(query: String): List<String> {
        val local = dao.ownedList().map { it.card }
            .filter { c ->
                val front = c.typeLine.substringBefore("//")
                c.name.contains(query, ignoreCase = true) && front.contains("Legendary") && front.contains("Creature")
            }
            .map { it.name }
        val remote = try {
            api.search("is:commander game:paper $query").map { it.name }
        } catch (e: java.io.IOException) {
            emptyList()
        }
        return (local + remote).distinct()
    }

    suspend fun refreshCards(ids: Collection<String>, background: Boolean = false) {
        val client = if (background) bg else api
        ids.distinct().chunked(75).forEach { chunk ->
            dao.upsertCards(client.collection(chunk.map { JSONObject().put("id", it) }))
        }
        touched()
    }
    suspend fun prints(oracleId: String) = api.prints(oracleId)

    fun ownedPrintings(oracleId: String) = dao.ownedPrintings(oracleId)

    val deckUses: Flow<Map<String, Int>> = dao.deckUses().map { l -> l.associate { it.oracleId to it.n } }

    val ownedCounts: Flow<Map<String, Int>> = owned.map { list -> list.associate { it.card.id to it.quantity + it.foilQuantity } }

    suspend fun basicLandPrints(name: String): List<CardEntity> {
        val card = api.named(name) ?: return emptyList()
        return api.prints(card.oracleId)
    }

    suspend fun addPrinting(card: CardEntity, foil: Boolean) {
        dao.upsertCard(card)
        add(card.id, chosen = true, foil = foil)
    }

    suspend fun addPrintings(batch: List<Pair<CardEntity, Int>>, foil: Boolean) = db.withTransaction {
        cacheCards(batch.map { it.first })
        batch.forEach { (card, n) -> add(card.id, n, chosen = true, foil = foil) }
    }
    suspend fun cacheCard(card: CardEntity) = dao.upsertCard(card)

    suspend fun cacheCards(cards: List<CardEntity>) {
        val known = cards.map { it.id }.chunked(500).flatMap { dao.cardsByIds(it) }.map { it.id }.toSet()
        val fresh = cards.filter { it.id !in known }
        if (fresh.isNotEmpty()) dao.upsertCards(fresh)
    }

    suspend fun entry(id: String) = dao.entry(id)

    suspend fun lookupByName(text: String): CardEntity? {
        dao.ownedByName(text)?.let { return it }
        val card = api.named(text) ?: return null
        dao.ownedByOracle(card.oracleId)?.let { return it }
        dao.upsertCard(card)
        return card
    }

    suspend fun lookupScan(name: String, set: String?, number: String?, lang: String?): Pair<CardEntity, Boolean>? {
        val foreign = lang != null && lang != "en"
        if (set != null && number != null) {
            val exact = try {
                api.printing(set, number)
            } catch (e: ScryfallBusy) {
                throw e
            } catch (e: java.io.IOException) {
                null
            }
            if (exact != null &&
                (similarity(exact.name.substringBefore(" // "), name) >= 0.6 || foreign && printedMatches(set, number, lang!!, name))
            ) {
                dao.upsertCard(exact)
                return exact to true
            }
        }
        if (foreign) foreignLookup(name, lang!!)?.let { return it to false }
        lookupByName(name)?.let { return it to false }
        if (lang == null) {
            for (l in SCAN_LANGS) foreignLookup(name, l)?.let { return it to false }
        }
        return null
    }

    private suspend fun printedMatches(set: String, number: String, lang: String, name: String): Boolean {
        val printed = try {
            api.printedName(set, number, lang)
        } catch (e: ScryfallBusy) {
            throw e
        } catch (e: java.io.IOException) {
            null
        }
        return printed != null && similarity(printed, name) >= 0.6
    }

    private suspend fun foreignLookup(name: String, lang: String): CardEntity? {
        val found = try {
            api.foreignNamed(name, lang)
        } catch (e: ScryfallBusy) {
            throw e
        } catch (e: java.io.IOException) {
            null
        } ?: return null
        dao.ownedByOracle(found.oracleId)?.let { return it }
        val english = try {
            api.printing(found.setCode, found.collectorNumber)?.takeIf { it.oracleId == found.oracleId }
        } catch (e: java.io.IOException) {
            null
        } ?: api.named(found.name) ?: return null
        dao.upsertCard(english)
        return english
    }

    suspend fun refreshAllCards() {
        dao.allCardIds().chunked(75).forEach { chunk ->
            dao.upsertCards(bg.collection(chunk.map { JSONObject().put("id", it) }))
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
            if (e != null) dropEntry(cardId)
        } else {
            putEntry(
                EntryEntity(
                    cardId = cardId,
                    quantity = normal,
                    printingChosen = (e?.printingChosen ?: false) || chosen,
                    addedAt = e?.addedAt ?: System.currentTimeMillis(),
                    foilQuantity = foils,
                )
            )
            if (n > 0) fulfilWish(cardId)
        }
        normal + foils
    }

    suspend fun removeEntry(cardId: String): EntryEntity? = db.withTransaction {
        val e = dao.entry(cardId)
        if (e != null) dropEntry(cardId)
        e
    }

    suspend fun restoreEntry(entry: EntryEntity) = db.withTransaction { putEntry(entry) }

    suspend fun setQuantity(cardId: String, q: Int, foil: Boolean = false) {
        val e = dao.entry(cardId)
        val current = if (foil) e?.foilQuantity ?: 0 else e?.quantity ?: 0
        if (q != current) add(cardId, q - current, foil = foil)
    }

    suspend fun changePrinting(fromId: String, to: CardEntity, normal: Int? = null, foil: Int? = null) = db.withTransaction {
        dao.upsertCard(to)
        val from = dao.entry(fromId) ?: return@withTransaction
        if (fromId == to.id) {
            putEntry(from.copy(printingChosen = true))
            return@withTransaction
        }
        val n = (normal ?: from.quantity).coerceIn(0, from.quantity)
        val f = (foil ?: from.foilQuantity).coerceIn(0, from.foilQuantity)
        if (n + f == 0) return@withTransaction
        val existing = dao.entry(to.id)
        if (n == from.quantity && f == from.foilQuantity) {
            dropEntry(fromId)
        } else {
            putEntry(from.copy(quantity = from.quantity - n, foilQuantity = from.foilQuantity - f))
        }
        putEntry(
            EntryEntity(
                cardId = to.id,
                quantity = n + (existing?.quantity ?: 0),
                printingChosen = true,
                addedAt = existing?.addedAt ?: from.addedAt,
                foilQuantity = f + (existing?.foilQuantity ?: 0),
            )
        )
    }

    private val priceLock = Mutex()

    suspend fun refreshPrices(progress: (Int, Int) -> Unit) = priceLock.withLock {
        val ids = (dao.ownedIds() + dao.deckCardIds() + tdao.wantCardIds()).distinct()
        val day = today()
        ids.chunked(75).forEachIndexed { i, chunk ->
            val cards = bg.collection(chunk.map { JSONObject().put("id", it) })
            val t = now()
            db.withTransaction {
                dao.upsertCards(cards)
                dao.upsertPrices(cards.map { it.pricePoint(day, t).toEntity(localAt = t) })
            }
            progress(minOf((i + 1) * 75, ids.size), ids.size)
        }
        touched()
    }

    suspend fun pricesDueToday(): Boolean = dao.lastPriceDay() != today()

    fun cardPrices(cardId: String): Flow<List<PricePoint>> = dao.cardPrices(cardId).map { l -> l.map { it.toPoint() } }

    fun priceBaselines(): Flow<Map<String, PricePoint>> = dao.priceBaselines().map { l -> l.associate { it.cardId to it.toPoint() } }

    suspend fun libraryValueHistory(money: Money): List<DayValue> {
        val usd = money == Money.USD
        val untrackedIds = dao.untrackedIds().toSet()
        val untracked = dao.ownedList().filter { it.card.id in untrackedIds }.sumOf { it.valueIn(money) }
        return valueSeries(dao.dayTotals(usd), dao.firstTotals(usd), untracked)
    }

    private suspend fun mergePrices(points: List<PricePoint>) {
        points.groupBy { it.day }.forEach { (day, list) ->
            list.chunked(500).forEach { chunk ->
                val local = dao.pricesOn(day, chunk.map { it.cardId }).associateBy { it.cardId }
                val newer = chunk.filter { p -> local[p.cardId]?.let { p.at > it.at } ?: true }
                if (newer.isNotEmpty()) dao.upsertPrices(newer.map { it.toEntity(localAt = 0) })
            }
        }
    }

    suspend fun createDeck(name: String, format: String = FORMAT_NORMAL): Long {
        val id = dao.insertDeck(DeckEntity(name = name, createdAt = now(), format = format, updatedAt = now()))
        touched()
        return id
    }

    suspend fun createDeckNamed(name: String, format: String, commanders: List<String>): Long {
        val cards = commanders.take(2).mapNotNull { lookupByName(it) }
        return db.withTransaction {
            val id = createDeck(name, format)
            cards.forEach {
                addToDeck(id, it)
                setCommander(id, it.oracleId, true)
            }
            id
        }
    }

    suspend fun duplicateDeck(id: Long): Long? = db.withTransaction {
        val d = dao.deck(id) ?: return@withTransaction null
        val copy = createDeck("${d.name} (copy)", d.format)
        dao.setCommanders(copy, d.commander1, d.commander2, now())
        dao.setBracket(copy, d.bracket, now())
        dao.deckCardsOf(id).forEach { putDeckCard(it.copy(deckId = copy)) }
        copy
    }

    suspend fun setFormat(id: Long, format: String) {
        dao.setFormat(id, format, now())
        touched()
    }

    suspend fun setBracket(id: Long, bracket: Int?) {
        dao.setBracket(id, bracket, now())
        touched()
    }

    suspend fun refreshStale() {
        refreshCards(dao.staleCardIds(), background = true)
    }

    suspend fun setCommander(deckId: Long, oracleId: String, on: Boolean) = db.withTransaction {
        val d = dao.deck(deckId) ?: return@withTransaction
        if (on) {
            when {
                d.commander1 == oracleId || d.commander2 == oracleId -> Unit
                d.commander1 == null -> dao.setCommanders(deckId, oracleId, d.commander2, now())
                else -> dao.setCommanders(deckId, d.commander1, oracleId, now())
            }
            touched()
        } else {
            dropCommander(d, oracleId)
        }
    }

    private suspend fun dropCommander(d: DeckEntity, oracleId: String) {
        when (oracleId) {
            d.commander1 -> dao.setCommanders(d.id, d.commander2, null, now())
            d.commander2 -> dao.setCommanders(d.id, d.commander1, null, now())
            else -> return
        }
        touched()
    }

    suspend fun renameDeck(id: Long, name: String) {
        dao.renameDeck(id, name, now())
        touched()
    }

    suspend fun deleteDeck(id: Long) = db.withTransaction {
        val uid = deckUid(id)
        dao.clearDeck(id)
        dao.deleteDeck(id)
        if (uid != null) stone(Kinds.DECK, uid)
    }

    suspend fun addToDeck(deckId: Long, card: CardEntity, n: Int = 1, board: String = BOARD_MAIN): Int = db.withTransaction {
        if (dao.cardsByIds(listOf(card.id)).isEmpty()) dao.upsertCard(card)
        val dc = dao.deckCard(deckId, card.oracleId, board)
        val q = (dc?.quantity ?: 0) + n
        if (q <= 0) {
            if (dc != null) dropDeckCard(deckId, card.oracleId, board)
            if (board == BOARD_MAIN) dao.deck(deckId)?.let { dropCommander(it, card.oracleId) }
        } else {
            putDeckCard(DeckCardEntity(deckId, card.oracleId, dc?.cardId ?: card.id, q, board = board))
        }
        maxOf(q, 0)
    }

    suspend fun ownedCopies(oracleId: String): Int = dao.ownedCountNow(oracleId)

    suspend fun setDeckQuantity(deckId: Long, oracleId: String, cardId: String, q: Int, board: String = BOARD_MAIN) = db.withTransaction {
        if (q <= 0) {
            dropDeckCard(deckId, oracleId, board)
            if (board == BOARD_MAIN) dao.deck(deckId)?.let { dropCommander(it, oracleId) }
        } else {
            putDeckCard(DeckCardEntity(deckId, oracleId, cardId, q, board = board))
        }
    }

    suspend fun exportCsv(resolver: ContentResolver, uri: Uri, cards: List<OwnedCard>): Int {
        withContext(Dispatchers.IO) {
            val out = resolver.openOutputStream(uri) ?: error("Cannot write file")
            out.bufferedWriter().use { writeLibraryCsv(it, cards) }
        }
        return cards.size
    }

    suspend fun importCsv(resolver: ContentResolver, uri: Uri): Pair<Int, Int> {
        val lines = withContext(Dispatchers.IO) {
            resolver.openInputStream(uri)?.bufferedReader()?.use { it.readLines() } ?: error("Cannot read file")
        }
        val (found, failed) = resolveRows(lines)
        found.forEach { (r, card) -> add(card.id, r.quantity, chosen = r.id != null || r.number != null, foil = r.foil) }
        return found.size to failed
    }

    suspend fun resolveRows(lines: List<String>) = api.resolve(parseImport(lines)) { dao.upsertCards(it) }

    suspend fun snapshot(): SyncState {
        val decks = dao.allDecks()
        val uidById = decks.associate { it.id to it.uid }
        return SyncState(
            cards = dao.allCards(),
            entries = dao.allEntries().map {
                SyncEntry(it.cardId, it.quantity, it.foilQuantity, it.printingChosen, it.addedAt, it.updatedAt)
            },
            decks = decks.map {
                SyncDeck(it.uid, it.name, it.createdAt, it.format, it.commander1, it.commander2, it.updatedAt, it.bracket)
            },
            deckCards = dao.allDeckCards().mapNotNull { dc ->
                uidById[dc.deckId]?.let { SyncDeckCard(it, dc.oracleId, dc.cardId, dc.quantity, dc.updatedAt, dc.board) }
            },
            tombstones = dao.tombstones().map { Tombstone(it.kind, it.itemKey, it.deletedAt) },
        )
    }

    suspend fun applySync(remote: SyncState) = db.withTransaction {
        val merged = mergeStates(snapshot(), remote)
        dao.upsertCards(merged.cards)

        val liveEntries = merged.entries.map { it.cardId }.toSet()
        dao.allEntries().forEach { if (it.cardId !in liveEntries) dao.deleteEntry(it.cardId) }
        merged.entries.forEach {
            dao.upsertEntry(EntryEntity(it.cardId, it.quantity, it.printingChosen, it.addedAt, it.foilQuantity, it.updatedAt))
        }

        val localDecks = dao.allDecks().associateBy { it.uid }
        val liveDecks = merged.decks.map { it.uid }.toSet()
        localDecks.values.forEach {
            if (it.uid !in liveDecks) {
                dao.clearDeck(it.id)
                dao.deleteDeck(it.id)
            }
        }
        val idByUid = HashMap<String, Long>()
        merged.decks.forEach { d ->
            val existing = localDecks[d.uid]
            if (existing == null) {
                idByUid[d.uid] = dao.insertDeck(
                    DeckEntity(
                        name = d.name,
                        createdAt = d.createdAt,
                        format = d.format,
                        commander1 = d.commander1,
                        commander2 = d.commander2,
                        uid = d.uid,
                        updatedAt = d.updatedAt,
                        bracket = d.bracket,
                    )
                )
            } else {
                dao.upsertDeck(
                    existing.copy(
                        name = d.name,
                        createdAt = d.createdAt,
                        format = d.format,
                        commander1 = d.commander1,
                        commander2 = d.commander2,
                        updatedAt = d.updatedAt,
                        bracket = d.bracket,
                    )
                )
                idByUid[d.uid] = existing.id
            }
        }

        val uidById = idByUid.entries.associate { (uid, id) -> id to uid }
        val liveDeckCards = merged.deckCards.map { it.key }.toSet()
        dao.allDeckCards().forEach { dc ->
            val uid = uidById[dc.deckId]
            if (uid == null || deckCardKey(uid, dc.oracleId, dc.board) !in liveDeckCards) dao.deleteDeckCard(dc.deckId, dc.oracleId, dc.board)
        }
        merged.deckCards.forEach { dc ->
            val id = idByUid[dc.deckUid] ?: return@forEach
            dao.upsertDeckCard(DeckCardEntity(id, dc.oracleId, dc.cardId, dc.quantity, dc.updatedAt, dc.board))
        }

        dao.clearTombstones()
        merged.tombstones.forEach { dao.upsertTombstone(TombstoneEntity(it.kind, it.key, it.deletedAt)) }
    }

    suspend fun removeEntries(ids: Collection<String>): List<EntryEntity> = db.withTransaction {
        ids.mapNotNull { id -> dao.entry(id)?.also { dropEntry(id) } }
    }

    suspend fun restoreEntries(list: List<EntryEntity>) = db.withTransaction {
        list.forEach { putEntry(it) }
    }

    suspend fun markFoil(ids: Collection<String>): List<EntryEntity> = db.withTransaction {
        ids.mapNotNull { id ->
            dao.entry(id)?.takeIf { it.quantity > 0 }?.also {
                putEntry(it.copy(quantity = 0, foilQuantity = it.foilQuantity + it.quantity))
            }
        }
    }

    suspend fun addCardsToDeck(deckId: Long, ids: Collection<String>): Int = db.withTransaction {
        val cards = ids.toList().chunked(500).flatMap { dao.cardsByIds(it) }.distinctBy { it.oracleId }
        cards.forEach { addToDeck(deckId, it) }
        cards.size
    }

    suspend fun createDeckWith(name: String, format: String, ids: Collection<String>, commanders: List<String>): Long =
        db.withTransaction {
            val id = createDeck(name, format)
            addCardsToDeck(id, ids)
            commanders.take(2).forEach { setCommander(id, it, true) }
            id
        }

    suspend fun importDeck(plan: ImportPlan, own: Boolean): Long = db.withTransaction {
        dao.upsertCards(plan.lines.map { it.card }.distinctBy { it.id })
        val id = createDeck(plan.name.ifBlank { "Imported deck" }, plan.format)
        plan.lines.groupBy { it.card.oracleId to it.board }.forEach { (key, group) ->
            addToDeck(id, group.first().card, group.sumOf { it.quantity }, key.second)
        }
        if (plan.commanderDeck) plan.commanders.forEach { setCommander(id, it, true) }
        if (own) plan.lines.filter { it.board != BOARD_MAYBE }.forEach { add(it.card.id, it.quantity, chosen = it.exact, foil = it.foil) }
        id
    }

    suspend fun cardsFor(ids: Collection<String>): List<CardEntity> = ids.toList().chunked(500).flatMap { dao.cardsByIds(it) }

    suspend fun snapshotSince(since: Long): SyncState {
        val decks = dao.allDecks()
        val uidById = decks.associate { it.id to it.uid }
        val entries = dao.entriesSince(since)
        val deckCards = dao.deckCardsSince(since).mapNotNull { dc ->
            uidById[dc.deckId]?.let { SyncDeckCard(it, dc.oracleId, dc.cardId, dc.quantity, dc.updatedAt, dc.board) }
        }
        val referenced = deckCards.map { it.deckUid }.toSet()
        val binder = tdao.binderSince(since).map { SyncBinder(it.cardId, it.quantity, it.foilQuantity, it.updatedAt) }
        val wants = tdao.wantsSince(since).map { SyncWant(it.oracleId, it.cardId, it.addedAt, it.updatedAt) }
        val trades = tdao.tradesSince(since).map { t ->
            SyncTrade(
                t.id, t.friendId, t.friendName, t.status, t.createdAt, t.closedAt, t.updatedAt,
                tdao.lines(t.id).map { SyncTradeLine(it.cardId, it.foil, it.outgoing, it.quantity) },
            )
        }
        val staged = tdao.stagedSince(since).map { st ->
            SyncStaged(
                st.id, st.name, st.createdAt, st.updatedAt,
                tdao.stagedCardsOf(st.id).map { StagedCard(it.cardId, it.quantity, it.foilQuantity) },
            )
        }
        val ids = (
            entries.map { it.cardId } + deckCards.map { it.cardId } + binder.map { it.cardId } + wants.map { it.cardId } +
                trades.flatMap { t -> t.lines.map { it.cardId } } + staged.flatMap { st -> st.cards.map { it.cardId } }
            ).distinct()
        val friendLibs = tdao.librariesSince(since).map { l ->
            SyncFriendLib(l.friendId, tdao.friend(l.friendId)?.name ?: "Friend", l.receivedAt, l.json)
        }
        return SyncState(
            friendLibs = friendLibs,
            friendIds = tdao.libraryIds(),
            prices = dao.pricesSince(since).map { it.toPoint() },
            binder = binder,
            wants = wants,
            trades = trades,
            staged = staged,
            cards = ids.chunked(500).flatMap { dao.cardsByIds(it) },
            entries = entries.map {
                SyncEntry(it.cardId, it.quantity, it.foilQuantity, it.printingChosen, it.addedAt, it.updatedAt)
            },
            decks = decks.filter { it.updatedAt > since || it.uid in referenced }.map {
                SyncDeck(it.uid, it.name, it.createdAt, it.format, it.commander1, it.commander2, it.updatedAt, it.bracket)
            },
            deckCards = deckCards,
            tombstones = dao.tombstonesSince(since).map { Tombstone(it.kind, it.itemKey, it.deletedAt) },
        )
    }

    private suspend fun stoneTime(kind: String, key: String) = dao.tombstone(kind, key)?.deletedAt ?: -1L

    suspend fun applyDelta(remote: SyncState): Int = db.withTransaction {
        var changed = 0
        if (remote.prices.isNotEmpty()) mergePrices(remote.prices)
        if (remote.cards.isNotEmpty()) {
            val local = remote.cards.map { it.id }.chunked(500).flatMap { dao.cardsByIds(it) }.associateBy { it.id }
            val newer = remote.cards.filter { c -> local[c.id]?.let { c.updatedAt > it.updatedAt } ?: true }
            if (newer.isNotEmpty()) dao.upsertCards(newer)
        }
        remote.decks.forEach { d ->
            val local = dao.deckByUid(d.uid)
            if (d.updatedAt > maxOf(local?.updatedAt ?: -1L, stoneTime(Kinds.DECK, d.uid))) {
                if (local == null) {
                    dao.insertDeck(
                        DeckEntity(
                            name = d.name,
                            createdAt = d.createdAt,
                            format = d.format,
                            commander1 = d.commander1,
                            commander2 = d.commander2,
                            uid = d.uid,
                            updatedAt = d.updatedAt,
                            bracket = d.bracket,
                        )
                    )
                } else {
                    dao.upsertDeck(
                        local.copy(
                            name = d.name,
                            createdAt = d.createdAt,
                            format = d.format,
                            commander1 = d.commander1,
                            commander2 = d.commander2,
                            updatedAt = d.updatedAt,
                            bracket = d.bracket,
                        )
                    )
                }
                dao.clearTombstone(Kinds.DECK, d.uid)
                changed++
            }
        }
        remote.entries.forEach { e ->
            val local = dao.entry(e.cardId)
            if (e.updatedAt > maxOf(local?.updatedAt ?: -1L, stoneTime(Kinds.ENTRY, e.cardId))) {
                dao.upsertEntry(EntryEntity(e.cardId, e.quantity, e.printingChosen, e.addedAt, e.foilQuantity, e.updatedAt))
                dao.clearTombstone(Kinds.ENTRY, e.cardId)
                changed++
            }
        }
        remote.deckCards.forEach { dc ->
            val deck = dao.deckByUid(dc.deckUid) ?: return@forEach
            val local = dao.deckCard(deck.id, dc.oracleId, dc.board)
            if (dc.updatedAt > maxOf(local?.updatedAt ?: -1L, stoneTime(Kinds.DECK_CARD, dc.key))) {
                dao.upsertDeckCard(DeckCardEntity(deck.id, dc.oracleId, dc.cardId, dc.quantity, dc.updatedAt, dc.board))
                dao.clearTombstone(Kinds.DECK_CARD, dc.key)
                changed++
            }
        }
        remote.binder.forEach { b ->
            val local = tdao.binder(b.cardId)
            if (b.updatedAt > maxOf(local?.updatedAt ?: -1L, stoneTime(Kinds.BINDER, b.cardId))) {
                tdao.putBinder(BinderEntity(b.cardId, b.quantity, b.foilQuantity, b.updatedAt))
                dao.clearTombstone(Kinds.BINDER, b.cardId)
                changed++
            }
        }
        remote.wants.forEach { w ->
            val local = tdao.want(w.oracleId)
            if (w.updatedAt > maxOf(local?.updatedAt ?: -1L, stoneTime(Kinds.WANT, w.oracleId))) {
                tdao.putWant(WantEntity(w.oracleId, w.cardId, w.addedAt, w.updatedAt))
                dao.clearTombstone(Kinds.WANT, w.oracleId)
                changed++
            }
        }
        remote.trades.forEach { t ->
            val local = tdao.trade(t.id)
            val localSync = local?.let {
                SyncTrade(it.id, it.friendId, it.friendName, it.status, it.createdAt, it.closedAt, it.updatedAt, emptyList())
            }
            if (tradeWins(t, localSync)) {
                tdao.putTrade(TradeEntity(t.id, t.friendId, t.friendName, t.status, t.createdAt, t.closedAt, t.updatedAt))
                if (local == null) {
                    tdao.upsertLines(t.lines.map { TradeLineEntity(t.id, it.cardId, it.foil, it.outgoing, it.quantity) })
                }
                changed++
            }
        }
        remote.staged.forEach { st ->
            val local = tdao.staged(st.id)
            if (st.updatedAt > maxOf(local?.updatedAt ?: -1L, stoneTime(Kinds.STAGED, st.id))) {
                tdao.putStaged(StagedEntity(st.id, st.name, st.createdAt, st.updatedAt))
                tdao.clearStagedCards(st.id)
                tdao.putStagedCards(st.cards.map { StagedCardEntity(st.id, it.cardId, it.quantity, it.foilQuantity) })
                dao.clearTombstone(Kinds.STAGED, st.id)
                changed++
            }
        }
        remote.tombstones.forEach { t ->
            if (t.deletedAt <= stoneTime(t.kind, t.key)) return@forEach
            when (t.kind) {
                Kinds.STAGED -> {
                    val local = tdao.staged(t.key)
                    if (local != null && t.deletedAt < local.updatedAt) return@forEach
                    if (local != null) {
                        tdao.clearStagedCards(t.key)
                        tdao.dropStaged(t.key)
                        changed++
                    }
                }
                Kinds.BINDER -> {
                    val local = tdao.binder(t.key)
                    if (local != null && t.deletedAt < local.updatedAt) return@forEach
                    if (local != null) {
                        tdao.dropBinder(t.key)
                        changed++
                    }
                }
                Kinds.WANT -> {
                    val local = tdao.want(t.key)
                    if (local != null && t.deletedAt < local.updatedAt) return@forEach
                    if (local != null) {
                        tdao.dropWant(t.key)
                        changed++
                    }
                }
                Kinds.ENTRY -> {
                    val local = dao.entry(t.key)
                    if (local != null && t.deletedAt < local.updatedAt) return@forEach
                    if (local != null) {
                        dao.deleteEntry(t.key)
                        changed++
                    }
                }
                Kinds.DECK -> {
                    val local = dao.deckByUid(t.key)
                    if (local != null && t.deletedAt < local.updatedAt) return@forEach
                    if (local != null) {
                        dao.clearDeck(local.id)
                        dao.deleteDeck(local.id)
                        changed++
                    }
                }
                Kinds.DECK_CARD -> {
                    val ref = parseDeckCardKey(t.key)
                    val deck = dao.deckByUid(ref.deckUid)
                    val local = deck?.let { dao.deckCard(it.id, ref.oracleId, ref.board) }
                    if (local != null && t.deletedAt < local.updatedAt) return@forEach
                    if (deck != null && local != null) {
                        dao.deleteDeckCard(deck.id, ref.oracleId, ref.board)
                        changed++
                    }
                }
                else -> return@forEach
            }
            dao.upsertTombstone(TombstoneEntity(t.kind, t.key, t.deletedAt))
        }
        changed
    }
}
