package com.mikerspp.mtglibrary.data

import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mikerspp.mtglibrary.trade.BinderEntity
import com.mikerspp.mtglibrary.trade.FriendEntity
import com.mikerspp.mtglibrary.trade.FriendLibraryEntity
import com.mikerspp.mtglibrary.trade.StagedCardEntity
import com.mikerspp.mtglibrary.trade.StagedEntity
import com.mikerspp.mtglibrary.trade.TradeDao
import com.mikerspp.mtglibrary.trade.TradeEntity
import com.mikerspp.mtglibrary.trade.TradeLineEntity
import com.mikerspp.mtglibrary.trade.WantEntity

@Database(
    entities = [
        CardEntity::class, EntryEntity::class, DeckEntity::class, DeckCardEntity::class, TombstoneEntity::class,
        BinderEntity::class, WantEntity::class, FriendEntity::class, TradeEntity::class, TradeLineEntity::class,
        StagedEntity::class, StagedCardEntity::class,
        CardRoleEntity::class, PricePointEntity::class, FriendLibraryEntity::class,
    ],
    version = 10,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): MtgDao
    abstract fun tradeDao(): TradeDao
}

@Entity(tableName = "card_roles")
data class CardRoleEntity(
    @PrimaryKey val oracleId: String,
    val roles: Int,
    val checkedAt: Long,
)

@Entity(tableName = "price_points", primaryKeys = ["cardId", "day"], indices = [Index("localAt"), Index("day")])
data class PricePointEntity(
    val cardId: String,
    val day: String,
    val eur: Double?,
    val eurFoil: Double?,
    val usd: Double?,
    val usdFoil: Double?,
    val at: Long,
    val localAt: Long,
) {
    fun toPoint() = PricePoint(cardId, day, eur, eurFoil, usd, usdFoil, at)
}

fun PricePoint.toEntity(localAt: Long) = PricePointEntity(cardId, day, eur, eurFoil, usd, usdFoil, at, localAt)

data class OracleCount(val oracleId: String, val n: Int)

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE cards ADD COLUMN power TEXT")
        db.execSQL("ALTER TABLE cards ADD COLUMN toughness TEXT")
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE cards ADD COLUMN priceUsd REAL")
        db.execSQL("ALTER TABLE cards ADD COLUMN priceUsdFoil REAL")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `card_roles` (`oracleId` TEXT NOT NULL, `roles` INTEGER NOT NULL, " +
                "`checkedAt` INTEGER NOT NULL, PRIMARY KEY(`oracleId`))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `price_points` (`cardId` TEXT NOT NULL, `day` TEXT NOT NULL, `eur` REAL, `eurFoil` REAL, " +
                "`usd` REAL, `usdFoil` REAL, `at` INTEGER NOT NULL, `localAt` INTEGER NOT NULL, PRIMARY KEY(`cardId`, `day`))"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_price_points_localAt` ON `price_points` (`localAt`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_price_points_day` ON `price_points` (`day`)")
        db.execSQL("ALTER TABLE `friends` ADD COLUMN `shareLibrary` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `friend_libraries` (`friendId` TEXT NOT NULL, `json` TEXT NOT NULL, " +
                "`count` INTEGER NOT NULL, `receivedAt` INTEGER NOT NULL, PRIMARY KEY(`friendId`))"
        )
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE cards ADD COLUMN colorIdentity TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE decks ADD COLUMN format TEXT NOT NULL DEFAULT 'normal'")
        db.execSQL("ALTER TABLE decks ADD COLUMN commander1 TEXT")
        db.execSQL("ALTER TABLE decks ADD COLUMN commander2 TEXT")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entries ADD COLUMN foilQuantity INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entries ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE decks ADD COLUMN uid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE decks ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE decks SET uid = lower(hex(randomblob(16))) WHERE uid = ''")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_decks_uid` ON `decks` (`uid`)")
        db.execSQL("ALTER TABLE deck_cards ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `tombstones` (`kind` TEXT NOT NULL, `itemKey` TEXT NOT NULL, " +
                "`deletedAt` INTEGER NOT NULL, PRIMARY KEY(`kind`, `itemKey`))"
        )
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE cards ADD COLUMN legalities TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE cards ADD COLUMN backImage TEXT")
        db.execSQL("ALTER TABLE cards ADD COLUMN oracleText TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE cards ADD COLUMN keywords TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE cards ADD COLUMN edhrecRank INTEGER")
        db.execSQL("ALTER TABLE decks ADD COLUMN bracket INTEGER")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `deck_cards_new` (`deckId` INTEGER NOT NULL, `oracleId` TEXT NOT NULL, `cardId` TEXT NOT NULL, " +
                "`quantity` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `board` TEXT NOT NULL, PRIMARY KEY(`deckId`, `oracleId`, `board`))"
        )
        db.execSQL(
            "INSERT INTO deck_cards_new (deckId, oracleId, cardId, quantity, updatedAt, board) " +
                "SELECT deckId, oracleId, cardId, quantity, updatedAt, 'main' FROM deck_cards"
        )
        db.execSQL("DROP TABLE deck_cards")
        db.execSQL("ALTER TABLE deck_cards_new RENAME TO deck_cards")
    }
}
