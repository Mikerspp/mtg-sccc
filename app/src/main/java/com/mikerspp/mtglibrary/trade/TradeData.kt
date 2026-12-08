package com.mikerspp.mtglibrary.trade

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mikerspp.mtglibrary.data.CardEntity
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "trade_binder")
data class BinderEntity(
    @PrimaryKey val cardId: String,
    val quantity: Int,
    val foilQuantity: Int,
    val updatedAt: Long = 0,
)

@Entity(tableName = "wants")
data class WantEntity(
    @PrimaryKey val oracleId: String,
    val cardId: String,
    val addedAt: Long,
    val updatedAt: Long = 0,
)

@Entity(tableName = "friends")
data class FriendEntity(
    @PrimaryKey val id: String,
    val name: String,
    val addedAt: Long,
    val lastSeen: Long,
    val shareLibrary: Boolean = false,
)

@Entity(tableName = "friend_libraries")
data class FriendLibraryEntity(
    @PrimaryKey val friendId: String,
    val json: String,
    val count: Int,
    val receivedAt: Long,
)

data class FriendLibraryInfo(val friendId: String, val count: Int, val receivedAt: Long)

@Entity(tableName = "trades")
data class TradeEntity(
    @PrimaryKey val id: String,
    val friendId: String,
    val friendName: String,
    val status: String,
    val createdAt: Long,
    val closedAt: Long?,
    val updatedAt: Long = 0,
)

@Entity(tableName = "trade_lines", primaryKeys = ["tradeId", "cardId", "foil", "outgoing"])
data class TradeLineEntity(
    val tradeId: String,
    val cardId: String,
    val foil: Boolean,
    val outgoing: Boolean,
    val quantity: Int,
)

@Entity(tableName = "staged")
data class StagedEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "staged_cards", primaryKeys = ["stagedId", "cardId"])
data class StagedCardEntity(
    val stagedId: String,
    val cardId: String,
    val quantity: Int,
    val foilQuantity: Int,
)

data class StagedSummary(
    val id: String,
    val name: String,
    val updatedAt: Long,
    val copies: Int,
    val price: Double,
)

data class StagedCardView(
    @Embedded val card: CardEntity,
    val quantity: Int,
    val foilQuantity: Int,
)

data class BinderCard(
    @Embedded val card: CardEntity,
    val forTrade: Int,
    val forTradeFoil: Int,
    val owned: Int,
    val ownedFoil: Int,
)

data class WantCard(
    @Embedded val card: CardEntity,
    val addedAt: Long,
)

data class LineCard(
    @Embedded val card: CardEntity,
    val tradeId: String,
    val foil: Boolean,
    val outgoing: Boolean,
    val quantity: Int,
)

@Dao
interface TradeDao {
    @Query(
        "SELECT cards.*, b.quantity AS forTrade, b.foilQuantity AS forTradeFoil, " +
            "COALESCE(e.quantity, 0) AS owned, COALESCE(e.foilQuantity, 0) AS ownedFoil " +
            "FROM trade_binder b JOIN cards ON cards.id = b.cardId LEFT JOIN entries e ON e.cardId = b.cardId " +
            "ORDER BY cards.name COLLATE NOCASE"
    )
    fun binderCards(): Flow<List<BinderCard>>

    @Query(
        "SELECT cards.*, b.quantity AS forTrade, b.foilQuantity AS forTradeFoil, " +
            "COALESCE(e.quantity, 0) AS owned, COALESCE(e.foilQuantity, 0) AS ownedFoil " +
            "FROM trade_binder b JOIN cards ON cards.id = b.cardId LEFT JOIN entries e ON e.cardId = b.cardId"
    )
    suspend fun binderCardsNow(): List<BinderCard>

    @Query("SELECT * FROM trade_binder WHERE cardId = :id")
    fun binderFlow(id: String): Flow<BinderEntity?>

    @Query("SELECT * FROM trade_binder WHERE cardId = :id")
    suspend fun binder(id: String): BinderEntity?

    @Upsert
    suspend fun putBinder(b: BinderEntity)

    @Query("DELETE FROM trade_binder WHERE cardId = :id")
    suspend fun dropBinder(id: String)

    @Query("SELECT cards.*, w.addedAt AS addedAt FROM wants w JOIN cards ON cards.id = w.cardId ORDER BY cards.name COLLATE NOCASE")
    fun wantCards(): Flow<List<WantCard>>

    @Query("SELECT oracleId FROM wants")
    fun wantIds(): Flow<List<String>>

    @Query("SELECT cardId FROM wants")
    suspend fun wantCardIds(): List<String>

    @Query("SELECT COUNT(*) FROM wants WHERE oracleId = :oracleId")
    fun wanted(oracleId: String): Flow<Int>

    @Upsert
    suspend fun putWant(w: WantEntity)

    @Query("DELETE FROM wants WHERE oracleId = :oracleId")
    suspend fun dropWant(oracleId: String)

    @Query("SELECT * FROM friends ORDER BY lastSeen DESC")
    fun friends(): Flow<List<FriendEntity>>

    @Query("SELECT * FROM friends WHERE id = :id")
    suspend fun friend(id: String): FriendEntity?

    @Upsert
    suspend fun putFriend(f: FriendEntity)

    @Query("DELETE FROM friends WHERE id = :id")
    suspend fun dropFriend(id: String)

    @Query("SELECT * FROM friends WHERE id = :id")
    fun friendFlow(id: String): Flow<FriendEntity?>

    @Query("UPDATE friends SET shareLibrary = :on WHERE id = :id")
    suspend fun setShare(id: String, on: Boolean)

    @Query("SELECT friendId, count, receivedAt FROM friend_libraries")
    fun libraryInfos(): Flow<List<FriendLibraryInfo>>

    @Query("SELECT * FROM friend_libraries WHERE friendId = :id")
    suspend fun library(id: String): FriendLibraryEntity?

    @Upsert
    suspend fun putLibrary(l: FriendLibraryEntity)

    @Query("SELECT * FROM friend_libraries WHERE receivedAt > :since")
    suspend fun librariesSince(since: Long): List<FriendLibraryEntity>

    @Query("SELECT friendId FROM friend_libraries")
    suspend fun libraryIds(): List<String>

    @Query("DELETE FROM friend_libraries WHERE friendId = :id")
    suspend fun dropLibrary(id: String)

    @Query("SELECT * FROM trades ORDER BY createdAt DESC")
    fun trades(): Flow<List<TradeEntity>>

    @Query("SELECT * FROM trades WHERE id = :id")
    suspend fun trade(id: String): TradeEntity?

    @Upsert
    suspend fun putTrade(t: TradeEntity)

    @Query("UPDATE trades SET status = :status, closedAt = :at, updatedAt = :at WHERE id = :id")
    suspend fun close(id: String, status: String, at: Long)

    @Query("SELECT * FROM trade_binder WHERE updatedAt > :since")
    suspend fun binderSince(since: Long): List<BinderEntity>

    @Query("SELECT * FROM wants WHERE updatedAt > :since")
    suspend fun wantsSince(since: Long): List<WantEntity>

    @Query("SELECT * FROM trades WHERE updatedAt > :since")
    suspend fun tradesSince(since: Long): List<TradeEntity>

    @Query("SELECT * FROM wants WHERE oracleId = :oracleId")
    suspend fun want(oracleId: String): WantEntity?

    @Upsert
    suspend fun upsertLines(lines: List<TradeLineEntity>)

    @Insert
    suspend fun insertLines(lines: List<TradeLineEntity>)

    @Query("SELECT * FROM trade_lines WHERE tradeId = :id")
    suspend fun lines(id: String): List<TradeLineEntity>

    @Query(
        "SELECT cards.*, l.tradeId AS tradeId, l.foil AS foil, l.outgoing AS outgoing, l.quantity AS quantity " +
            "FROM trade_lines l JOIN cards ON cards.id = l.cardId ORDER BY cards.name COLLATE NOCASE"
    )
    fun lineCards(): Flow<List<LineCard>>

    @Query("SELECT l.* FROM trade_lines l JOIN trades t ON t.id = l.tradeId WHERE t.status = 'pending' AND l.outgoing = 1")
    fun lockedLines(): Flow<List<TradeLineEntity>>

    @Query("SELECT l.* FROM trade_lines l JOIN trades t ON t.id = l.tradeId WHERE t.status = 'pending' AND l.outgoing = 1")
    suspend fun lockedLinesNow(): List<TradeLineEntity>

    @Query(
        "SELECT s.id AS id, s.name AS name, s.updatedAt AS updatedAt, " +
            "COALESCE(SUM(sc.quantity + sc.foilQuantity), 0) AS copies, " +
            "COALESCE(SUM(sc.quantity * COALESCE(cards.priceEur, 0) + " +
            "sc.foilQuantity * COALESCE(cards.priceEurFoil, cards.priceEur, 0)), 0) AS price " +
            "FROM staged s LEFT JOIN staged_cards sc ON sc.stagedId = s.id LEFT JOIN cards ON cards.id = sc.cardId " +
            "GROUP BY s.id ORDER BY s.name COLLATE NOCASE"
    )
    fun stagedSummaries(): Flow<List<StagedSummary>>

    @Query("SELECT * FROM staged WHERE id = :id")
    fun stagedFlow(id: String): Flow<StagedEntity?>

    @Query("SELECT * FROM staged WHERE id = :id")
    suspend fun staged(id: String): StagedEntity?

    @Query(
        "SELECT cards.*, sc.quantity AS quantity, sc.foilQuantity AS foilQuantity FROM staged_cards sc " +
            "JOIN cards ON cards.id = sc.cardId WHERE sc.stagedId = :id ORDER BY cards.name COLLATE NOCASE"
    )
    fun stagedCards(id: String): Flow<List<StagedCardView>>

    @Query("SELECT * FROM staged_cards WHERE stagedId = :id")
    suspend fun stagedCardsOf(id: String): List<StagedCardEntity>

    @Query("SELECT * FROM staged WHERE updatedAt > :since")
    suspend fun stagedSince(since: Long): List<StagedEntity>

    @Upsert
    suspend fun putStaged(s: StagedEntity)

    @Upsert
    suspend fun putStagedCards(cards: List<StagedCardEntity>)

    @Query("DELETE FROM staged_cards WHERE stagedId = :id")
    suspend fun clearStagedCards(id: String)

    @Query("DELETE FROM staged WHERE id = :id")
    suspend fun dropStaged(id: String)
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `staged` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `staged_cards` (`stagedId` TEXT NOT NULL, `cardId` TEXT NOT NULL, " +
                "`quantity` INTEGER NOT NULL, `foilQuantity` INTEGER NOT NULL, PRIMARY KEY(`stagedId`, `cardId`))"
        )
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val now = System.currentTimeMillis()
        listOf("trade_binder", "wants", "trades").forEach { table ->
            db.execSQL("ALTER TABLE `$table` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE `$table` SET `updatedAt` = $now")
        }
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `trade_binder` (`cardId` TEXT NOT NULL, `quantity` INTEGER NOT NULL, " +
                "`foilQuantity` INTEGER NOT NULL, PRIMARY KEY(`cardId`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `wants` (`oracleId` TEXT NOT NULL, `cardId` TEXT NOT NULL, " +
                "`addedAt` INTEGER NOT NULL, PRIMARY KEY(`oracleId`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `friends` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`addedAt` INTEGER NOT NULL, `lastSeen` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `trades` (`id` TEXT NOT NULL, `friendId` TEXT NOT NULL, `friendName` TEXT NOT NULL, " +
                "`status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `closedAt` INTEGER, PRIMARY KEY(`id`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `trade_lines` (`tradeId` TEXT NOT NULL, `cardId` TEXT NOT NULL, `foil` INTEGER NOT NULL, " +
                "`outgoing` INTEGER NOT NULL, `quantity` INTEGER NOT NULL, PRIMARY KEY(`tradeId`, `cardId`, `foil`, `outgoing`))"
        )
    }
}
