@file:OptIn(FlowPreview::class)

package com.mikerspp.mtglibrary.desktop

import kotlinx.coroutines.flow.combine
import com.mikerspp.mtglibrary.data.addedDay
import com.mikerspp.mtglibrary.data.BOARD_MAIN
import com.mikerspp.mtglibrary.data.BOARD_MAYBE
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.writeLibraryCsv
import com.mikerspp.mtglibrary.data.DeckImportService
import com.mikerspp.mtglibrary.data.DeckLine
import com.mikerspp.mtglibrary.data.DeckReport
import com.mikerspp.mtglibrary.data.ImportPlan
import com.mikerspp.mtglibrary.data.FORMAT_COMMANDER
import com.mikerspp.mtglibrary.data.OwnedCard
import com.mikerspp.mtglibrary.data.STATUS_CANCELLED
import com.mikerspp.mtglibrary.data.STATUS_DONE
import com.mikerspp.mtglibrary.data.STATUS_PENDING
import com.mikerspp.mtglibrary.data.Scryfall
import com.mikerspp.mtglibrary.data.Spellbook
import com.mikerspp.mtglibrary.data.SyncBinder
import com.mikerspp.mtglibrary.data.SyncStaged
import com.mikerspp.mtglibrary.data.SyncWant
import com.mikerspp.mtglibrary.data.lockedByCard
import com.mikerspp.mtglibrary.data.SyncCodec
import com.mikerspp.mtglibrary.data.SyncDeck
import com.mikerspp.mtglibrary.data.SyncDeckCard
import com.mikerspp.mtglibrary.data.SyncEntry
import com.mikerspp.mtglibrary.data.SyncState
import com.mikerspp.mtglibrary.data.deckCardKey
import com.mikerspp.mtglibrary.data.mergeStates
import com.mikerspp.mtglibrary.data.parseImport
import kotlinx.coroutines.CancellationException
import com.mikerspp.mtglibrary.data.resolve
import com.mikerspp.mtglibrary.data.stagedFrom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import com.mikerspp.mtglibrary.data.ROLE_RECHECK_MS
import com.mikerspp.mtglibrary.data.DayValue
import com.mikerspp.mtglibrary.data.Money
import com.mikerspp.mtglibrary.data.PricePoint
import com.mikerspp.mtglibrary.data.libraryHistory
import com.mikerspp.mtglibrary.data.pricePoint
import com.mikerspp.mtglibrary.data.today
import com.mikerspp.mtglibrary.data.similarity
import com.mikerspp.mtglibrary.data.fetchRoleTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class DeckInfo(
    val uid: String,
    val name: String,
    val format: String,
    val commander1: String?,
    val commander2: String?,
    val total: Int,
    val missing: Int,
    val identity: String,
    val shared: Int,
) {
    val isCommander: Boolean get() = format == FORMAT_COMMANDER
}

class DesktopRepository(dir: File, private val scope: CoroutineScope) {
    private val api = Scryfall()
    private val bg = Scryfall(background = true)
    val importService = DeckImportService(api)
    val spellbook = Spellbook()
    private val file = File(dir, "library.json")
    private val seqFile = File(dir, "sync-seq.json")
    private var saveJob: Job? = null

    val lib = MutableStateFlow(load())
    val prices = PriceStore(dir)
    val friends = FriendStore(dir)

    private val rolesFile = File(dir, "roles.json")
    private val roleChecked = HashMap<String, Long>()
    val roles = MutableStateFlow(loadRoles())
    val roleStatus = MutableStateFlow<String?>(null)
    private val roleLock = Mutex()

    private fun loadRoles(): Map<String, Int> = runCatching {
        if (!rolesFile.exists()) return@runCatching emptyMap()
        val o = JSONObject(rolesFile.readText(Charsets.UTF_8))
        o.keySet().associateWith { k ->
            val a = o.getJSONArray(k)
            roleChecked[k] = a.optLong(1)
            a.optInt(0)
        }
    }.getOrDefault(emptyMap())

    private fun saveRoles() {
        val o = JSONObject()
        roles.value.forEach { (k, v) -> o.put(k, JSONArray().put(v).put(roleChecked[k] ?: 0L)) }
        writeAtomically(rolesFile, o.toString())
    }

    suspend fun tagRoles() = roleLock.withLock {
        val cutoff = now() - ROLE_RECHECK_MS
        val l = lib.value
        val todo = l.entries.keys.mapNotNull { l.cards[it]?.oracleId }.distinct().filter { (roleChecked[it] ?: 0L) <= cutoff }
        if (todo.isEmpty()) return@withLock
        try {
            fetchRoleTags(bg, todo, onProgress = { done, total -> roleStatus.value = "Checking roles on Scryfall… $done/$total" }) { masks ->
                val t = now()
                masks.keys.forEach { roleChecked[it] = t }
                roles.update { it + masks }
                withContext(Dispatchers.IO) { saveRoles() }
            }
            roleStatus.value = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            roleStatus.value = "Some cards have no roles yet. Needs internet."
        }
    }

    init {
        scope.launch {
            lib.map { it.entries.keys }.distinctUntilChanged().debounce(4_000).collectLatest { tagRoles() }
        }
        scope.launch {
            delay(15_000)
            while (true) {
                if (prices.lastDay() != today()) {
                    try {
                        refreshPrices { _, _ -> }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Unit
                    }
                }
                delay(60 * 60 * 1000L)
            }
        }
    }

    val owned: StateFlow<List<OwnedCard>> = lib
        .map { l ->
            l.entries.values.mapNotNull { e ->
                l.cards[e.cardId]?.let { OwnedCard(it, e.quantity, e.foilQuantity, e.printingChosen, e.addedAt) }
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val decks: StateFlow<List<DeckInfo>> = lib
        .map { summaries(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val locked: StateFlow<Map<String, Int>> = lib
        .map { lockedByCard(it.trades.values) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    val priceBaselines: StateFlow<Map<String, PricePoint>> = combine(lib, prices.version) { l, _ ->
        l.entries.values.mapNotNull { e -> prices.baseline(e.cardId, addedDay(e.addedAt))?.let { e.cardId to it } }.toMap()
    }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun deckLines(uid: String): Flow<List<DeckLine>> = lib.map { lines(it, uid) }.flowOn(Dispatchers.Default)

    private fun now() = System.currentTimeMillis()

    private fun load(): Lib = try {
        if (file.exists()) {
            SyncCodec.decode(file.readText(Charsets.UTF_8))
                .toLib(if (seqFile.exists()) seqFile.readText(Charsets.UTF_8) else null)
        } else {
            Lib()
        }
    } catch (e: Exception) {
        file.copyTo(File(file.parentFile, "library.broken-${now()}.json"), overwrite = true)
        Lib()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch(Dispatchers.IO) {
            delay(400)
            save()
        }
    }

    @Synchronized
    private fun save() {
        val snapshot = lib.value
        writeAtomically(file, SyncCodec.encode(snapshot.toState()))
        writeAtomically(seqFile, snapshot.seqJson())
    }

    fun flush() {
        saveJob?.cancel()
        save()
    }

    private fun mutate(change: (Lib) -> Lib) {
        lib.update(change)
        scheduleSave()
    }

    private fun ownedCounts(l: Lib): Map<String, Int> {
        val out = HashMap<String, Int>()
        l.entries.values.forEach { e ->
            val oracle = l.cards[e.cardId]?.oracleId ?: return@forEach
            out[oracle] = (out[oracle] ?: 0) + e.quantity + e.foilQuantity
        }
        return out
    }

    private fun deckCounts(l: Lib): Map<String, Int> {
        val out = HashMap(ownedCounts(l))
        lockedByCard(l.trades.values).forEach { (cardId, q) ->
            val oracle = l.cards[cardId]?.oracleId ?: return@forEach
            out[oracle] = maxOf((out[oracle] ?: 0) - q, 0)
        }
        return out
    }

    private fun ownedPrinting(l: Lib): Map<String, CardEntity> {
        val best = HashMap<String, Pair<CardEntity, Int>>()
        l.entries.values.forEach { e ->
            val card = l.cards[e.cardId] ?: return@forEach
            val count = e.quantity + e.foilQuantity
            val current = best[card.oracleId]
            if (current == null || count > current.second) best[card.oracleId] = card to count
        }
        return best.mapValues { it.value.first }
    }

    private fun summaries(l: Lib): List<DeckInfo> {
        val all = allLines(l)
        return l.decks.values.map { d ->
            val r = DeckReport(all[d.uid].orEmpty(), d.format, d.commander1, d.commander2)
            DeckInfo(
                uid = d.uid,
                name = d.name,
                format = d.format,
                commander1 = d.commander1,
                commander2 = d.commander2,
                total = r.total,
                missing = r.missing,
                identity = r.identity,
                shared = r.shared,
            )
        }.sortedBy { it.name.lowercase() }
    }

    private fun allLines(l: Lib, only: String? = null): Map<String, List<DeckLine>> {
        val counts = deckCounts(l)
        val printing = ownedPrinting(l)
        val needed = HashMap<String, Int>()
        l.deckCards.values.forEach { if (it.board != BOARD_MAYBE) needed[it.oracleId] = (needed[it.oracleId] ?: 0) + it.quantity }
        return l.deckCards.values.filter { only == null || it.deckUid == only }.mapNotNull { dc ->
            val card = printing[dc.oracleId] ?: l.cards[dc.cardId] ?: return@mapNotNull null
            dc.deckUid to DeckLine(card, dc.quantity, counts[dc.oracleId] ?: 0, dc.board, needed[dc.oracleId] ?: 0)
        }.groupBy({ it.first }, { it.second })
    }

    private fun lines(l: Lib, uid: String): List<DeckLine> = allLines(l, uid)[uid].orEmpty()

    fun ownedCopies(oracleId: String): Int = ownedCounts(lib.value)[oracleId] ?: 0

    fun cacheCard(card: CardEntity) = mutate { it.putCard(card) }

    fun add(cardId: String, n: Int = 1, chosen: Boolean = false, foil: Boolean = false): Int {
        var result = 0
        val t = now()
        mutate { l ->
            val e = l.entries[cardId]
            val normal = maxOf((e?.quantity ?: 0) + if (foil) 0 else n, 0)
            val foils = maxOf((e?.foilQuantity ?: 0) + if (foil) n else 0, 0)
            result = normal + foils
            if (result == 0) {
                if (e != null) l.dropEntry(cardId, t) else l
            } else {
                l.putEntry(SyncEntry(cardId, normal, foils, (e?.printingChosen ?: false) || chosen, e?.addedAt ?: t, t))
            }
        }
        if (n > 0 && result > 0) fulfilWish(cardId)
        return result
    }

    val wishlistHits = MutableSharedFlow<String>(extraBufferCapacity = 256)

    private fun fulfilWish(cardId: String) {
        val l = lib.value
        val card = l.cards[cardId] ?: return
        if (card.oracleId !in l.wants) return
        removeWant(card.oracleId)
        wishlistHits.tryEmit(card.name)
    }

    fun setQuantity(cardId: String, q: Int, foil: Boolean = false) {
        val e = lib.value.entries[cardId]
        val current = if (foil) e?.foilQuantity ?: 0 else e?.quantity ?: 0
        if (q != current) add(cardId, q - current, foil = foil)
    }

    fun removeEntry(cardId: String) {
        val t = now()
        mutate { if (cardId in it.entries) it.dropEntry(cardId, t) else it }
    }

    fun changePrinting(fromId: String, to: CardEntity, normal: Int? = null, foil: Int? = null) {
        val t = now()
        mutate { l0 ->
            val l = l0.putCard(to)
            val from = l.entries[fromId] ?: return@mutate l
            if (fromId == to.id) return@mutate l.putEntry(from.copy(printingChosen = true, updatedAt = t))
            val n = (normal ?: from.quantity).coerceIn(0, from.quantity)
            val f = (foil ?: from.foilQuantity).coerceIn(0, from.foilQuantity)
            if (n + f == 0) return@mutate l
            val existing = l.entries[to.id]
            val rest = if (n == from.quantity && f == from.foilQuantity) {
                l.dropEntry(fromId, t)
            } else {
                l.putEntry(from.copy(quantity = from.quantity - n, foilQuantity = from.foilQuantity - f, updatedAt = t))
            }
            rest.putEntry(
                SyncEntry(
                    cardId = to.id,
                    quantity = n + (existing?.quantity ?: 0),
                    foilQuantity = f + (existing?.foilQuantity ?: 0),
                    printingChosen = true,
                    addedAt = existing?.addedAt ?: from.addedAt,
                    updatedAt = t,
                )
            )
        }
    }

    suspend fun lookupScan(name: String, set: String?, number: String?): Pair<CardEntity, Boolean>? {
        if (set != null && number != null) {
            val exact = runCatching { withContext(Dispatchers.IO) { api.printing(set, number) } }.getOrNull()
            val front = exact?.name?.substringBefore(" // ")
            if (exact != null && front != null &&
                (similarity(front, name) >= 0.6 || name.length >= 5 && front.startsWith(name, ignoreCase = true))
            ) {
                cacheCard(exact)
                return exact to true
            }
        }
        return lookupByName(name)?.let { it to false }
    }

    suspend fun lookupByName(name: String): CardEntity? {
        val l = lib.value
        val ownedIds = l.entries.keys
        l.cards.values.filter { it.id in ownedIds && it.name.equals(name, ignoreCase = true) }
            .maxByOrNull { l.entries[it.id]?.let { e -> e.quantity + e.foilQuantity } ?: 0 }
            ?.let { return it }
        val card = withContext(Dispatchers.IO) { api.named(name) } ?: return null
        ownedPrinting(l)[card.oracleId]?.let { return it }
        cacheCard(card)
        return card
    }

    suspend fun addByName(name: String): CardEntity? {
        val card = lookupByName(name) ?: return null
        add(card.id)
        return card
    }

    suspend fun autocomplete(query: String): List<String> = withContext(Dispatchers.IO) { api.autocomplete(query) }

    suspend fun searchCards(query: String): List<CardEntity> = withContext(Dispatchers.IO) { api.search(query) }

    suspend fun commanderSuggestions(query: String): List<String> {
        val local = owned.value.map { it.card }
            .filter { c ->
                val front = c.typeLine.substringBefore("//")
                c.name.contains(query, ignoreCase = true) && front.contains("Legendary") && front.contains("Creature")
            }
            .map { it.name }
        val remote = try {
            searchCards("is:commander game:paper $query").map { it.name }
        } catch (e: java.io.IOException) {
            emptyList()
        }
        return (local + remote).distinct()
    }

    suspend fun refreshCards(ids: Collection<String>) {
        ids.distinct().chunked(75).forEach { chunk ->
            val cards = withContext(Dispatchers.IO) { api.collection(chunk.map { JSONObject().put("id", it) }) }
            mutate { it.putCards(cards) }
        }
    }

    suspend fun prints(oracleId: String): List<CardEntity> = withContext(Dispatchers.IO) { api.prints(oracleId) }

    suspend fun basicLandPrints(name: String): List<CardEntity> = withContext(Dispatchers.IO) {
        api.named(name)?.let { api.prints(it.oracleId) }.orEmpty()
    }

    fun addPrinting(card: CardEntity, foil: Boolean) {
        cacheCard(card)
        add(card.id, chosen = true, foil = foil)
    }

    fun addPrintings(batch: List<Pair<CardEntity, Int>>, foil: Boolean) {
        mutate { l -> l.putCards(batch.map { it.first }.filter { it.id !in l.cards }) }
        batch.forEach { (card, n) -> add(card.id, n, chosen = true, foil = foil) }
    }

    private val priceLock = Mutex()

    suspend fun refreshPrices(progress: (Int, Int) -> Unit) = priceLock.withLock {
        val l = lib.value
        val ids = (l.entries.keys + l.deckCards.values.map { it.cardId } + l.wants.values.map { it.cardId }).distinct()
        val day = today()
        ids.chunked(75).forEachIndexed { i, chunk ->
            val cards = withContext(Dispatchers.IO) { bg.collection(chunk.map { JSONObject().put("id", it) }) }
            val t = now()
            val days = withContext(Dispatchers.IO) { prices.merge(cards.map { it.pricePoint(day, t) }) }
            mutate { it.putCards(cards).touchPrices(days) }
            progress(minOf((i + 1) * 75, ids.size), ids.size)
        }
    }

    fun cardPrices(cardId: String): Flow<List<PricePoint>> = prices.version.map { prices.card(cardId) }.flowOn(Dispatchers.Default)

    fun libraryValueHistory(money: Money): List<DayValue> = libraryHistory(owned.value, prices.days(), prices::history, money)

    fun createDeck(name: String, format: String): String {
        val t = now()
        val uid = UUID.randomUUID().toString()
        mutate { it.putDeck(SyncDeck(uid, name, t, format, null, null, t)) }
        return uid
    }

    suspend fun createDeckNamed(name: String, format: String, commanders: List<String>): String {
        val cards = commanders.take(2).mapNotNull { lookupByName(it) }
        val uid = createDeck(name, format)
        cards.forEach {
            addToDeck(uid, it)
            setCommander(uid, it.oracleId, true)
        }
        return uid
    }

    fun duplicateDeck(uid: String): String? {
        val d = lib.value.decks[uid] ?: return null
        val t = now()
        val copy = UUID.randomUUID().toString()
        mutate { l ->
            l.deckCards.values.filter { it.deckUid == uid }.fold(
                l.putDeck(d.copy(uid = copy, name = "${d.name} (copy)", createdAt = t, updatedAt = t))
            ) { acc, dc -> acc.putDeckCard(dc.copy(deckUid = copy, updatedAt = t)) }
        }
        return copy
    }

    private fun updateDeck(uid: String, change: (SyncDeck) -> SyncDeck) {
        val t = now()
        mutate { l -> l.decks[uid]?.let { l.putDeck(change(it).copy(updatedAt = t)) } ?: l }
    }

    fun renameDeck(uid: String, name: String) = updateDeck(uid) { it.copy(name = name) }

    fun setFormat(uid: String, format: String) = updateDeck(uid) { it.copy(format = format) }

    fun setBracket(uid: String, bracket: Int?) = updateDeck(uid) { it.copy(bracket = bracket) }

    suspend fun refreshStale() = refreshCards(lib.value.cards.values.filter { it.legalities.isEmpty() || it.power == null }.map { it.id })

    fun setCommander(uid: String, oracleId: String, on: Boolean) = updateDeck(uid) { d ->
        if (on) {
            when {
                d.commander1 == oracleId || d.commander2 == oracleId -> d
                d.commander1 == null -> d.copy(commander1 = oracleId)
                else -> d.copy(commander2 = oracleId)
            }
        } else {
            dropCommander(d, oracleId)
        }
    }

    private fun dropCommander(d: SyncDeck, oracleId: String): SyncDeck = when (oracleId) {
        d.commander1 -> d.copy(commander1 = d.commander2, commander2 = null)
        d.commander2 -> d.copy(commander2 = null)
        else -> d
    }

    fun deleteDeck(uid: String) {
        val t = now()
        mutate { it.dropDeck(uid, t) }
    }

    fun addToDeck(uid: String, card: CardEntity, n: Int = 1, board: String = BOARD_MAIN): Int {
        val current = lib.value.deckCards[deckCardKey(uid, card.oracleId, board)]
        val q = (current?.quantity ?: 0) + n
        setDeckQuantity(uid, card.oracleId, current?.cardId ?: card.id, q, card, board)
        return maxOf(q, 0)
    }

    fun setDeckQuantity(uid: String, oracleId: String, cardId: String, q: Int, card: CardEntity? = null, board: String = BOARD_MAIN) {
        val t = now()
        val key = deckCardKey(uid, oracleId, board)
        mutate { l0 ->
            val l = if (card != null) l0.putCard(card) else l0
            if (q <= 0) {
                val dropped = if (key in l.deckCards) l.dropDeckCard(key, t) else l
                val deck = dropped.decks[uid]
                if (board == BOARD_MAIN && deck != null && (deck.commander1 == oracleId || deck.commander2 == oracleId)) {
                    dropped.putDeck(dropCommander(deck, oracleId).copy(updatedAt = t))
                } else {
                    dropped
                }
            } else {
                l.putDeckCard(SyncDeckCard(uid, oracleId, cardId, q, t, board))
            }
        }
    }

    fun removeEntries(ids: Collection<String>): List<SyncEntry> {
        val before = ids.mapNotNull { lib.value.entries[it] }
        val t = now()
        mutate { l -> ids.fold(l) { acc, id -> if (id in acc.entries) acc.dropEntry(id, t) else acc } }
        return before
    }

    fun restoreEntries(list: List<SyncEntry>) {
        val t = now()
        mutate { l -> list.fold(l) { acc, e -> acc.putEntry(e.copy(updatedAt = t)) } }
    }

    fun markFoil(ids: Collection<String>): List<SyncEntry> {
        val before = ids.mapNotNull { lib.value.entries[it] }.filter { it.quantity > 0 }
        val t = now()
        mutate { l ->
            before.fold(l) { acc, e -> acc.putEntry(e.copy(quantity = 0, foilQuantity = e.foilQuantity + e.quantity, updatedAt = t)) }
        }
        return before
    }

    fun addCardsToDeck(uid: String, ids: Collection<String>): Int {
        val cards = ids.mapNotNull { lib.value.cards[it] }.distinctBy { it.oracleId }
        cards.forEach { addToDeck(uid, it) }
        return cards.size
    }

    fun importDeck(plan: ImportPlan, own: Boolean): String {
        mutate { it.putCards(plan.lines.map { l -> l.card }.distinctBy { c -> c.id }) }
        val uid = createDeck(plan.name.ifBlank { "Imported deck" }, plan.format)
        plan.lines.groupBy { it.card.oracleId to it.board }.forEach { (key, group) ->
            addToDeck(uid, group.first().card, group.sumOf { it.quantity }, key.second)
        }
        if (plan.commanderDeck) plan.commanders.forEach { setCommander(uid, it, true) }
        if (own) plan.lines.filter { it.board != BOARD_MAYBE }.forEach { add(it.card.id, it.quantity, chosen = it.exact, foil = it.foil) }
        return uid
    }

    fun createDeckWith(name: String, format: String, ids: Collection<String>, commanders: List<String>): String {
        val uid = createDeck(name, format)
        addCardsToDeck(uid, ids)
        commanders.take(2).forEach { setCommander(uid, it, true) }
        return uid
    }

    fun setForTrade(cardId: String, normal: Int, foil: Int) {
        val t = now()
        mutate { l -> writeBinder(l, cardId, normal, foil, t) }
    }

    private fun writeBinder(l: Lib, cardId: String, normal: Int, foil: Int, t: Long): Lib =
        if (normal <= 0 && foil <= 0) {
            if (cardId in l.binder) l.dropBinder(cardId, t) else l
        } else {
            l.putBinder(SyncBinder(cardId, normal.coerceAtLeast(0), foil.coerceAtLeast(0), t))
        }

    fun markForTrade(ids: Collection<String>): Int {
        val t = now()
        val chosen = ids.mapNotNull { lib.value.entries[it] }.filter { it.quantity + it.foilQuantity > 0 }
        mutate { l -> chosen.fold(l) { acc, e -> writeBinder(acc, e.cardId, e.quantity, e.foilQuantity, t) } }
        return chosen.size
    }

    fun addWant(card: CardEntity) {
        val t = now()
        mutate { l -> l.putCard(card).putWant(SyncWant(card.oracleId, card.id, l.wants[card.oracleId]?.addedAt ?: t, t)) }
    }

    fun removeWant(oracleId: String) {
        val t = now()
        mutate { l -> if (oracleId in l.wants) l.dropWant(oracleId, t) else l }
    }

    fun completeTrade(id: String) {
        val trade = lib.value.trades[id] ?: return
        if (trade.status != STATUS_PENDING) return
        trade.lines.forEach { line ->
            if (line.outgoing) {
                add(line.cardId, -line.quantity, foil = line.foil)
                val t = now()
                mutate { l ->
                    val b = l.binder[line.cardId] ?: return@mutate l
                    val normal = if (line.foil) b.quantity else b.quantity - line.quantity
                    val foil = if (line.foil) b.foilQuantity - line.quantity else b.foilQuantity
                    writeBinder(l, line.cardId, normal, foil, t)
                }
            } else {
                add(line.cardId, line.quantity, chosen = true, foil = line.foil)
            }
        }
        val t = now()
        mutate { l -> l.putTrade(trade.copy(status = STATUS_DONE, closedAt = t, updatedAt = t)) }
    }

    fun cancelTrade(id: String) {
        val trade = lib.value.trades[id] ?: return
        if (trade.status != STATUS_PENDING) return
        val t = now()
        mutate { l -> l.putTrade(trade.copy(status = STATUS_CANCELLED, closedAt = t, updatedAt = t)) }
    }

    suspend fun importStaged(name: String, source: File): Triple<String, Int, Int> {
        val (found, failed) = resolveRows(source)
        val id = UUID.randomUUID().toString()
        val t = now()
        mutate { it.putStaged(SyncStaged(id, name, t, t, stagedFrom(found))) }
        return Triple(id, found.size, failed)
    }

    fun renameStaged(id: String, name: String) {
        val t = now()
        mutate { l -> l.staged[id]?.let { l.putStaged(it.copy(name = name, updatedAt = t)) } ?: l }
    }

    fun deleteStaged(id: String) {
        val t = now()
        mutate { l -> if (id in l.staged) l.dropStaged(id, t) else l }
    }

    fun mergeIncoming(remote: SyncState, since: Long?): Pair<SyncState, Long> {
        val days = prices.merge(remote.prices)
        lib.update { it.mergeDelta(remote).touchPrices(days) }
        scheduleSave()
        val l = lib.value
        val reply = if (since == null) {
            l.toState().copy(prices = prices.all())
        } else {
            l.deltaSince(since).copy(prices = prices.onDays(l.priceDaysSince(since)))
        }
        return reply to l.maxSeq
    }

    val currentSeq: Long get() = lib.value.maxSeq

    suspend fun awaitChange(since: Long, timeoutMs: Long): Long {
        if (since > lib.value.maxSeq) return lib.value.maxSeq
        return withTimeoutOrNull(timeoutMs) { lib.map { it.maxSeq }.first { it > since } } ?: lib.value.maxSeq
    }

    fun exportCsv(target: File, cards: List<OwnedCard>): Int {
        target.bufferedWriter(Charsets.UTF_8).use { writeLibraryCsv(it, cards) }
        return cards.size
    }

    suspend fun importCsv(source: File): Pair<Int, Int> {
        val (found, failed) = resolveRows(source)
        found.forEach { (r, card) -> add(card.id, r.quantity, chosen = r.id != null || r.number != null, foil = r.foil) }
        return found.size to failed
    }

    private suspend fun resolveRows(source: File) =
        api.resolve(parseImport(source.readLines(Charsets.UTF_8))) { cards -> mutate { it.putCards(cards) } }
}
