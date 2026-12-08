package com.mikerspp.mtglibrary.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

private const val OWNED_RAW =
    "(SELECT COALESCE(SUM(e.quantity + e.foilQuantity), 0) FROM entries e JOIN cards c ON c.id = e.cardId WHERE c.oracleId = dc.oracleId)"

private const val LOCKED_RAW =
    "(SELECT COALESCE(SUM(l.quantity), 0) FROM trade_lines l JOIN trades t ON t.id = l.tradeId JOIN cards c ON c.id = l.cardId " +
        "WHERE t.status = 'pending' AND l.outgoing = 1 AND c.oracleId = dc.oracleId)"

private const val OWNED_FOR_ORACLE = "MAX($OWNED_RAW - $LOCKED_RAW, 0)"

private const val NEEDED_FOR_ORACLE =
    "(SELECT COALESCE(SUM(n.quantity), 0) FROM deck_cards n WHERE n.oracleId = dc.oracleId AND n.board != 'maybe')"

private const val DECK_LINE_COLUMNS =
    "cards.*, dc.quantity AS quantity, $OWNED_FOR_ORACLE AS owned, dc.board AS board, $NEEDED_FOR_ORACLE AS needed " +
        "FROM deck_cards dc JOIN cards ON cards.id = COALESCE(" +
        "(SELECT e.cardId FROM entries e JOIN cards c ON c.id = e.cardId WHERE c.oracleId = dc.oracleId ORDER BY (e.quantity + e.foilQuantity) DESC LIMIT 1), " +
        "dc.cardId)"

data class DeckLineRow(
    val deckId: Long,
    @Embedded val line: DeckLine,
)

@Dao
interface MtgDao {
    @Upsert
    suspend fun upsertCard(card: CardEntity)

    @Upsert
    suspend fun upsertCards(cards: List<CardEntity>)

    @Query("SELECT * FROM cards WHERE id = :id")
    fun cardFlow(id: String): Flow<CardEntity?>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun card(id: String): CardEntity?

    @Query(
        "SELECT cards.* FROM cards JOIN entries ON entries.cardId = cards.id " +
            "WHERE cards.name = :name COLLATE NOCASE ORDER BY (entries.quantity + entries.foilQuantity) DESC LIMIT 1"
    )
    suspend fun ownedByName(name: String): CardEntity?

    @Query(
        "SELECT cards.* FROM cards JOIN entries ON entries.cardId = cards.id " +
            "WHERE cards.oracleId = :oracleId ORDER BY (entries.quantity + entries.foilQuantity) DESC LIMIT 1"
    )
    suspend fun ownedByOracle(oracleId: String): CardEntity?

    @Query("SELECT cards.*, entries.quantity, entries.foilQuantity, entries.printingChosen, entries.addedAt FROM entries JOIN cards ON cards.id = entries.cardId")
    fun owned(): Flow<List<OwnedCard>>

    @Query("SELECT cards.*, entries.quantity, entries.foilQuantity, entries.printingChosen, entries.addedAt FROM entries JOIN cards ON cards.id = entries.cardId")
    suspend fun ownedList(): List<OwnedCard>

    @Query("SELECT cardId FROM entries")
    suspend fun ownedIds(): List<String>

    @Query(
        "SELECT cards.*, entries.quantity, entries.foilQuantity, entries.printingChosen, entries.addedAt FROM entries " +
            "JOIN cards ON cards.id = entries.cardId WHERE cards.oracleId = :oracleId ORDER BY cards.releasedAt DESC"
    )
    fun ownedPrintings(oracleId: String): Flow<List<OwnedCard>>

    @Query("SELECT DISTINCT cards.oracleId FROM entries JOIN cards ON cards.id = entries.cardId")
    suspend fun ownedOracleIds(): List<String>

    @Query("SELECT oracleId, COUNT(DISTINCT deckId) AS n FROM deck_cards GROUP BY oracleId")
    fun deckUses(): Flow<List<OracleCount>>

    @Query("SELECT * FROM card_roles")
    fun roles(): Flow<List<CardRoleEntity>>

    @Query("SELECT oracleId FROM card_roles WHERE checkedAt > :since")
    suspend fun rolesCheckedSince(since: Long): List<String>

    @Upsert
    suspend fun upsertRoles(list: List<CardRoleEntity>)

    @Upsert
    suspend fun upsertPrices(list: List<PricePointEntity>)

    @Query("SELECT * FROM price_points WHERE cardId = :cardId ORDER BY day")
    fun cardPrices(cardId: String): Flow<List<PricePointEntity>>

    @Query(
        """SELECT p.* FROM price_points p JOIN entries e ON p.cardId = e.cardId
        WHERE p.day = COALESCE(
            (SELECT MIN(q.day) FROM price_points q WHERE q.cardId = e.cardId AND q.day >= date(e.addedAt / 1000, 'unixepoch', 'localtime')),
            (SELECT MAX(q.day) FROM price_points q WHERE q.cardId = e.cardId))"""
    )
    fun priceBaselines(): Flow<List<PricePointEntity>>

    @Query("SELECT * FROM price_points WHERE localAt > :since")
    suspend fun pricesSince(since: Long): List<PricePointEntity>

    @Query("SELECT * FROM price_points WHERE day = :day AND cardId IN (:ids)")
    suspend fun pricesOn(day: String, ids: List<String>): List<PricePointEntity>

    @Query("SELECT MAX(day) FROM price_points")
    suspend fun lastPriceDay(): String?

    @Query(
        "SELECT p.day AS day, SUM(e.quantity * COALESCE(CASE WHEN :usd THEN p.usd ELSE p.eur END, 0) + e.foilQuantity * COALESCE(CASE WHEN :usd THEN COALESCE(p.usdFoil, p.usd) ELSE COALESCE(p.eurFoil, p.eur) END, 0)) AS value " +
            "FROM price_points p JOIN entries e ON e.cardId = p.cardId GROUP BY p.day"
    )
    suspend fun dayTotals(usd: Boolean): List<DayValue>

    @Query(
        "SELECT f.firstDay AS day, SUM(e.quantity * COALESCE(CASE WHEN :usd THEN p.usd ELSE p.eur END, 0) + e.foilQuantity * COALESCE(CASE WHEN :usd THEN COALESCE(p.usdFoil, p.usd) ELSE COALESCE(p.eurFoil, p.eur) END, 0)) AS value FROM entries e " +
            "JOIN (SELECT cardId, MIN(day) AS firstDay FROM price_points GROUP BY cardId) f ON f.cardId = e.cardId " +
            "JOIN price_points p ON p.cardId = e.cardId AND p.day = f.firstDay GROUP BY f.firstDay"
    )
    suspend fun firstTotals(usd: Boolean): List<DayValue>

    @Query("SELECT e.cardId FROM entries e WHERE NOT EXISTS (SELECT 1 FROM price_points p WHERE p.cardId = e.cardId)")
    suspend fun untrackedIds(): List<String>

    @Query("SELECT * FROM entries WHERE cardId = :id")
    suspend fun entry(id: String): EntryEntity?

    @Query("SELECT * FROM entries WHERE cardId = :id")
    fun entryFlow(id: String): Flow<EntryEntity?>

    @Upsert
    suspend fun upsertEntry(entry: EntryEntity)

    @Query("DELETE FROM entries WHERE cardId = :id")
    suspend fun deleteEntry(id: String)

    @Query("SELECT COALESCE(SUM(e.quantity + e.foilQuantity), 0) FROM entries e JOIN cards c ON c.id = e.cardId WHERE c.oracleId = :oracleId")
    fun ownedCount(oracleId: String): Flow<Int>

    @Query("SELECT COALESCE(SUM(e.quantity + e.foilQuantity), 0) FROM entries e JOIN cards c ON c.id = e.cardId WHERE c.oracleId = :oracleId")
    suspend fun ownedCountNow(oracleId: String): Int

    @Insert
    suspend fun insertDeck(deck: DeckEntity): Long

    @Query("UPDATE decks SET name = :name, updatedAt = :now WHERE id = :id")
    suspend fun renameDeck(id: Long, name: String, now: Long)

    @Query("DELETE FROM decks WHERE id = :id")
    suspend fun deleteDeck(id: Long)

    @Query("DELETE FROM deck_cards WHERE deckId = :id")
    suspend fun clearDeck(id: Long)

    @Query("SELECT * FROM decks WHERE id = :id")
    fun deckFlow(id: Long): Flow<DeckEntity?>

    @Query("SELECT * FROM decks WHERE id = :id")
    suspend fun deck(id: Long): DeckEntity?

    @Query("UPDATE decks SET commander1 = :c1, commander2 = :c2, updatedAt = :now WHERE id = :id")
    suspend fun setCommanders(id: Long, c1: String?, c2: String?, now: Long)

    @Query("UPDATE decks SET format = :format, updatedAt = :now WHERE id = :id")
    suspend fun setFormat(id: Long, format: String, now: Long)

    @Query("UPDATE decks SET bracket = :bracket, updatedAt = :now WHERE id = :id")
    suspend fun setBracket(id: Long, bracket: Int?, now: Long)

    @Query("SELECT id FROM cards WHERE legalities = '' OR power IS NULL")
    suspend fun staleCardIds(): List<String>

    @Upsert
    suspend fun upsertDeck(deck: DeckEntity)

    @Query("SELECT * FROM cards")
    suspend fun allCards(): List<CardEntity>

    @Query("SELECT * FROM entries")
    suspend fun allEntries(): List<EntryEntity>

    @Query("SELECT * FROM decks")
    suspend fun allDecks(): List<DeckEntity>

    @Query("SELECT * FROM deck_cards")
    suspend fun allDeckCards(): List<DeckCardEntity>

    @Query("SELECT * FROM tombstones")
    suspend fun tombstones(): List<TombstoneEntity>

    @Upsert
    suspend fun upsertTombstone(stone: TombstoneEntity)

    @Query("DELETE FROM tombstones WHERE kind = :kind AND itemKey = :key")
    suspend fun clearTombstone(kind: String, key: String)

    @Query("DELETE FROM tombstones")
    suspend fun clearTombstones()

    @Query("SELECT * FROM entries WHERE updatedAt > :since")
    suspend fun entriesSince(since: Long): List<EntryEntity>

    @Query("SELECT * FROM deck_cards WHERE updatedAt > :since")
    suspend fun deckCardsSince(since: Long): List<DeckCardEntity>

    @Query("SELECT * FROM tombstones WHERE deletedAt > :since")
    suspend fun tombstonesSince(since: Long): List<TombstoneEntity>

    @Query("SELECT * FROM tombstones WHERE kind = :kind AND itemKey = :key")
    suspend fun tombstone(kind: String, key: String): TombstoneEntity?

    @Query("SELECT * FROM cards WHERE id IN (:ids)")
    suspend fun cardsByIds(ids: List<String>): List<CardEntity>

    @Query("SELECT * FROM decks WHERE uid = :uid")
    suspend fun deckByUid(uid: String): DeckEntity?

    @Query("SELECT * FROM deck_cards WHERE deckId = :deckId AND oracleId = :oracleId")
    fun deckCardsFlow(deckId: Long, oracleId: String): Flow<List<DeckCardEntity>>

    @Query("SELECT * FROM deck_cards WHERE deckId = :deckId")
    suspend fun deckCardsOf(deckId: Long): List<DeckCardEntity>

    @Query("SELECT * FROM decks ORDER BY name COLLATE NOCASE")
    fun decksFlow(): Flow<List<DeckEntity>>

    @Query("SELECT id FROM cards")
    suspend fun allCardIds(): List<String>

    @Query("SELECT dc.deckId AS deckId, $DECK_LINE_COLUMNS")
    fun allDeckLines(): Flow<List<DeckLineRow>>

    @Query("SELECT $DECK_LINE_COLUMNS WHERE dc.deckId = :deckId ORDER BY cards.cmc, cards.name")
    fun deckLines(deckId: Long): Flow<List<DeckLine>>

    @Query("SELECT * FROM deck_cards WHERE deckId = :deckId AND oracleId = :oracleId AND board = :board")
    suspend fun deckCard(deckId: Long, oracleId: String, board: String): DeckCardEntity?

    @Upsert
    suspend fun upsertDeckCard(card: DeckCardEntity)

    @Query("DELETE FROM deck_cards WHERE deckId = :deckId AND oracleId = :oracleId AND board = :board")
    suspend fun deleteDeckCard(deckId: Long, oracleId: String, board: String)

    @Query("SELECT DISTINCT cardId FROM deck_cards")
    suspend fun deckCardIds(): List<String>

    @Query(
        "SELECT d.id AS id, d.name AS name, dc.quantity AS quantity, dc.board AS board FROM deck_cards dc " +
            "JOIN decks d ON d.id = dc.deckId WHERE dc.oracleId = :oracleId ORDER BY d.name COLLATE NOCASE"
    )
    fun decksWithCard(oracleId: String): Flow<List<DeckUse>>
}
