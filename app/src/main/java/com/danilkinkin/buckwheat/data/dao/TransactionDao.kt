package com.danilkinkin.buckwheat.data.dao

import kotlinx.coroutines.flow.Flow
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction as RoomTransaction
import androidx.room.Update
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal

// One GROUP BY row for lifetime account balances over SQL totals (no full-history load).
data class AccountMoneyTotal(
    val accountId: Long?,
    val toAccountId: Long?,
    val type: String,
    val total: BigDecimal,
)

// Soft delete: a removed row stays in the table as a tombstone (`is_deleted = 1`,
// `deleted_at` set) until the purge job removes it. Every read that feeds the UI,
// aggregates, balances, AI context, import dedupe, reconcile or backup export filters
// `is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))`. Only point lookups used by bill cleanup/undo/purge (`getById`) and
// the explicit restore/purge queries below see tombstones.
@Dao
interface TransactionDao {
    @Query("UPDATE transactions SET payment_method = :method WHERE uid = :uid AND type = 'SPENT' AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    suspend fun setPaymentMethod(uid: Int, method: String?)

    @Query("SELECT * FROM transactions WHERE is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date ASC")
    fun getAll(): Flow<List<Transaction>>

    // Local background mood tagging reads all live spends (clusters need neighbours) and
    // updates only rows the user has not explicitly rated.
    @Query("SELECT * FROM transactions WHERE type = 'SPENT' AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date ASC")
    suspend fun getSpendsForMoodNow(): List<Transaction>

    @Query(
        "UPDATE transactions SET mood_score = :score, mood_source = :source " +
            "WHERE uid = :uid AND type = 'SPENT' AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) " +
            "AND (mood_source IS NULL OR mood_source != 'MANUAL')",
    )
    suspend fun updateMoodIfUnlocked(uid: Int, score: Int?, source: String): Int

    @Query(
        "UPDATE transactions SET mood_score = NULL, mood_source = NULL " +
            "WHERE mood_score IS NOT NULL OR mood_source IS NOT NULL",
    )
    suspend fun clearTransactionMoods(): Int

    @Query(
        "UPDATE archived_transactions SET mood_score = NULL, mood_source = NULL " +
            "WHERE mood_score IS NOT NULL OR mood_source IS NOT NULL",
    )
    suspend fun clearArchivedMoods(): Int

    @Query("SELECT * FROM transactions WHERE type = :type AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date ASC")
    fun getAll(type: TransactionType): Flow<List<Transaction>>

    @Query(
        "SELECT * FROM transactions WHERE type = :type AND date >= :startDate AND date <= :endDate " +
            "AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date ASC",
    )
    fun getAll(type: TransactionType, startDate: Long, endDate: Long): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE date >= :startDate AND date <= :endDate AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date ASC")
    fun getAll(startDate: Long, endDate: Long): Flow<List<Transaction>>

    // Deliberately unfiltered: bill pruning, restore/purge bookkeeping and the edit path
    // must still find a tombstone by uid.
    @Query("SELECT * FROM transactions WHERE uid = :uid")
    suspend fun getById(uid: Int): Transaction?

    @Query("SELECT * FROM transactions WHERE is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    suspend fun getAllNow(): List<Transaction>

    // Full non-deleted history, including pending/voided rows. Used for backup/restore so
    // hidden-status rows round-trip and are not dropped from exports.
    @Query("SELECT * FROM transactions WHERE is_deleted = 0")
    suspend fun getAllNowIncludingHidden(): List<Transaction>

    // Bounded recent rows for AI context. Avoids loading the full transaction
    // history into memory on every GENERAL chat question.
    @Query("SELECT * FROM transactions WHERE is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date DESC LIMIT :limit")
    suspend fun getRecentNow(limit: Int): List<Transaction>

    @Query(
        "SELECT * FROM transactions WHERE type = :type AND date >= :startDate AND date <= :endDate " +
            "AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date ASC",
    )
    suspend fun getAllNow(type: TransactionType, startDate: Long, endDate: Long): List<Transaction>

    @Query("SELECT * FROM transactions WHERE date >= :startDate AND date <= :endDate AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date ASC")
    suspend fun getAllNowInRange(startDate: Long, endDate: Long): List<Transaction>

    @Query("SELECT COUNT(*) FROM transactions WHERE type = 'SPENT' AND (category IS NULL OR category = '') AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    fun getUncategorizedCount(): Flow<Int>

    // Case-insensitive substring search over comments (SQLite LIKE is ASCII-insensitive).
    // Callers must escape %, _ and \ in [query] and the SQL uses ESCAPE '\'.
    @Query("SELECT * FROM transactions WHERE comment LIKE '%' || :query || '%' ESCAPE '\\' AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date DESC LIMIT :limit")
    suspend fun searchByComment(query: String, limit: Int): List<Transaction>

    @Query("SELECT COUNT(*) FROM transactions WHERE comment LIKE '%' || :query || '%' ESCAPE '\\' AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    suspend fun countByComment(query: String): Int

    // Total spend across ALL matches (the search page itself is capped), so merchant
    // questions ("how much at X?") report the true total, not the first page's sum.
    @Query("SELECT COALESCE(SUM(value), 0) FROM transactions WHERE type = 'SPENT' AND comment LIKE '%' || :query || '%' ESCAPE '\\' AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    suspend fun sumSpentByComment(query: String): BigDecimal

    // Date-bounded variants for merchant questions that name a day/range ("panipuri
    // yesterday"): callers pass the router's explicit slot bounds only, never a
    // defaulted budget period — undated questions stay all-time via the queries above.
    @Query("SELECT * FROM transactions WHERE comment LIKE '%' || :query || '%' ESCAPE '\\' AND date >= :startDate AND date <= :endDate AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date DESC LIMIT :limit")
    suspend fun searchByCommentInRange(query: String, startDate: Long, endDate: Long, limit: Int): List<Transaction>

    @Query("SELECT COUNT(*) FROM transactions WHERE comment LIKE '%' || :query || '%' ESCAPE '\\' AND date >= :startDate AND date <= :endDate AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    suspend fun countByCommentInRange(query: String, startDate: Long, endDate: Long): Int

    @Query("SELECT COALESCE(SUM(value), 0) FROM transactions WHERE type = 'SPENT' AND comment LIKE '%' || :query || '%' ESCAPE '\\' AND date >= :startDate AND date <= :endDate AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    suspend fun sumSpentByCommentInRange(query: String, startDate: Long, endDate: Long): BigDecimal

    // All-time aggregates for AI context/balances. Sums exclude budget markers
    // (synthetic SET-budget rows); count includes every row, matching prior in-memory math.
    @Query("SELECT COUNT(*) FROM transactions WHERE is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    suspend fun countAllNow(): Int

    @Query("SELECT MAX(date) FROM transactions WHERE type = 'INCOME' AND budget_marker = 0 AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    suspend fun lastIncomeDateMillis(): Long?

    @Query("SELECT COALESCE(SUM(value), 0) FROM transactions WHERE type = :type AND budget_marker = 0 AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    suspend fun sumByTypeNow(type: TransactionType): BigDecimal

    @Query(
        "SELECT account_id AS accountId, to_account_id AS toAccountId, type AS type, " +
            "COALESCE(SUM(value), 0) AS total FROM transactions WHERE budget_marker = 0 AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) " +
            "GROUP BY account_id, to_account_id, type",
    )
    suspend fun accountMoneyTotalsNow(): List<AccountMoneyTotal>

    @Insert
    suspend fun insert(vararg transaction: Transaction)

    @Insert
    suspend fun insertConfirmed(transaction: Transaction): Long

    @Insert
    suspend fun insertAll(transactions: List<Transaction>)

    @Update(entity = Transaction::class, onConflict = OnConflictStrategy.REPLACE)
    suspend fun update(vararg transaction: Transaction)

    // Soft delete: the row (and its bill link) survives until the purge job removes it.
    @Query("UPDATE transactions SET is_deleted = 1, deleted_at = :deletedAt WHERE uid = :uid AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    suspend fun markDeletedById(uid: Int, deletedAt: Long): Int

    // Loop inside one Room transaction: a bulk selection may exceed SQLite's bound
    // variable limit, and a kill mid-loop must not leave a half-deleted selection.
    @RoomTransaction
    suspend fun markDeletedByUids(uids: List<Int>, deletedAt: Long): Int {
        var marked = 0
        uids.forEach { marked += markDeletedById(it, deletedAt) }
        return marked
    }

    @Query("UPDATE transactions SET is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')), deleted_at = NULL WHERE uid = :uid")
    suspend fun restoreById(uid: Int): Int

    // Hard delete is reserved for maintenance paths (budget markers, edit replacement,
    // backup wipe) and the purge job - never for a user-visible removal.
    @Query("DELETE FROM transactions WHERE uid = :uid")
    suspend fun deleteByIdHard(uid: Int): Int

    @Query("SELECT * FROM transactions WHERE is_deleted = 1")
    suspend fun getAllDeletedNow(): List<Transaction>

    @Query("SELECT * FROM transactions WHERE is_deleted = 1 AND deleted_at IS NOT NULL AND deleted_at < :cutoff")
    suspend fun getDeletedBefore(cutoff: Long): List<Transaction>

    @Query("DELETE FROM transactions WHERE uid IN (:uids) AND is_deleted = 1")
    suspend fun purgeByUids(uids: List<Int>): Int

    @Query("UPDATE transactions SET category = :category, category_source = :source WHERE uid = :uid AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))")
    suspend fun updateCategory(uid: Int, category: String?, source: CategorySource?)

    // Auto-assignment path (AI / keyword / seed): the lock is a SQL predicate, not a
    // read-time snapshot, so a row the user locks while the assignment is in flight
    // keeps the user's choice. Returns the affected rows (0 = locked/deleted meanwhile).
    @Query(
        "UPDATE transactions SET category = :category, category_source = :source " +
            "WHERE uid = :uid AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) AND category_locked = 0",
    )
    suspend fun updateCategoryIfUnlocked(uid: Int, category: String?, source: CategorySource?): Int

    // F10 category learning: a user-set category locks the row, AI/keyword assignment
    // must leave the lock alone. Locked rows are skipped by every auto-assignment path.
    @Query(
        "UPDATE transactions SET category = :category, category_locked = :locked, " +
            "category_source = :source WHERE uid = :uid AND is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED'))",
    )
    suspend fun updateCategoryAndLock(
        uid: Int,
        category: String?,
        locked: Boolean,
        source: CategorySource?,
    ): Int

    // Rows a merchant backfill may rewrite: uncategorized or auto-assigned (unlocked).
    @Query("SELECT * FROM transactions WHERE is_deleted = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) AND category_locked = 0")
    suspend fun getUnlockedForBackfill(): List<Transaction>

    @Query(
        "UPDATE transactions SET category = :category, category_source = :source " +
            "WHERE uid IN (:uids) AND category_locked = 0",
    )
    suspend fun backfillCategory(uids: List<Int>, category: String, source: CategorySource?): Int

    // Rename-all / delete re-home: category is a free-form string shared with every table.
    @Query("UPDATE transactions SET category = :newCategory WHERE category = :oldCategory")
    suspend fun renameCategory(oldCategory: String, newCategory: String): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE category = :category")
    suspend fun countByCategory(category: String): Int

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()

    @RoomTransaction
    suspend fun deleteAllAndInsert(vararg transaction: Transaction) {
        deleteAll()
        insert(*transaction)
    }

    // Bulk category update in ONE Room transaction.
    @RoomTransaction
    suspend fun updateCategoryForUids(uids: List<Int>, category: String?) {
        uids.forEach { updateCategory(it, category, CategorySource.USER) }
    }
}
