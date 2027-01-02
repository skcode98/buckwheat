package com.danilkinkin.buckwheat.data.dao

import kotlinx.coroutines.flow.Flow
import androidx.room.*
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.CategorySource
import java.math.BigDecimal
import java.util.Date

@Dao
interface BudgetPeriodDao {
    @Query("UPDATE archived_transactions SET payment_method = :method WHERE uid = :uid AND type = 'SPENT'")
    suspend fun setPaymentMethod(uid: Int, method: String?)

    @Query("SELECT * FROM budget_periods ORDER BY start_date DESC")
    fun getAll(): Flow<List<BudgetPeriod>>

    @Query("SELECT * FROM budget_periods WHERE id = :id")
    suspend fun getById(id: Int): BudgetPeriod?

    @Query("SELECT * FROM budget_periods")
    suspend fun getAllNow(): List<BudgetPeriod>

    @Insert
    suspend fun insert(period: BudgetPeriod): Long

    @Insert
    suspend fun insertAll(periods: List<BudgetPeriod>)

    @Query("DELETE FROM budget_periods")
    suspend fun deleteAll()

    @Query("SELECT * FROM archived_transactions WHERE period_id = :periodId AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date ASC")
    fun getTransactionsForPeriod(periodId: Int): Flow<List<ArchivedTransaction>>

    @Query("SELECT * FROM archived_transactions WHERE period_id = :periodId AND type = 'SPENT' AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) ORDER BY date ASC")
    fun getSpendsForPeriod(periodId: Int): Flow<List<ArchivedTransaction>>

    @Query("SELECT * FROM archived_transactions")
    suspend fun getAllArchivedNow(): List<ArchivedTransaction>

    @Query("SELECT * FROM archived_transactions WHERE status IS NULL OR status NOT IN ('PENDING','VOIDED')")
    suspend fun getAllArchivedNowCounted(): List<ArchivedTransaction>

    // GROUP BY totals for lifetime balances over archived rows (budget-marker free),
    // so callers avoid loading all archived history into memory.
    @Query(
        "SELECT account_id AS accountId, to_account_id AS toAccountId, type AS type, " +
            "COALESCE(SUM(value), 0) AS total FROM archived_transactions WHERE budget_marker = 0 AND (status IS NULL OR status NOT IN ('PENDING','VOIDED')) " +
            "GROUP BY account_id, to_account_id, type",
    )
    suspend fun archivedAccountMoneyTotalsNow(): List<AccountMoneyTotal>

    @Query("SELECT COUNT(*) FROM archived_transactions WHERE type = 'SPENT' AND (category IS NULL OR category = '')")
    fun getArchivedUncategorizedCount(): Flow<Int>

    @Query("SELECT * FROM archived_transactions ORDER BY date DESC")
    fun getAllArchived(): Flow<List<ArchivedTransaction>>

    @Query("UPDATE budget_periods SET total_spent = :totalSpent WHERE id = :periodId")
    suspend fun updateTotalSpent(periodId: Int, totalSpent: BigDecimal)

    @Query("UPDATE budget_periods SET budget = :budget WHERE id = :id")
    suspend fun updateBudget(id: Int, budget: BigDecimal)

    @Query("UPDATE budget_periods SET start_date = :startDate, finish_date = :finishDate WHERE id = :id")
    suspend fun updateDates(id: Int, startDate: Date, finishDate: Date)

    @Query("DELETE FROM budget_periods WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("DELETE FROM archived_transactions WHERE period_id = :periodId")
    suspend fun deleteArchivedByPeriod(periodId: Int)

    @Query("UPDATE archived_transactions SET category = :category, category_source = :source WHERE uid = :uid")
    suspend fun updateCategory(uid: Int, category: String?, source: CategorySource?)

    // Auto-assignment path: never overwrite a user-locked archived row (see TransactionDao).
    @Query(
        "UPDATE archived_transactions SET category = :category, category_source = :source " +
            "WHERE uid = :uid AND category_locked = 0",
    )
    suspend fun updateCategoryIfUnlocked(uid: Int, category: String?, source: CategorySource?): Int

    @Query(
        "UPDATE archived_transactions SET category = :category, category_locked = :locked, " +
            "category_source = :source WHERE uid = :uid",
    )
    suspend fun updateCategoryAndLock(
        uid: Int,
        category: String?,
        locked: Boolean,
        source: CategorySource?,
    ): Int

    @Query("SELECT * FROM archived_transactions WHERE category_locked = 0")
    suspend fun getUnlockedForBackfill(): List<ArchivedTransaction>

    @Query(
        "UPDATE archived_transactions SET category = :category, category_source = :source " +
            "WHERE uid IN (:uids) AND category_locked = 0",
    )
    suspend fun backfillCategory(uids: List<Int>, category: String, source: CategorySource?): Int

    @Query("UPDATE archived_transactions SET category = :newCategory WHERE category = :oldCategory")
    suspend fun renameCategory(oldCategory: String, newCategory: String): Int

    @Query("SELECT COUNT(*) FROM archived_transactions WHERE category = :category")
    suspend fun countByCategory(category: String): Int

    @Insert
    suspend fun insertArchivedTransactions(transactions: List<ArchivedTransaction>)

    // Scope snapshot of a past period (F11 phase 2). Kept separate from the budget/date
    // editors so editing a plan never touches the archived spend totals.
    @Query(
        "UPDATE budget_periods SET period_type = :periodType, track_type = :trackType, " +
            "budget_type = :budgetType, account_ids = :accountIds, paused = :paused WHERE id = :id",
    )
    suspend fun updateScope(
        id: Int,
        periodType: String,
        trackType: String,
        budgetType: String,
        accountIds: String,
        paused: Boolean,
    )
}
