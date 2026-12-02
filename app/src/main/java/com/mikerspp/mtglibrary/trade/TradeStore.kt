package com.mikerspp.mtglibrary.trade

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.room.withTransaction
import com.mikerspp.mtglibrary.data.AppDatabase
import com.mikerspp.mtglibrary.data.CardEntity
import com.mikerspp.mtglibrary.data.Kinds
import com.mikerspp.mtglibrary.data.OwnedCard
import com.mikerspp.mtglibrary.data.Repository
import com.mikerspp.mtglibrary.data.STATUS_CANCELLED
import com.mikerspp.mtglibrary.data.STATUS_DONE
import com.mikerspp.mtglibrary.data.STATUS_PENDING
import com.mikerspp.mtglibrary.data.TombstoneEntity
import com.mikerspp.mtglibrary.data.stagedFrom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class TradeCard(val card: CardEntity, val normal: Int, val foil: Int, val listed: Boolean = true)

data class TradeLine(val card: CardEntity, val foil: Boolean, val quantity: Int)

data class TradeView(
    val trade: TradeEntity,
    val give: List<LineCard>,
    val get: List<LineCard>,
)

data class StagedImport(val id: String, val rows: Int, val failed: Int)

fun lineKey(cardId: String, foil: Boolean) = "$cardId|$foil"

class TradeStore(context: Context, private val db: AppDatabase, private val repo: Repository) {
    private val dao = db.tradeDao()
    private val mtg = db.dao()
    private val prefs = context.getSharedPreferences("trade", Context.MODE_PRIVATE)

    val myId: String = prefs.getString("id", null) ?: UUID.randomUUID().toString().replace("-", "").take(12).also {
        prefs.edit().putString("id", it).apply()
    }

    var myName by mutableStateOf(prefs.getString("name", null) ?: defaultName(context))
        private set

    fun rename(name: String) {
        val clean = name.replace("|", "").replace(":", "").trim().take(24)
        if (clean.isEmpty()) return
        myName = clean
        prefs.edit().putString("name", clean).apply()
    }

    private fun now() = System.currentTimeMillis()

    val binderCards: Flow<List<BinderCard>> = dao.binderCards()

    val locked: Flow<Map<String, Int>> = dao.lockedLines().map { lines ->
        lines.groupBy { it.cardId }.mapValues { (_, l) -> l.sumOf { it.quantity } }
    }

    val shareLibrary = MutableStateFlow(prefs.getBoolean("shareLibrary", false))

    fun setShareLibrary(on: Boolean) {
        shareLibrary.value = on
        prefs.edit().putBoolean("shareLibrary", on).apply()
    }

    val available: Flow<List<TradeCard>> =
        combine(dao.binderCards(), dao.lockedLines(), repo.owned, shareLibrary) { binder, lines, owned, all ->
            if (all) libraryFrom(owned, binder, lines) else availableFrom(binder, lines)
        }

    private fun lockedBy(lines: List<TradeLineEntity>) =
        lines.groupBy { lineKey(it.cardId, it.foil) }.mapValues { (_, l) -> l.sumOf { it.quantity } }

    private fun availableFrom(binder: List<BinderCard>, lines: List<TradeLineEntity>): List<TradeCard> {
        val lockedBy = lockedBy(lines)
        return binder.mapNotNull { b ->
            val normal = (minOf(b.forTrade, b.owned) - (lockedBy[lineKey(b.card.id, false)] ?: 0)).coerceAtLeast(0)
            val foil = (minOf(b.forTradeFoil, b.ownedFoil) - (lockedBy[lineKey(b.card.id, true)] ?: 0)).coerceAtLeast(0)
            if (normal + foil > 0) TradeCard(b.card, normal, foil) else null
        }
    }

    private fun libraryFrom(owned: List<OwnedCard>, binder: List<BinderCard>, lines: List<TradeLineEntity>): List<TradeCard> {
        val lockedBy = lockedBy(lines)
        val listed = binder.filter { it.forTrade + it.forTradeFoil > 0 }.map { it.card.id }.toSet()
        return owned.mapNotNull { o ->
            val normal = (o.quantity - (lockedBy[lineKey(o.card.id, false)] ?: 0)).coerceAtLeast(0)
            val foil = (o.foilQuantity - (lockedBy[lineKey(o.card.id, true)] ?: 0)).coerceAtLeast(0)
            if (normal + foil > 0) TradeCard(o.card, normal, foil, o.card.id in listed) else null
        }
    }

    suspend fun availableNow(): Map<String, Int> {
        val binder = dao.binderCardsNow()
        val lines = dao.lockedLinesNow()
        val list = if (shareLibrary.value) libraryFrom(repo.ownedNow(), binder, lines) else availableFrom(binder, lines)
        return buildMap {
            list.forEach {
                put(lineKey(it.card.id, false), it.normal)
                put(lineKey(it.card.id, true), it.foil)
            }
        }
    }

    fun binderFlow(cardId: String) = dao.binderFlow(cardId)

    private suspend fun writeBinder(cardId: String, normal: Int, foil: Int) {
        if (normal <= 0 && foil <= 0) {
            if (dao.binder(cardId) != null) {
                dao.dropBinder(cardId)
                mtg.upsertTombstone(TombstoneEntity(Kinds.BINDER, cardId, now()))
            }
        } else {
            dao.putBinder(BinderEntity(cardId, normal.coerceAtLeast(0), foil.coerceAtLeast(0), now()))
            mtg.clearTombstone(Kinds.BINDER, cardId)
        }
    }

    suspend fun setForTrade(cardId: String, normal: Int, foil: Int) {
        writeBinder(cardId, normal, foil)
        repo.notifyChanged()
    }

    suspend fun markForTrade(ids: Collection<String>): Int {
        val n = db.withTransaction {
            var n = 0
            ids.forEach { id ->
                val e = repo.entry(id) ?: return@forEach
                if (e.quantity + e.foilQuantity > 0) {
                    writeBinder(id, e.quantity, e.foilQuantity)
                    n++
                }
            }
            n
        }
        repo.notifyChanged()
        return n
    }

    val wantCards: Flow<List<WantCard>> = dao.wantCards()
    val wantIds: Flow<Set<String>> = dao.wantIds().map { it.toSet() }
    fun wanted(oracleId: String): Flow<Boolean> = dao.wanted(oracleId).map { it > 0 }

    suspend fun addWant(card: CardEntity) {
        repo.cacheCard(card)
        val old = dao.want(card.oracleId)
        dao.putWant(WantEntity(card.oracleId, card.id, old?.addedAt ?: now(), now()))
        mtg.clearTombstone(Kinds.WANT, card.oracleId)
        repo.notifyChanged()
    }

    suspend fun removeWant(oracleId: String) {
        if (dao.want(oracleId) == null) return
        dao.dropWant(oracleId)
        mtg.upsertTombstone(TombstoneEntity(Kinds.WANT, oracleId, now()))
        repo.notifyChanged()
    }

    val stagedSummaries: Flow<List<StagedSummary>> = dao.stagedSummaries()
    fun stagedFlow(id: String) = dao.stagedFlow(id)
    fun stagedCards(id: String) = dao.stagedCards(id)

    var stagedBusy by mutableStateOf(false)
        private set
    var stagedStatus by mutableStateOf<String?>(null)
        private set

    fun importStaged(scope: CoroutineScope, name: String, read: suspend () -> List<String>) {
        if (stagedBusy) return
        stagedBusy = true
        stagedStatus = "Importing $name…"
        scope.launch(Dispatchers.Main) {
            stagedStatus = try {
                val r = importStaged(name, read())
                if (r.failed == 0) "Imported ${r.rows} rows into $name" else "Imported ${r.rows} rows into $name. ${r.failed} not found."
            } catch (e: Exception) {
                "Import failed: ${e.message ?: "network error"}"
            }
            stagedBusy = false
        }
    }

    private suspend fun importStaged(name: String, lines: List<String>): StagedImport {
        val (found, failed) = repo.resolveRows(lines)
        val id = UUID.randomUUID().toString()
        val t = now()
        db.withTransaction {
            dao.putStaged(StagedEntity(id, name, t, t))
            dao.putStagedCards(stagedFrom(found).map { StagedCardEntity(id, it.cardId, it.quantity, it.foilQuantity) })
        }
        repo.notifyChanged()
        return StagedImport(id, found.size, failed)
    }

    suspend fun renameStaged(id: String, name: String) {
        val old = dao.staged(id) ?: return
        dao.putStaged(old.copy(name = name, updatedAt = now()))
        repo.notifyChanged()
    }

    suspend fun deleteStaged(id: String) {
        db.withTransaction {
            dao.clearStagedCards(id)
            dao.dropStaged(id)
            mtg.upsertTombstone(TombstoneEntity(Kinds.STAGED, id, now()))
        }
        repo.notifyChanged()
    }

    val friends: Flow<List<FriendEntity>> = dao.friends()

    suspend fun isFriend(id: String) = dao.friend(id) != null

    suspend fun saveFriend(id: String, name: String) {
        val old = dao.friend(id)
        dao.putFriend(FriendEntity(id, name, old?.addedAt ?: now(), now(), old?.shareLibrary ?: false))
    }

    suspend fun removeFriend(id: String) {
        dao.dropFriend(id)
        dao.dropLibrary(id)
    }

    suspend fun setShare(friendId: String, on: Boolean) = dao.setShare(friendId, on)

    fun sharesWith(friendId: String): Flow<Boolean> = dao.friendFlow(friendId).map { it?.shareLibrary == true }

    val libraryCards: Flow<List<TradeCard>> = repo.owned.map { list -> list.map { TradeCard(it.card, it.quantity, it.foilQuantity) } }

    val friendLibraries: Flow<Map<String, FriendLibraryInfo>> = dao.libraryInfos().map { l -> l.associateBy { it.friendId } }

    suspend fun saveFriendLibrary(friendId: String, cards: List<TradeCard>): Boolean {
        val json = withContext(Dispatchers.Default) { JSONObject().put("cards", TradeCodec.cardsJson(cards)).toString() }
        val first = dao.library(friendId) == null
        dao.putLibrary(FriendLibraryEntity(friendId, json, cards.sumOf { it.normal + it.foil }, now()))
        return first
    }

    suspend fun dropFriendLibrary(friendId: String) = dao.dropLibrary(friendId)

    suspend fun friendLibrary(friendId: String): List<TradeCard>? {
        val l = dao.library(friendId) ?: return null
        return withContext(Dispatchers.Default) { TradeCodec.readCards(JSONObject(l.json), "cards") }
    }

    suspend fun friend(id: String) = dao.friend(id)

    val trades: Flow<List<TradeView>> = combine(dao.trades(), dao.lineCards()) { trades, lines ->
        val byTrade = lines.groupBy { it.tradeId }
        trades.map { t ->
            val l = byTrade[t.id] ?: emptyList()
            TradeView(t, l.filter { it.outgoing }, l.filter { !it.outgoing })
        }
    }

    suspend fun commit(tradeId: String, friendId: String, friendName: String, give: List<TradeLine>, get: List<TradeLine>) {
        db.withTransaction {
            if (dao.trade(tradeId) != null) return@withTransaction
            repo.cacheCards((give + get).map { it.card }.distinctBy { it.id })
            dao.putTrade(TradeEntity(tradeId, friendId, friendName, STATUS_PENDING, now(), null, now()))
            val lines = give.map { TradeLineEntity(tradeId, it.card.id, it.foil, true, it.quantity) } +
                get.map { TradeLineEntity(tradeId, it.card.id, it.foil, false, it.quantity) }
            dao.insertLines(
                lines.groupBy { listOf(it.cardId, it.foil, it.outgoing) }.values.map { g ->
                    g.first().copy(quantity = g.sumOf { it.quantity })
                }
            )
        }
        repo.notifyChanged()
    }

    suspend fun complete(tradeId: String) {
        db.withTransaction {
            val t = dao.trade(tradeId) ?: return@withTransaction
            if (t.status != STATUS_PENDING) return@withTransaction
            dao.lines(tradeId).forEach { l ->
                if (l.outgoing) {
                    repo.add(l.cardId, -l.quantity, foil = l.foil)
                    dao.binder(l.cardId)?.let { b ->
                        val normal = if (l.foil) b.quantity else b.quantity - l.quantity
                        val foil = if (l.foil) b.foilQuantity - l.quantity else b.foilQuantity
                        writeBinder(l.cardId, normal, foil)
                    }
                } else {
                    repo.add(l.cardId, l.quantity, chosen = true, foil = l.foil)
                }
            }
            dao.close(tradeId, STATUS_DONE, now())
        }
        repo.notifyChanged()
    }

    suspend fun cancel(tradeId: String) {
        val t = dao.trade(tradeId) ?: return
        if (t.status != STATUS_PENDING) return
        dao.close(tradeId, STATUS_CANCELLED, now())
        repo.notifyChanged()
    }
}

private fun defaultName(context: Context): String {
    val device = try {
        Settings.Global.getString(context.contentResolver, "device_name")
    } catch (e: Exception) {
        null
    }
    return (device ?: Build.MODEL ?: "Player").replace("|", "").replace(":", "").take(24)
}
