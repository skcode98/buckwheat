package com.danilkinkin.buckwheat.di

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.billbreakdown.data.BillDetailDao
import com.danilkinkin.buckwheat.data.RestedBudgetDistributionMethod
import com.danilkinkin.buckwheat.settings.nearestGoal
import com.danilkinkin.buckwheat.data.normalizePeriodStart
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.util.DAY
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.dao.BudgetPeriodDao
import com.danilkinkin.buckwheat.data.dao.SavedCategoryDao
import com.danilkinkin.buckwheat.data.dao.SavedTagDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BalanceSnapshot
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.data.categories.CategoryAssignmentScheduler
import com.danilkinkin.buckwheat.data.categories.MerchantCategoryMemory
import com.danilkinkin.buckwheat.data.categories.offlineCategoryOrNull
import com.danilkinkin.buckwheat.errorForReport
import com.danilkinkin.buckwheat.notifications.OverspendingNotifier
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.util.countDays
import com.danilkinkin.buckwheat.util.isSameDay
import com.danilkinkin.buckwheat.util.roundToDay
import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.util.toLocalDateTime
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.firstOrNull
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth
import java.util.Date
import javax.inject.Inject

val currencyStoreKey = stringPreferencesKey("currency")
val restedBudgetDistributionMethodStoreKey = stringPreferencesKey("restedBudgetDistributionMethod")
val hideOverspendingWarnStoreKey = booleanPreferencesKey("hideOverspendingWarn")

val budgetStoreKey = stringPreferencesKey("budget")
val spentStoreKey = stringPreferencesKey("spent")
val dailyBudgetStoreKey = stringPreferencesKey("dailyBudget")
val spentFromDailyBudgetStoreKey = stringPreferencesKey("spentFromDailyBudget")
val lastChangeDailyBudgetDateStoreKey = longPreferencesKey("lastChangeDailyBudgetDate")
val lastRecurringAppliedDateStoreKey = longPreferencesKey("lastRecurringAppliedDate")
val startPeriodDateStoreKey = longPreferencesKey("startPeriodDate")
val finishPeriodDateStoreKey = longPreferencesKey("finishPeriodDate")
val finishPeriodActualDateStoreKey = longPreferencesKey("finishPeriodActualDate")
val lastAutoExportedPeriodStartStoreKey = longPreferencesKey("lastAutoExportedPeriodStart")
// Transient flag: true once the daily overspend notification has been posted for the
// current day's crossing, reset when spending returns at or under the daily budget.
val overspendNotifiedStoreKey = booleanPreferencesKey("overspendNotified")

// Fire the instant overspend notification only once per crossing: when spending was at or
// under the daily budget before this transaction and went over with it, and we haven't
// already notified for this crossing.
fun shouldNotifyOverspend(
    wasOver: Boolean,
    nowOver: Boolean,
    alreadyNotified: Boolean,
): Boolean = nowOver && !wasOver && !alreadyNotified

class SpendsRepository @Inject constructor(
    @ApplicationContext val context: Context,
    private val transactionDao: TransactionDao,
    private val savedTagDao: SavedTagDao,
    private val savedCategoryDao: SavedCategoryDao,
    private val budgetPeriodDao: BudgetPeriodDao,
    private val getCurrentDateUseCase: GetCurrentDateUseCase,
    private val categoryAssignmentScheduler: CategoryAssignmentScheduler,
    private val categoryCapTracker: CategoryCapTracker,
    private val budgetCalculator: BudgetCalculator,
    private val accountDao: AccountDao,
    private val db: DatabaseModule,
    private val billDetailDao: BillDetailDao,
) {
    fun getAllTransactions(): Flow<List<Transaction>> = transactionDao.getAll()
    fun getAllArchivedTransactions(): Flow<List<ArchivedTransaction>> = budgetPeriodDao.getAllArchived()
    fun getAllBudgetPeriods(): Flow<List<BudgetPeriod>> = budgetPeriodDao.getAll()
    fun getAllSpends(): Flow<List<Transaction>> = transactionDao.getAll(TransactionType.SPENT)

    // ── Multi-account support (Item 2) ──────────────────────────────────────────────
    // Balances are lifetime figures (initial + income − spent over current + archived
    // rows); see AccountBalances. Archived accounts stay in the balance map so their
    // history never disappears from totals.
    fun getAccounts(): Flow<List<Account>> = accountDao.getAll()

    fun getAllAccounts(): Flow<List<Account>> = accountDao.getAllIncludingArchived()

    fun getAccountBalances(): Flow<Map<Long, BigDecimal>> = combine(
        accountDao.getAllIncludingArchived(),
        transactionDao.getAll(),
        budgetPeriodDao.getAllArchived(),
        db.balanceSnapshotDao().getAll(),
    ) { accounts, transactions, archived, snapshots ->
        AccountBalances.calculate(accounts, transactions, archived, snapshots)
    }

    // Balance checkpoints: user-confirmed real balances per account (see BalanceSnapshot).
    // The latest one supersedes older history; nothing else in the app changes.
    fun getBalanceSnapshots(): Flow<List<BalanceSnapshot>> = db.balanceSnapshotDao().getAll()

    suspend fun saveBalanceSnapshot(
        accountId: Long,
        balance: BigDecimal,
        date: Date = getCurrentDateUseCase(),
        note: String = "",
    ): Long = db.balanceSnapshotDao().insert(
        BalanceSnapshot(accountId = accountId, balance = balance, date = date, note = note.trim())
    )

    suspend fun deleteBalanceSnapshot(id: Long) {
        db.balanceSnapshotDao().deleteById(id)
    }

    suspend fun getDefaultAccountId(): Long? =
        com.danilkinkin.buckwheat.accounts.AccountBalances.defaultAccountId(accountDao.getAllNow())

    // Pin one account as the default (new spends + null-account legacy rows resolve
    // here). Transactional in the DAO; archiving the pinned account clears the flag
    // so the lowest-id fallback takes over cleanly.
    suspend fun setDefaultAccount(id: Long) {
        accountDao.setDefaultAccountTx(id)
    }

    suspend fun createAccount(
        name: String,
        type: com.danilkinkin.buckwheat.data.entities.AccountType,
        currencyCode: String = "",
        initialBalance: BigDecimal = BigDecimal.ZERO,
        last4Digits: String = "",
        creditLimit: BigDecimal = BigDecimal.ZERO,
        icon: String = "",
        color: Int = -1,
    ): Long = accountDao.insert(
        Account(
            name = name.trim(),
            type = type,
            currencyCode = currencyCode.trim(),
            initialBalance = initialBalance,
            last4Digits = last4Digits.trim(),
            creditLimit = creditLimit,
            icon = icon,
            color = color,
        )
    )

    suspend fun updateAccount(account: Account) {
        accountDao.update(account)
    }

    // Archive (never hard-delete): transactions keep pointing at the account and its
    // balance stays computable. The last remaining active account cannot be archived —
    // the editor always needs somewhere to record new spends.
    suspend fun archiveAccount(id: Long): Boolean {
        val active = accountDao.getAllNow().filter { !it.archived }
        if (active.size <= 1) return false
        val wasDefault = accountDao.getById(id)?.isDefault == true
        accountDao.archiveById(id)
        if (wasDefault) accountDao.clearDefaults()
        return true
    }

    suspend fun unarchiveAccount(id: Long) {
        accountDao.unarchiveById(id)
    }

    // A mistyped transfer must be removable: deleting the row restores both balances
    // (balances are derived from rows, so no counter adjustments are needed).
    suspend fun deleteTransfer(uid: Int) {
        transactionDao.deleteById(uid)
    }

    // Move money between accounts as a single TRANSFER row (value is the amount leaving
    // the source account into toAccountId). No budget counters change: a transfer is
    // neither spend nor income for the period budget.
    suspend fun transfer(
        fromAccountId: Long,
        toAccountId: Long,
        amount: BigDecimal,
        date: Date = getCurrentDateUseCase(),
        comment: String = "",
    ): Boolean {
        if (amount <= BigDecimal.ZERO || fromAccountId == toAccountId) return false
        transactionDao.insert(
            Transaction(
                type = TransactionType.TRANSFER,
                value = amount.setScale(2, RoundingMode.HALF_EVEN),
                date = date,
                comment = comment.trim(),
                accountId = fromAccountId,
                toAccountId = toAccountId,
            )
        )
        return true
    }

    fun getTransactionsInRange(startDate: Date, endDate: Date): Flow<List<Transaction>> =
        transactionDao.getAll(startDate.time, endDate.time)
    fun getSpendsInRange(startDate: Date, endDate: Date): Flow<List<Transaction>> =
        transactionDao.getAll(TransactionType.SPENT, startDate.time, endDate.time)

    fun getAllTags(): Flow<List<String>> = combine(
        transactionDao.getAll().map { deriveTags(it.map { t -> t.comment }) },
        budgetPeriodDao.getAllArchived().map { deriveTags(it.map { a -> a.comment }) },
        savedTagDao.getAll().map { tags -> tags.map { it.name } },
    ) { transactionTags, archivedTags, savedTags ->
        (transactionTags + archivedTags + savedTags).distinct()
    }

    // Distinct non-null category values referenced by transactions (current period only —
    // archived records don't carry a category column) merged with the user's saved custom
    // categories. Categories that exist only on transactions (e.g. a saved category that was
    // later deleted) surface here so the management sheet can offer to re-save them.
    fun getAllCategories(): Flow<List<String>> = combine(
        transactionDao.getAll().map { it.mapNotNull { t -> t.category }.distinct() },
        savedCategoryDao.getAll().map { categories -> categories.map { it.name } },
    ) { transactionCategories, savedCategories ->
        (transactionCategories + savedCategories).distinct()
    }

    private fun deriveTags(comments: List<String>): List<String> =
        comments
            .asSequence()
            .filter { it.isNotEmpty() }
            .groupBy { it }
            .map { it.key to it.value.size }
            .sortedBy { -it.second }
            .map { it.first }
            .distinct()
            .toList()

    fun getBudget() = context.budgetDataStore.data.map {
        (it[budgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_EVEN)
    }

    fun getSpent() = context.budgetDataStore.data.map {
        (it[spentStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_EVEN)
    }

    fun getDailyBudget() = context.budgetDataStore.data.map {
        (it[dailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_EVEN)
    }

    fun getSpentFromDailyBudget() = context.budgetDataStore.data.map {
        (it[spentFromDailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_EVEN)
    }

    // True period spend total: the rolled-over counter plus today's spends (which live in
    // spentFromDailyBudget until the day rollover merges them into spent). Prefer this
    // over getSpent() anywhere a single "spent this period" figure is shown or sent.
    fun getPeriodSpent() = combine(getSpent(), getSpentFromDailyBudget()) { spent, todaySpent ->
        (spent + todaySpent).setScale(2, RoundingMode.HALF_EVEN)
    }

    fun getStartPeriodDate() = context.budgetDataStore.data.map {
        it[startPeriodDateStoreKey]?.let { value -> Date(value) } ?: getCurrentDateUseCase()
    }

    fun getFinishPeriodDate() = context.budgetDataStore.data.map {
        it[finishPeriodDateStoreKey]?.let { value -> Date(value) }
    }

    fun getFinishPeriodActualDate() = context.budgetDataStore.data.map {
        it[finishPeriodActualDateStoreKey]?.let { value -> Date(value) }
    }

    fun getLastChangeDailyBudgetDate() = context.budgetDataStore.data.map {
        it[lastChangeDailyBudgetDateStoreKey]?.let { value -> Date(value) }
    }

    fun getLastRecurringAppliedDate() = context.budgetDataStore.data.map {
        it[lastRecurringAppliedDateStoreKey]?.let { value -> Date(value) }
    }

    // Records that the daily-budget redistribution prompt was handled for today, without
    // folding spentFromDailyBudget (used when the user dismisses the ASK sheet).
    suspend fun markDailyBudgetDistributionHandled() {
        context.budgetDataStore.edit {
            it[lastChangeDailyBudgetDateStoreKey] = roundToDay(getCurrentDateUseCase()).time
        }
    }

    suspend fun setLastRecurringAppliedDate(date: Date) {
        context.budgetDataStore.edit {
            it[lastRecurringAppliedDateStoreKey] = roundToDay(date).time
        }
    }

    fun getCurrency() = context.budgetDataStore.data.map {
        it[currencyStoreKey]?.let { value ->
            ExtendCurrency.getInstance(value)
        } ?: ExtendCurrency.getInstance("INR")
    }

    fun getRestedBudgetDistributionMethod() = context.budgetDataStore.data.map { it ->
        it[restedBudgetDistributionMethodStoreKey]?.let { value ->
            runCatching {
                RestedBudgetDistributionMethod.valueOf(value)
            }.getOrDefault(RestedBudgetDistributionMethod.ASK)
        } ?: RestedBudgetDistributionMethod.ASK
    }

    fun getHideOverspendingWarn() = context.budgetDataStore.data.map {
        it[hideOverspendingWarnStoreKey] ?: false
    }


    suspend fun changeDisplayCurrency(currency: ExtendCurrency) {
        context.budgetDataStore.edit {
            it[currencyStoreKey] = currency.value ?: ""
        }
    }

    suspend fun changeRestedBudgetDistributionMethod(method: RestedBudgetDistributionMethod) {
        context.budgetDataStore.edit {
            it[restedBudgetDistributionMethodStoreKey] = method.toString()
        }
    }

    // Moves the leftover of today's allowance into the goal with the nearest target
    // date - the same movement as the per-goal "Use leftover" button, without its
    // completion events. Returns the moved amount (zero when nothing moved).
    suspend fun allocateLeftoverToNearestGoal(): BigDecimal {
        val leftover = (
            (getDailyBudget().first()) - (getSpentFromDailyBudget().first())
            ).coerceAtLeast(BigDecimal.ZERO)
        if (leftover <= BigDecimal.ZERO) return BigDecimal.ZERO
        val goal = nearestGoal(db.savingsGoalDao().getAllNow()) ?: return BigDecimal.ZERO
        val remaining = (goal.targetAmount - goal.currentAmount).max(BigDecimal.ZERO)
        val amount = leftover.min(remaining)
        if (amount <= BigDecimal.ZERO || howMuchBudgetRest() < amount) return BigDecimal.ZERO
        val newAmount = goal.currentAmount + amount
        db.savingsGoalDao().update(
            goal.copy(currentAmount = newAmount, completed = newAmount >= goal.targetAmount),
        )
        addSpent(
            Transaction(
                type = TransactionType.SPENT,
                value = amount,
                date = Date(),
                comment = "\u2192 ${goal.name}",
            ),
        )
        return amount
    }

    suspend fun hideOverspendingWarn(hide: Boolean) {
        context.budgetDataStore.edit {
            it[hideOverspendingWarnStoreKey] = hide
        }
    }

    suspend fun setBudget(
        newBudget: BigDecimal,
        newFinishDate: Date,
        newStartDate: Date? = null,
    ) {
        val oldSpent = getSpent().firstOrNull() ?: BigDecimal.ZERO
        val hasStoredTransactions = transactionDao.getAll().first()
            .any { it.type == TransactionType.SPENT }
        // Also check for archived transactions (e.g. from CSV imports for past periods)
        val hasArchivedTransactions = budgetPeriodDao.getAllArchived().first()
            .any { it.type == TransactionType.SPENT }
        val startDate = normalizePeriodStart(
            newStartDate ?: getCurrentDateUseCase(),
            newFinishDate,
            getCurrentDateUseCase(),
        )
        if (oldSpent > BigDecimal.ZERO || hasStoredTransactions || hasArchivedTransactions) {
            archiveCurrentPeriod(startDate)
        }

        context.budgetDataStore.edit {
            it[budgetStoreKey] = newBudget.toString()
            it[spentStoreKey] = BigDecimal.ZERO.toString()
            it[dailyBudgetStoreKey] = BigDecimal.ZERO.toString()
            it[spentFromDailyBudgetStoreKey] = BigDecimal.ZERO.toString()
            it[lastChangeDailyBudgetDateStoreKey] = roundToDay(getCurrentDateUseCase()).time
            it[startPeriodDateStoreKey] = startDate.time
            it[finishPeriodDateStoreKey] = Date(roundToDay(newFinishDate).time + DAY - 1000).time
            it.remove(finishPeriodActualDateStoreKey)

            Log.d(
                "SpendsRepository",
                "Set budget ["
                        + "budget: ${it[budgetStoreKey]} "
                        + "start date: ${it[startPeriodDateStoreKey]?.let { d -> Date(d) } ?: "null"} "
                        + "finish date: ${it[finishPeriodDateStoreKey]?.let { d -> Date(d) } ?: "null"}"
                        + "]"
            )
        }

        // Wipe only the old budget-marker rows — real INCOME (imported salary etc.)
        // must survive a budget change. Out-of-period rows survive archiveCurrentPeriod.
        transactionDao.getAllNow()
            .filter { it.isBudgetMarker }
            .forEach { transactionDao.deleteById(it.uid) }
        transactionDao.insert(
            Transaction(
                TransactionType.INCOME,
                newBudget,
                startDate,
                isBudgetMarker = true,
            )
        )

        setDailyBudget(whatBudgetForDay())

        hideOverspendingWarn(false)

        // New period: reset per-category cap crossing bookkeeping so the 80%/100% alerts
        // can fire again against the fresh period's spend totals.
        categoryCapTracker.clearCategoryCapNotifiedNow()
    }

    private suspend fun archiveCurrentPeriod(newPeriodStartDate: Date) {
        val transactions = transactionDao.getAll().firstOrNull() ?: emptyList()
        if (transactions.isEmpty()) return

        val startDate = getStartPeriodDate().firstOrNull()
            ?: transactions.minOf { it.date }
        val finishDate = getFinishPeriodDate().firstOrNull()
            ?: transactions.maxOf { it.date }
        // When a new period starts before the old period's scheduled finish,
        // cap the archived period's finish date at the new start date so
        // "vs previous" comparisons remain valid (the previous period
        // effectively ended when the new one began).
        val actualFinishDate = getFinishPeriodActualDate().firstOrNull()
        val cappedFinishDate = if (finishDate.after(newPeriodStartDate)) {
            newPeriodStartDate
        } else {
            finishDate
        }

        // Only archive transactions that belong to this period. Out-of-period rows
        // (e.g. CSV imports for the next period, recurring backfill before the start)
        // must stay in the active table — they are scope-guarded and must not be
        // archived into a past period.
        val inPeriod = transactions.filter {
            !it.date.before(startDate) && !it.date.after(cappedFinishDate)
        }
        val spends = inPeriod.filter { it.type == TransactionType.SPENT }

        if (inPeriod.isEmpty()) return

        val oldBudget = getBudget().firstOrNull() ?: BigDecimal.ZERO
        val currencyCode = currentCurrencyCode()

        val totalSpent = spends.map { it.value }.fold(BigDecimal.ZERO) { acc, v -> acc + v }

        val periodId = budgetPeriodDao.insert(
            BudgetPeriod(
                budget = oldBudget,
                startDate = startDate,
                finishDate = cappedFinishDate,
                actualFinishDate = actualFinishDate?.takeIf { !it.after(cappedFinishDate) },
                currencyCode = currencyCode,
                totalSpent = totalSpent,
            )
        )

        budgetPeriodDao.insertArchivedTransactions(
            inPeriod.map { tx ->
                ArchivedTransaction(
                    periodId = periodId.toInt(),
                    type = tx.type,
                    value = tx.value,
                    date = tx.date,
                    comment = tx.comment,
                    category = tx.category,
                    accountId = tx.accountId,
                    toAccountId = tx.toAccountId,
                    isBudgetMarker = tx.isBudgetMarker,
                )
            }
        )

        Log.d(
            "SpendsRepository",
            "Archived period #$periodId with ${inPeriod.size} transactions "
                    + "(${transactions.size - inPeriod.size} out-of-period kept)"
        )
    }

    suspend fun changeBudget(
        newBudget: BigDecimal,
        newFinishDate: Date,
        newStartDate: Date? = null,
    ) {
        context.budgetDataStore.edit {
            it[budgetStoreKey] = newBudget.toString()
            it[lastChangeDailyBudgetDateStoreKey] = roundToDay(getCurrentDateUseCase()).time
            it[finishPeriodDateStoreKey] = Date(roundToDay(newFinishDate).time + DAY - 1000).time
            if (newStartDate != null) {
                it[startPeriodDateStoreKey] = normalizePeriodStart(
                    newStartDate,
                    newFinishDate,
                    getCurrentDateUseCase(),
                ).time
            }
            it.remove(finishPeriodActualDateStoreKey)

            Log.d(
                "SpendsRepository",
                "Change budget ["
                        + "budget: ${it[budgetStoreKey]} "
                        + "start date: ${it[startPeriodDateStoreKey]?.let { d -> Date(d) } ?: "null"} "
                        + "finish date: ${it[finishPeriodDateStoreKey]?.let { d -> Date(d) } ?: "null"}"
                        + "]"
            )
        }

        // Only the synthetic budget-marker rows carry the budget amount; real income
        // (e.g. imported salary) must never be rewritten to the new budget.
        transactionDao.getAllNow()
            .filter { it.isBudgetMarker }
            .forEach { marker ->
                transactionDao.update(marker.copy(value = newBudget))
            }

        updateDailyBudget(whatBudgetForDay())
    }

    suspend fun finishBudget(finishDate: Date) {
        context.budgetDataStore.edit {
            it[finishPeriodActualDateStoreKey] = finishDate.time

            Log.d(
                "SpendsRepository",
                "Finish budget ["
                        + "budget: ${it[budgetStoreKey]} "
                        + "start date: ${it[startPeriodDateStoreKey]?.let { d -> Date(d) } ?: "null"} "
                        + "actual finish date: ${it[finishPeriodActualDateStoreKey]?.let { d -> Date(d) } ?: "null"}"
                        + "finish date: ${it[finishPeriodDateStoreKey]?.let { d -> Date(d) } ?: "null"}"
                        + "]"
            )
        }
    }

    suspend fun updateDailyBudget(newDailyBudget: BigDecimal) {
        context.budgetDataStore.edit {
            it[dailyBudgetStoreKey] = newDailyBudget.toString()
            it[lastChangeDailyBudgetDateStoreKey] = roundToDay(getCurrentDateUseCase()).time
            // Sync the overspend flag with the new budget: raising it clears a stale
            // notification, and after a day-change fold the fresh crossing can notify again.
            val spentFromDailyBudget = it[spentFromDailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
            it[overspendNotifiedStoreKey] = spentFromDailyBudget > newDailyBudget

            Log.d(
                "SpendsRepository",
                "Update daily budget ["
                        + "daily budget: ${it[dailyBudgetStoreKey]} "
                        + "spent: ${it[spentStoreKey]}"
                        + "]"
            )
        }


        transactionDao.getAll(TransactionType.SET_DAILY_BUDGET).first().lastOrNull()
            ?.let { setDailyBudgetTransaction ->
                transactionDao.update(setDailyBudgetTransaction.copy(value = newDailyBudget))
            }
    }

    suspend fun setDailyBudget(newDailyBudget: BigDecimal) {
        context.budgetDataStore.edit {
            val spent: BigDecimal = it[spentStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
            val spentFromDailyBudget: BigDecimal =
                it[spentFromDailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO

            it[dailyBudgetStoreKey] = newDailyBudget.toString()
            it[spentStoreKey] = (spent + spentFromDailyBudget).toString()
            it[lastChangeDailyBudgetDateStoreKey] = roundToDay(getCurrentDateUseCase()).time
            it[spentFromDailyBudgetStoreKey] = BigDecimal.ZERO.toString()
            it[overspendNotifiedStoreKey] = false

            Log.d(
                "SpendsRepository",
                "Set daily budget ["
                        + "daily budget: ${it[dailyBudgetStoreKey]} "
                        + "spent: ${it[spentStoreKey]}"
                        + "]"
            )
        }

        transactionDao.insert(
            Transaction(
                TransactionType.SET_DAILY_BUDGET,
                newDailyBudget,
                getCurrentDateUseCase(),
            )
        )
    }

    suspend fun whatBudgetForDay(
        excludeCurrentDay: Boolean = false,
        applyTodaySpends: Boolean = false,
        notCommittedSpent: BigDecimal = BigDecimal.ZERO
    ): BigDecimal = budgetCalculator.whatBudgetForDay(excludeCurrentDay, applyTodaySpends, notCommittedSpent)

    suspend fun howMuchBudgetRest(): BigDecimal = budgetCalculator.howMuchBudgetRest()

    suspend fun howMuchNotSpent(
        excludeSkippedPart: Boolean = false,
    ): BigDecimal = budgetCalculator.howMuchNotSpent(excludeSkippedPart)

    suspend fun nextDayBudget(
        excludeSkippedPart: Boolean = false,
    ): BigDecimal = budgetCalculator.nextDayBudget(excludeSkippedPart)

    suspend fun howMuchSaved(): BigDecimal = budgetCalculator.howMuchSaved()

    // Self-heal: rebuild the period spend counters from the stored transaction rows so an
    // interrupted add/edit/remove (e.g. an app kill mid-write) never leaves the daily counters
    // permanently drifted. In-period SPENT rows dated today rebuild `spentFromDailyBudget`;
    // in-period rows from earlier days rebuild `spent`. Out-of-period rows are ignored.
    suspend fun reconcileCounters() {
        val prefs = context.budgetDataStore.data.first()
        val startPeriodDate = prefs[startPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return
        val finishPeriodDate = prefs[finishPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return

        val today = getCurrentDateUseCase()
        val inPeriodSpends = transactionDao.getAllNow()
            .filter { it.type == TransactionType.SPENT }
            .filter { !it.date.before(startPeriodDate) && !it.date.after(finishPeriodDate) }

        val newSpentFromDailyBudget = inPeriodSpends
            .filter { isSameDay(it.date, today) }
            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
        val newSpent = inPeriodSpends
            .filter { !isSameDay(it.date, today) }
            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }

        context.budgetDataStore.edit {
            it[spentStoreKey] = newSpent.toString()
            it[spentFromDailyBudgetStoreKey] = newSpentFromDailyBudget.toString()
        }
    }

    suspend fun addSpent(newTransaction: Transaction) {
        // Read all needed DataStore values FIRST, before any modifications
        val prefs = context.budgetDataStore.data.first()
        val startPeriodDate = prefs[startPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return
        val finishPeriodDate = prefs[finishPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return

        // If transaction is outside current period, don't update budget values
        if (newTransaction.date.before(startPeriodDate) || newTransaction.date.after(finishPeriodDate)) {
            // Keep uid: bill_details references the expense by uid, so the row id must be known.
            newTransaction.uid = this.transactionDao.insertConfirmed(newTransaction).toInt()
            categoryCapTracker.checkCategoryCapAlert(newTransaction)
            if (newTransaction.category.isNullOrBlank()) {
                categoryAssignmentScheduler.schedule()
            }
            return
        }

        val dailyBudget = prefs[dailyBudgetStoreKey]?.toBigDecimal() ?: return
        val spent = prefs[spentStoreKey]?.toBigDecimal() ?: return
        val spentFromDailyBudget = prefs[spentFromDailyBudgetStoreKey]?.toBigDecimal() ?: return
        val isToday = isSameDay(newTransaction.date, getCurrentDateUseCase())

        var notifyOverspend = false
        var newSpentFromDailyBudget: BigDecimal? = null
        var newDailyBudget: BigDecimal? = null
        var newSpent: BigDecimal? = null
        var newOverspendNotified = false

        // Calculate new values
        if (isToday) {
            newSpentFromDailyBudget = spentFromDailyBudget + newTransaction.value
            val alreadyNotified = prefs[overspendNotifiedStoreKey] ?: false
            notifyOverspend = shouldNotifyOverspend(
                wasOver = spentFromDailyBudget > dailyBudget,
                nowOver = newSpentFromDailyBudget!! > dailyBudget,
                alreadyNotified = alreadyNotified,
            )
            newOverspendNotified = newSpentFromDailyBudget!! > dailyBudget
        } else {
            val restDays = countDays(finishPeriodDate, getCurrentDateUseCase())
                .coerceAtLeast(1)
            val spreadDeltaSpentPerRestDays = newTransaction.value
                .divide(
                    restDays.toBigDecimal(),
                    2,
                    RoundingMode.HALF_EVEN,
                )

            Log.d(
                "SpendsRepository",
                "Add spent for previous day ["
                        + "spent: $spent "
                        + "dailyBudget: $dailyBudget "
                        + "spreadDeltaSpentPerRestDays: $spreadDeltaSpentPerRestDays "
                        + "spentDate: ${newTransaction.date} "
                        + "getCurrentDateUseCase: ${getCurrentDateUseCase()} "
                        + "countDays: $restDays "
                        + "]"
            )

            newDailyBudget = (dailyBudget - spreadDeltaSpentPerRestDays)
            newSpent = (spent + newTransaction.value)
            newOverspendNotified = false
        }

        // Update DataStore FIRST
        try {
            context.budgetDataStore.edit {
                if (isToday) {
                    it[spentFromDailyBudgetStoreKey] = newSpentFromDailyBudget!!.toString()
                    it[overspendNotifiedStoreKey] = newOverspendNotified
                } else {
                    it[dailyBudgetStoreKey] = newDailyBudget!!.toString()
                    it[spentStoreKey] = newSpent!!.toString()
                    it[overspendNotifiedStoreKey] = false
                }
            }
        } catch (e: Exception) {
            Log.e("SpendsRepository", "addSpent DataStore update failed", e)
            context.errorForReport = e.stackTraceToString()
            return // Don't insert transaction if DataStore failed
        }

        // Insert to DB AFTER successful DataStore update
        newTransaction.uid = this.transactionDao.insertConfirmed(newTransaction).toInt()

        if (notifyOverspend && (context.settingsDataStore.data.first()[overspendNotifyEnabledStoreKey] ?: false)) {
            val freshPrefs = context.budgetDataStore.data.first()
            val freshDailyBudget = freshPrefs[dailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
            val freshSpentFromDailyBudget =
                freshPrefs[spentFromDailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
            val currency = freshPrefs[currencyStoreKey]?.let { ExtendCurrency.getInstance(it) }
                ?: ExtendCurrency.none()
            OverspendingNotifier.notify(context, freshDailyBudget, freshSpentFromDailyBudget, currency)
        }

        categoryCapTracker.checkCategoryCapAlert(newTransaction)

        // Auto-assign a category (offline keywords, then the AI model) to records that have
        // none. Runs in the background on an application-scoped coroutine so the app never
        // blocks — the record is already saved by the time the AI provider answers.
        if (newTransaction.category.isNullOrBlank()) {
            categoryAssignmentScheduler.schedule()
        }
    }

    suspend fun importTransactions(
        transactions: List<Transaction>,
        statementMode: Boolean = false,
    ): Int {
        val existingTxs = transactionDao.getAll().first()

        val filtered: List<Transaction> = if (statementMode) {
            // Statement imports: multiset dedupe on the day key. A row is skipped only
            // when a previous import (or manual entry) already holds that many copies
            // of the same day+amount+merchant — legitimate repeats inside one
            // statement (two identical coffee spends) survive, and re-importing the
            // same file adds nothing. Archived rows count too, so re-imports after a
            // period rollover stay idempotent.
            val existingCounts = mutableMapOf<String, Int>()
            fun bump(key: String) {
                existingCounts[key] = (existingCounts[key] ?: 0) + 1
            }
            // Budget-marker rows are synthetic INCOME (not real money movement) and
            // must never count as existing copies blocking a real import.
            existingTxs.filter { !it.isBudgetMarker }
                .forEach { bump(MerchantCategoryMemory.dayKey(it)) }
            budgetPeriodDao.getAllArchivedNow()
                .filter { !it.isBudgetMarker }
                .forEach {
                    bump(MerchantCategoryMemory.dayKey(it.toTransaction()))
                }
            transactions.filter { tx ->
                val key = MerchantCategoryMemory.dayKey(tx)
                val count = existingCounts[key] ?: 0
                if (count > 0) {
                    existingCounts[key] = count - 1
                    false
                } else {
                    true
                }
            }
        } else {
            // Screenshot/CSV-spend imports: skip rows that already exist (same type,
            // value, date, comment), dedupe repeated rows within the file itself, and
            // drop day-level duplicates even when timestamps differ by minutes.
            val existingKeys = buildSet {
                existingTxs.filter { !it.isBudgetMarker }.forEach { tx ->
                    add("${tx.type}|${tx.value}|${tx.date.time}|${tx.comment}")
                }
                budgetPeriodDao.getAllArchivedNow()
                    .filter { !it.isBudgetMarker }
                    .forEach { tx ->
                        add("${tx.type}|${tx.value}|${tx.date.time}|${tx.comment}")
                    }
            }
            val existingDayKeys = existingTxs.filter { !it.isBudgetMarker }
                .map { MerchantCategoryMemory.dayKey(it) }.toSet()
            val unique = LinkedHashMap<String, Transaction>()
            transactions.forEach { tx ->
                val key = "${tx.type}|${tx.value}|${tx.date.time}|${tx.comment}"
                if (key !in existingKeys && key !in unique &&
                    MerchantCategoryMemory.dayKey(tx) !in existingDayKeys
                ) {
                    unique[key] = tx
                }
            }
            unique.values.toList()
        }
        if (filtered.isEmpty()) return 0

        // Persist the offline keyword category on any imported row that has none, so the
        // assignment is saved with the data and never needs an AI reload later. Rows without
        // a confident keyword match stay uncategorized (display falls back to OTHER).
        val learnedCategories = MerchantCategoryMemory.learn(existingTxs)
        val categorized = filtered.map { transaction ->
            if (transaction.category.isNullOrBlank()) {
                val learnedCategory = MerchantCategoryMemory.categoryFor(
                    transaction.comment,
                    learnedCategories,
                )
                when {
                    learnedCategory != null -> transaction.copy(category = learnedCategory)
                    else -> offlineCategoryOrNull(transaction.comment)
                        ?.let { transaction.copy(category = it.name) }
                        ?: transaction
                }
            } else {
                transaction
            }
        }

        val currentPeriodStart = context.budgetDataStore.data.first()[startPeriodDateStoreKey]
            ?.let { Date(it) }
        val currentPeriodFinish = context.budgetDataStore.data.first()[finishPeriodDateStoreKey]
            ?.let { Date(it) }

        if (currentPeriodStart == null || currentPeriodFinish == null) {
            // No active period: addSpent() would drop these rows because the period prefs
            // are missing, but an import must never lose data. Persist the rows as-is
            // (offline keyword category already applied above) so they survive until a
            // period is set up.
            categorized.forEach { transactionDao.insert(it) }
            categoryAssignmentScheduler.schedule()
            return categorized.size
        }

        val inPeriod = categorized.filter {
            !it.date.before(currentPeriodStart) && !it.date.after(currentPeriodFinish)
        }
        val outOfPeriod = categorized.filter {
            it.date.before(currentPeriodStart) || it.date.after(currentPeriodFinish)
        }

        // Only SPENT rows go through addSpent() (it adjusts period counters). INCOME
        // and other rows insert directly — routing salary through addSpent inflated
        // the spent counter and shrank the session daily budget.
        inPeriod.filter { it.type == TransactionType.SPENT }.forEach { addSpent(it) }
        inPeriod.filter { it.type != TransactionType.SPENT }
            .forEach { transactionDao.insert(it) }
        archiveImported(outOfPeriod)
        // AI categories for the rows keywords couldn't place (both in-period and archived) are
        // assigned in the background — the import itself returns without waiting on the model.
        categoryAssignmentScheduler.schedule()
        return categorized.size
    }

    // Rows that fall outside the active budget period are archived into month buckets
    // (grouped by calendar month) or merged into an already-archived period that covers
    // their date. They must never touch the active table, so they stay out of the budget.
    private suspend fun archiveImported(outOfPeriod: List<Transaction>) {
        if (outOfPeriod.isEmpty()) return

        val existingPeriods = budgetPeriodDao.getAllNow().sortedBy { it.isImported }
        val currencyCode = currentCurrencyCode()
        val monthBucketIds = mutableMapOf<YearMonth, Int>()
        val rowsByPeriod = mutableMapOf<Int, MutableList<Transaction>>()

        outOfPeriod.forEach { tx ->
            val month = YearMonth.from(tx.date.toLocalDateTime())
            val coveringPeriod = existingPeriods.firstOrNull { period ->
                !tx.date.before(period.startDate) && !tx.date.after(period.finishDate)
            }

            val periodId = coveringPeriod?.id ?: monthBucketIds.getOrPut(month) {
                budgetPeriodDao.insert(
                    BudgetPeriod(
                        budget = BigDecimal.ZERO,
                        startDate = month.atDay(1).toDate(),
                        finishDate = Date(month.atEndOfMonth().atTime(23, 59, 59).toDate().time + 999),
                        actualFinishDate = null,
                        currencyCode = currencyCode,
                        totalSpent = BigDecimal.ZERO,
                        isImported = true,
                    )
                ).toInt()
            }

            rowsByPeriod.getOrPut(periodId) { mutableListOf() }.add(tx)
        }

        rowsByPeriod.forEach { (periodId, rows) ->
            val spentDelta = rows
                .filter { it.type == TransactionType.SPENT }
                .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
            val currentTotal = budgetPeriodDao.getById(periodId)?.totalSpent ?: BigDecimal.ZERO
            if (spentDelta > BigDecimal.ZERO) {
                budgetPeriodDao.updateTotalSpent(periodId, (currentTotal + spentDelta).setScale(2))
            }
            budgetPeriodDao.insertArchivedTransactions(
                rows.map { tx ->
                    ArchivedTransaction(
                        periodId = periodId,
                        type = tx.type,
                        value = tx.value,
                        date = tx.date,
                        comment = tx.comment,
                        category = tx.category,
                        accountId = tx.accountId,
                        toAccountId = tx.toAccountId,
                        isBudgetMarker = tx.isBudgetMarker,
                    )
                }
            )
        }
    }

    private suspend fun currentCurrencyCode(): String {
        val currency = getCurrency().firstOrNull()
        return when (currency?.type) {
            ExtendCurrency.Type.CUSTOM -> currency.value ?: ""
            ExtendCurrency.Type.NONE -> ""
            else -> currency?.value ?: ""
        }
    }

    suspend fun editSpent(oldTransaction: Transaction, newTransaction: Transaction) {
        // Read all needed DataStore values FIRST, before any modifications
        val prefs = context.budgetDataStore.data.first()
        val startPeriodDate = prefs[startPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return
        val finishPeriodDate = prefs[finishPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return

        // If both transactions are outside current period, just update DB
        val oldOutside = oldTransaction.date.before(startPeriodDate) || oldTransaction.date.after(finishPeriodDate)
        val newOutside = newTransaction.date.before(startPeriodDate) || newTransaction.date.after(finishPeriodDate)
        if (oldOutside && newOutside) {
            val bill = billDetailDao.getByParentNow(oldTransaction.uid)
            db.withTransaction {
                transactionDao.deleteById(oldTransaction.uid)
                newTransaction.uid = transactionDao.insertConfirmed(newTransaction).toInt()
                bill?.let { billDetailDao.reparentById(it.id, newTransaction.uid, Date()) }
            }
            categoryCapTracker.resyncCategoryCapNotified(oldTransaction)
            categoryCapTracker.checkCategoryCapAlert(newTransaction)
            return
        }

        val lastChangeDailyBudgetDate = prefs[lastChangeDailyBudgetDateStoreKey]
            ?.let { value -> Date(value) }
        val foldRanToday = lastChangeDailyBudgetDate !== null
                && isSameDay(lastChangeDailyBudgetDate, getCurrentDateUseCase())
        val oldIsToday = isSameDay(oldTransaction.date, getCurrentDateUseCase())
        val newIsToday = isSameDay(newTransaction.date, getCurrentDateUseCase())
        val bothToday = (oldIsToday || !foldRanToday) && (newIsToday || !foldRanToday) && oldIsToday && newIsToday

        var newSpentFromDailyBudget: BigDecimal? = null
        var newDailyBudget: BigDecimal? = null
        var newSpent: BigDecimal? = null
        var newOverspendNotified = false

        if (bothToday) {
            val spentFromDailyBudget = prefs[spentFromDailyBudgetStoreKey]?.toBigDecimal() ?: return
            val dailyBudget = prefs[dailyBudgetStoreKey]?.toBigDecimal() ?: return
            val delta = newTransaction.value.subtract(oldTransaction.value)
            newSpentFromDailyBudget = (spentFromDailyBudget + delta).coerceAtLeast(BigDecimal.ZERO)
            newOverspendNotified = newSpentFromDailyBudget!! > dailyBudget
        } else {
            // removeSpent + addSpent re-inserts the row: keep the bill attached by repointing
            // it to the fresh uid afterwards (or drop it if the insert never happened).
            val bill = billDetailDao.getByParentNow(oldTransaction.uid)
            removeSpent(oldTransaction, silent = true)
            addSpent(newTransaction)
            if (bill != null) {
                if (transactionDao.getById(newTransaction.uid) != null) {
                    billDetailDao.reparentById(bill.id, newTransaction.uid, Date())
                } else {
                    billDetailDao.deleteById(bill.id)
                }
            }
            return
        }

        try {
            context.budgetDataStore.edit {
                it[spentFromDailyBudgetStoreKey] = newSpentFromDailyBudget!!.toString()
                it[overspendNotifiedStoreKey] = newOverspendNotified
            }
        } catch (e: Exception) {
            Log.e("SpendsRepository", "editSpent DataStore update failed", e)
            context.errorForReport = e.stackTraceToString()
            return
        }

        val bill = billDetailDao.getByParentNow(oldTransaction.uid)
        db.withTransaction {
            transactionDao.deleteById(oldTransaction.uid)
            newTransaction.uid = transactionDao.insertConfirmed(newTransaction).toInt()
            bill?.let { billDetailDao.reparentById(it.id, newTransaction.uid, Date()) }
        }
        categoryCapTracker.resyncCategoryCapNotified(oldTransaction)
        categoryCapTracker.checkCategoryCapAlert(newTransaction)
    }

    suspend fun setSpentCategory(transaction: Transaction, category: String?) {
        transactionDao.updateCategory(transaction.uid, category)
        categoryCapTracker.resyncCategoryCapNotified(transaction)
        categoryCapTracker.checkCategoryCapAlert(transaction.copy(category = category))
    }

    suspend fun removeSpent(transactionForRemove: Transaction, silent: Boolean = false) {
        // Read all needed DataStore values FIRST, before any modifications
        val prefs = context.budgetDataStore.data.first()
        val startPeriodDate = prefs[startPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return
        val finishPeriodDate = prefs[finishPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return

        // If transaction is outside current period, just delete from DB
        if (transactionForRemove.date.before(startPeriodDate) || transactionForRemove.date.after(finishPeriodDate)) {
            this.transactionDao.deleteById(transactionForRemove.uid)
            categoryCapTracker.resyncCategoryCapNotified(transactionForRemove)
            return
        }

        val lastChangeDailyBudgetDate = prefs[lastChangeDailyBudgetDateStoreKey]
            ?.let { value -> Date(value) }

        // The daily-budget fold (setDailyBudget) moves yesterday's spends from
        // `spentFromDailyBudget` into `spent`. So the counter a removal must touch is
        // decided by whether that fold has already run today — not merely by the
        // transaction's date. Otherwise removing a previous-day spend before the fold
        // runs would drain `spent` and leave a stale value in `spentFromDailyBudget`.
        val foldRanToday = lastChangeDailyBudgetDate !== null
                && isSameDay(lastChangeDailyBudgetDate, getCurrentDateUseCase())
        val transactionIsToday = isSameDay(transactionForRemove.date, getCurrentDateUseCase())

        var newSpentFromDailyBudget: BigDecimal? = null
        var newDailyBudget: BigDecimal? = null
        var newSpent: BigDecimal? = null
        var newOverspendNotified = false

        // Calculate new values
        if (transactionIsToday || !foldRanToday) {
            val spentFromDailyBudget = prefs[spentFromDailyBudgetStoreKey]?.toBigDecimal() ?: return
            val dailyBudget = prefs[dailyBudgetStoreKey]?.toBigDecimal() ?: return

            newSpentFromDailyBudget = (spentFromDailyBudget - transactionForRemove.value)
                .coerceAtLeast(BigDecimal.ZERO)
            newOverspendNotified = newSpentFromDailyBudget!! > dailyBudget
        } else {
            val dailyBudget = prefs[dailyBudgetStoreKey]?.toBigDecimal() ?: return
            val spent = prefs[spentStoreKey]?.toBigDecimal() ?: return

            val restDays = countDays(finishPeriodDate, getCurrentDateUseCase())
                .coerceAtLeast(1)
            val spreadDeltaSpentPerRestDays = transactionForRemove.value
                .divide(
                    restDays.toBigDecimal(),
                    2,
                    RoundingMode.HALF_EVEN,
                )

            Log.d(
                "SpendsRepository",
                "Remove spent from previous day { "
                        + transactionForRemove
                        + " } ["
                        + "spent: $spent "
                        + "dailyBudget: $dailyBudget "
                        + "spreadDeltaSpentPerRestDays: $spreadDeltaSpentPerRestDays "
                        + "spentDate: ${transactionForRemove.date} "
                        + "getCurrentDateUseCase: ${getCurrentDateUseCase()} "
                        + "countDays: $restDays "
                        + "]"
            )

            newDailyBudget = (dailyBudget + spreadDeltaSpentPerRestDays)
            newSpent = (spent - transactionForRemove.value)
                .coerceAtLeast(BigDecimal.ZERO)
        }

        // Update DataStore FIRST
        try {
            context.budgetDataStore.edit {
                if (transactionIsToday || !foldRanToday) {
                    it[spentFromDailyBudgetStoreKey] = newSpentFromDailyBudget!!.toString()
                    it[overspendNotifiedStoreKey] = newOverspendNotified
                } else {
                    it[dailyBudgetStoreKey] = newDailyBudget!!.toString()
                    it[spentStoreKey] = newSpent!!.toString()
                }
            }
        } catch (e: Exception) {
            Log.e("SpendsRepository", "removeSpent DataStore update failed", e)
            context.errorForReport = e.stackTraceToString()
            return // Don't delete transaction if DataStore failed
        }

        // Delete from DB AFTER successful DataStore update
        val deletedRows = this.transactionDao.deleteById(transactionForRemove.uid)
        if (deletedRows == 0) {
            // Transaction already deleted or not found - log but continue
            Log.w("SpendsRepository", "removeSpent: transaction not found in DB (uid=${transactionForRemove.uid})")
        }

        categoryCapTracker.resyncCategoryCapNotified(transactionForRemove)
    }

    // Bulk removal with the same counter rules as removeSpent, applied ONCE for the
    // whole batch (aggregated deltas) and one transactional delete — a process
    // death mid-batch can no longer leave a half-deleted selection behind.
    suspend fun removeSpendsBulk(transactions: List<Transaction>) {
        if (transactions.isEmpty()) return
        val prefs = context.budgetDataStore.data.first()
        val startPeriodDate = prefs[startPeriodDateStoreKey]?.let { Date(it) } ?: return
        val finishPeriodDate = prefs[finishPeriodDateStoreKey]?.let { Date(it) } ?: return

        val today = getCurrentDateUseCase()
        val lastChangeDailyBudgetDate = prefs[lastChangeDailyBudgetDateStoreKey]
            ?.let { Date(it) }
        val foldRanToday = lastChangeDailyBudgetDate !== null &&
            isSameDay(lastChangeDailyBudgetDate, today)

        val inPeriod = transactions.filter {
            !it.date.before(startPeriodDate) && !it.date.after(finishPeriodDate)
        }
        val todayGroup = inPeriod.filter { isSameDay(it.date, today) || !foldRanToday }
        val previousGroup = inPeriod.filter { !(isSameDay(it.date, today) || !foldRanToday) }

        try {
            context.budgetDataStore.edit { store ->
                if (todayGroup.isNotEmpty()) {
                    val current = store[spentFromDailyBudgetStoreKey]?.toBigDecimal()
                        ?: BigDecimal.ZERO
                    val dailyBudget = store[dailyBudgetStoreKey]?.toBigDecimal()
                        ?: BigDecimal.ZERO
                    val total = todayGroup.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
                    val updated = (current - total).coerceAtLeast(BigDecimal.ZERO)
                    store[spentFromDailyBudgetStoreKey] = updated.toString()
                    store[overspendNotifiedStoreKey] = updated > dailyBudget
                }
                if (previousGroup.isNotEmpty()) {
                    val spent = store[spentStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val dailyBudget = store[dailyBudgetStoreKey]?.toBigDecimal()
                        ?: BigDecimal.ZERO
                    val total = previousGroup.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
                    val restDays = countDays(finishPeriodDate, today).coerceAtLeast(1)
                    val spread = total.divide(restDays.toBigDecimal(), 2, RoundingMode.HALF_EVEN)
                    store[dailyBudgetStoreKey] = (dailyBudget + spread).toString()
                    store[spentStoreKey] =
                        (spent - total).coerceAtLeast(BigDecimal.ZERO).toString()
                }
            }
        } catch (e: Exception) {
            Log.e("SpendsRepository", "removeSpendsBulk DataStore update failed", e)
            context.errorForReport = e.stackTraceToString()
            return
        }

        transactionDao.deleteByUids(transactions.map { it.uid })
        transactions.forEach { categoryCapTracker.resyncCategoryCapNotified(it) }
    }

    suspend fun setSpentCategoryBulk(transactions: List<Transaction>, category: String?) {
        if (transactions.isEmpty()) return
        transactionDao.updateCategoryForUids(transactions.map { it.uid }, category)
        transactions.forEach { tx ->
            categoryCapTracker.resyncCategoryCapNotified(tx)
            categoryCapTracker.checkCategoryCapAlert(tx.copy(category = category))
        }
    }
}