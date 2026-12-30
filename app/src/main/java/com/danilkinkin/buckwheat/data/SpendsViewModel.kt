package com.danilkinkin.buckwheat.data

import android.content.Context
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.billbreakdown.data.BillRepository
import com.danilkinkin.buckwheat.billbreakdown.data.PendingBillDraftStore
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.island.DynamicIslandController
import com.danilkinkin.buckwheat.island.DynamicIslandTone
import com.danilkinkin.buckwheat.settings.RECURRING_CHARGE_CONFIRM_SHEET
import com.danilkinkin.buckwheat.settings.RECURRING_PAYMENTS_SHEET
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.data.budget.BUDGET_TYPE_EXPENSE
import com.danilkinkin.buckwheat.data.budget.BudgetScope
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_CUSTOM
import com.danilkinkin.buckwheat.data.budget.TRACK_TYPE_ALL
import com.danilkinkin.buckwheat.data.budget.budgetAccountIdsStoreKey
import com.danilkinkin.buckwheat.data.budget.budgetCurrencyStoreKey
import com.danilkinkin.buckwheat.data.budget.budgetPeriodTypeStoreKey
import com.danilkinkin.buckwheat.data.budget.budgetTrackTypeStoreKey
import com.danilkinkin.buckwheat.data.budget.budgetTypeStoreKey
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.normalizeAccountIds
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.dao.RecurringDao
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.archivedWithoutActiveCopies
import com.danilkinkin.buckwheat.data.entities.phaseAnchor
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.di.RemovedBatch
import com.danilkinkin.buckwheat.di.RemovedEntry
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.notifications.PeriodFinishScheduler
import com.danilkinkin.buckwheat.patterns.PatternDataset
import com.danilkinkin.buckwheat.patterns.PatternPeriod
import com.danilkinkin.buckwheat.patterns.PatternSpend
import com.danilkinkin.buckwheat.patterns.TagSuggestion
import com.danilkinkin.buckwheat.patterns.buildTagSuggestions
import com.danilkinkin.buckwheat.patterns.forecast
import com.danilkinkin.buckwheat.rules.RuleApplyResult
import com.danilkinkin.buckwheat.util.AppFeedback
import com.danilkinkin.buckwheat.util.FeedbackEvent
import com.danilkinkin.buckwheat.util.countDaysToToday
import com.danilkinkin.buckwheat.util.isToday
import com.danilkinkin.buckwheat.util.roundToDay
import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.util.toLocalDate
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Date
import javax.inject.Inject

enum class RestedBudgetDistributionMethod { REST, ADD_TODAY, ASK, GOALS }

// One entry in the exact-undo stack: a single removal or a bulk removal.
sealed interface UndoRemoval {
    data class Single(val entry: RemovedEntry) : UndoRemoval
    data class Batch(val batch: RemovedBatch) : UndoRemoval
}

private const val MAX_UNDO_ENTRIES = 20

// Controls how due recurring payments are recorded. OFF leaves them to the daily reminder
// notification, ASK surfaces a one-tap confirm sheet before recording, SILENT records them
// automatically (the historical behavior).
enum class RecurringAutoApplyMode { OFF, ASK, SILENT }

@HiltViewModel
class SpendsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val savedStateHandle: SavedStateHandle,
    private val spendsRepository: SpendsRepository,
    private val recurringDao: RecurringDao,
    private val settingsRepository: SettingsRepository,
    private val billRepository: BillRepository,
    private val pendingBillDraftStore: PendingBillDraftStore,
) : ViewModel() {
    var tags: Flow<List<String>> = spendsRepository.getAllTags()
    var transactions: Flow<List<Transaction>> = spendsRepository.getAllTransactions()
    var spends: Flow<List<Transaction>> = spendsRepository.getAllSpends()
    val archivedTransactions: StateFlow<List<com.danilkinkin.buckwheat.data.entities.ArchivedTransaction>> =
        spendsRepository.getAllArchivedTransactions()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val budgetPeriods: StateFlow<List<com.danilkinkin.buckwheat.data.entities.BudgetPeriod>> =
        spendsRepository.getAllBudgetPeriods()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val budget: StateFlow<BigDecimal> = spendsRepository.getBudget()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BigDecimal.ZERO)
    val spent: StateFlow<BigDecimal> = spendsRepository.getSpent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BigDecimal.ZERO)
    val periodSpent: StateFlow<BigDecimal> = spendsRepository.getPeriodSpent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BigDecimal.ZERO)
    val dailyBudget: StateFlow<BigDecimal> = spendsRepository.getDailyBudget()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BigDecimal.ZERO)
    val spentFromDailyBudget: StateFlow<BigDecimal> = spendsRepository.getSpentFromDailyBudget()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BigDecimal.ZERO)
    val startPeriodDate: StateFlow<Date> = spendsRepository.getStartPeriodDate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Date())
    val finishPeriodDate: StateFlow<Date?> = spendsRepository.getFinishPeriodDate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val finishPeriodActualDate: StateFlow<Date?> = spendsRepository.getFinishPeriodActualDate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val lastChangeDailyBudgetDate: StateFlow<Date?> = spendsRepository.getLastChangeDailyBudgetDate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val periodSpends: StateFlow<List<Transaction>> = combine(
        spends,
        startPeriodDate,
        finishPeriodDate,
    ) { list, start, finish ->
        filterByPeriod(list, start, finish)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val periodTransactions: StateFlow<List<Transaction>> = combine(
        transactions,
        startPeriodDate,
        finishPeriodDate,
    ) { list, start, finish ->
        filterByPeriod(list, start, finish)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currency: StateFlow<ExtendCurrency> = spendsRepository.getCurrency()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ExtendCurrency.none())
    // Currency the active budget was saved in; blank on legacy installs (never paused).
    val budgetCurrency: StateFlow<String> = context.budgetDataStore.data
        .map { it[budgetCurrencyStoreKey].orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")
    // Scope of the active plan (period preset, track/type, account filter).
    val budgetScope: StateFlow<BudgetScope> = context.budgetDataStore.data
        .map { prefs ->
            BudgetScope(
                periodType = prefs[budgetPeriodTypeStoreKey] ?: PERIOD_TYPE_CUSTOM,
                trackType = prefs[budgetTrackTypeStoreKey] ?: TRACK_TYPE_ALL,
                budgetType = prefs[budgetTypeStoreKey] ?: BUDGET_TYPE_EXPENSE,
                accountIds = normalizeAccountIds(prefs[budgetAccountIdsStoreKey].orEmpty()),
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BudgetScope())
    val accounts: StateFlow<List<com.danilkinkin.buckwheat.data.entities.Account>> =
        spendsRepository.getAccounts()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    // periodSpends filtered to the plan's account scope, for budget analytics. History
    // keeps using periodSpends so scoping never hides a transaction from the user.
    val periodBudgetSpends: StateFlow<List<Transaction>> =
        combine(periodSpends, budgetScope, accounts) { list, scope, accountList ->
            val scopeIds = parseAccountIds(scope.accountIds)
            if (scopeIds.isEmpty()) {
                list
            } else {
                val defaultAccountId = AccountBalances.defaultAccountId(accountList)
                list.filter { isAccountInBudgetScope(it.accountId, scopeIds, defaultAccountId) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val accountBalances: StateFlow<Map<Long, BigDecimal>> = spendsRepository.getAccountBalances()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    val recurringTemplates: StateFlow<List<com.danilkinkin.buckwheat.data.entities.RecurringTemplate>> =
        recurringDao.getAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    // Including archived, for name lookups in history (archived spends keep labels).
    val allAccounts: StateFlow<List<com.danilkinkin.buckwheat.data.entities.Account>> =
        spendsRepository.getAllAccounts()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val restedBudgetDistributionMethod: StateFlow<RestedBudgetDistributionMethod> =
        spendsRepository.getRestedBudgetDistributionMethod()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RestedBudgetDistributionMethod.REST)
    val hideOverspendingWarn: StateFlow<Boolean> = spendsRepository.getHideOverspendingWarn()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Multi-account is opt-in: when off, account UI disappears everywhere and new
    // transactions go to the default account (existing account data is preserved).
    val multiAccountEnabled: StateFlow<Boolean> = settingsRepository.isMultiAccountEnabled()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun setMultiAccountEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.switchMultiAccountEnabled(enabled) }
    }

    val lastUsedAccountId: StateFlow<Long?> = settingsRepository.getLastUsedAccountId()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setLastUsedAccountId(accountId: Long) {
        viewModelScope.launch { settingsRepository.setLastUsedAccountId(accountId) }
    }

    val restBudget: StateFlow<BigDecimal> = combine(
        budget,
        spent,
        spentFromDailyBudget,
    ) { b, s, sFromDaily ->
        b - s - sFromDaily
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BigDecimal.ZERO)

    val suggestedBudget: StateFlow<BigDecimal?> = combine(
        budgetPeriods,
        archivedTransactions,
        spends,
        currency,
    ) { periods, archived, currentSpends, cur ->
        if (periods.isEmpty()) return@combine null

        val today = java.time.LocalDate.now()
        // Archived periods keep copies of rows that may still be active: dedupe first.
        val archivedNoCopies = archivedWithoutActiveCopies(
            currentSpends,
            archived.map { it.toTransaction() },
        )
        val allTransactions = archivedNoCopies.map { tx ->
            PatternSpend(
                date = tx.date,
                value = tx.value,
                category = tx.category,
                comment = tx.comment,
            )
        } + currentSpends.filter { it.type == TransactionType.SPENT }.map { tx ->
            PatternSpend(
                date = tx.date,
                value = tx.value,
                category = tx.category,
                comment = tx.comment,
            )
        }

        val patternPeriods = periods.map { p ->
            PatternPeriod(
                start = p.startDate,
                finish = p.finishDate,
                budget = p.budget,
                totalSpent = p.totalSpent,
                isImported = p.isImported,
            )
        }

        val dataset = PatternDataset(
            spends = allTransactions,
            periods = patternPeriods,
            currencyCode = cur.value ?: "",
            today = today,
        )

        val fc = forecast(dataset, BigDecimal.ZERO)
        val avg = fc.monthlyAverage ?: return@combine null
        if (avg <= BigDecimal.ZERO) return@combine null

        val scaled = avg.setScale(0, java.math.RoundingMode.CEILING)
        val magnitude = if (scaled >= BigDecimal(1000)) {
            BigDecimal(100)
        } else if (scaled >= BigDecimal(100)) {
            BigDecimal(10)
        } else {
            BigDecimal(5)
        }
        (scaled / magnitude).setScale(0, java.math.RoundingMode.CEILING) * magnitude
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val tagSuggestions: StateFlow<List<TagSuggestion>> = combine(
        spends,
        archivedTransactions,
        budgetPeriods,
    ) { currentSpends, archived, periods ->
        // Archived periods keep copies of rows that may still be active: dedupe first.
        val archivedNoCopies = archivedWithoutActiveCopies(
            currentSpends,
            archived.map { it.toTransaction() },
        )
        val allSpends = archivedNoCopies.map { tx ->
            PatternSpend(date = tx.date, value = tx.value, category = tx.category, comment = tx.comment)
        } + currentSpends.filter { it.type == TransactionType.SPENT }.map { tx ->
            PatternSpend(date = tx.date, value = tx.value, category = tx.category, comment = tx.comment)
        }

        val allPeriods = periods.map {
            PatternPeriod(it.startDate, it.finishDate, it.budget, it.totalSpent, it.isImported)
        }

        val today = LocalDate.now()
        val dataset = PatternDataset(
            spends = allSpends,
            periods = allPeriods,
            currencyCode = currency.value.value ?: "",
            today = today,
        )

        buildTagSuggestions(dataset)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    var requireDistributionRestedBudget = MutableStateFlow(false)
    var requireSetBudget = MutableStateFlow(false)
    // Set by the paused-budget banner (wallet or analytics): the wallet opens in
    // "apply" mode so the budget can be re-applied in the current currency.
    var requireReapplyBudget = MutableStateFlow(false)
    var periodFinished = MutableStateFlow(false)
    var lastRemovedTransaction: MutableStateFlow<RemovedEntry?> = MutableStateFlow(null)
    var lastRemovedBatch: MutableStateFlow<RemovedBatch?> = MutableStateFlow(null)
    // Last N removals (single or bulk) for multi-level undo. The snackbar still exposes
    // only the latest one, so the current UX is unchanged.
    val undoStack: MutableStateFlow<List<UndoRemoval>> = MutableStateFlow(emptyList())
    var pendingRecurringCharges: MutableStateFlow<List<Transaction>> = MutableStateFlow(emptyList())
    // The template/date mapping behind pendingRecurringCharges (same order), so a
    // confirmed charge can advance only the template it came from.
    private var pendingChargePlan: List<DueRecurringCharge> = emptyList()

    private val changeDayMutex = Mutex()

    init {
        viewModelScope.launch {
            requireSetBudget.value =
                spendsRepository.getLastChangeDailyBudgetDate().first() == null
        }
        runChangeDayAction()
        runScheduledDetectChangeDayTask()
    }

    // Budget handling

    fun reapplyBudget() {
        requireReapplyBudget.value = true
    }

    fun cancelReapplyBudget() {
        requireReapplyBudget.value = false
    }

    // A failed save must reach the caller: both functions report through onError
    // (the wallet shows a snackbar) instead of failing silently or crashing the
    // coroutine, and only a successful save resets the pending-budget state.
    fun setBudget(
        newBudget: BigDecimal,
        newFinishDate: Date,
        newStartDate: Date? = null,
        scope: BudgetScope = BudgetScope(),
        onError: (Throwable) -> Unit = {},
    ) {
        viewModelScope.launch {
            try {
                spendsRepository.setBudget(newBudget, newFinishDate, newStartDate, scope)
            } catch (e: Exception) {
                Log.e("SpendsViewModel", "setBudget failed", e)
                onError(e)
                return@launch
            }

            requireSetBudget.value = false
            requireReapplyBudget.value = false
            periodFinished.value = false
            syncPeriodFinishAlarm(newFinishDate)
            AppFeedback.play(FeedbackEvent.BUDGET_START)
        }
    }

    fun changeBudget(
        newBudget: BigDecimal,
        newFinishDate: Date,
        newStartDate: Date? = null,
        scope: BudgetScope? = null,
        onError: (Throwable) -> Unit = {},
    ) {
        viewModelScope.launch {
            try {
                spendsRepository.changeBudget(newBudget, newFinishDate, newStartDate, scope)
            } catch (e: Exception) {
                Log.e("SpendsViewModel", "changeBudget failed", e)
                onError(e)
                return@launch
            }

            requireSetBudget.value = false
            requireReapplyBudget.value = false
            periodFinished.value = false
            syncPeriodFinishAlarm(newFinishDate)
            AppFeedback.play(FeedbackEvent.BUDGET_CHANGE)
        }
    }

    fun importTransactions(transactions: List<Transaction>, onResult: (Result<Int>) -> Unit = {}) {
        viewModelScope.launch {
            val result = runCatching { spendsRepository.importTransactions(transactions) }
            result.exceptionOrNull()?.let { Log.e("SpendsViewModel", "Import failed", it) }
            onResult(result)
        }
    }

    fun finishBudget() {
        viewModelScope.launch {
            spendsRepository.finishBudget(Date())

            requireSetBudget.value = false
            periodFinished.value = true
            // The period ended now, so the scheduled end-of-period alarm is no longer needed.
            PeriodFinishScheduler.cancel(context)
            AppFeedback.play(FeedbackEvent.BUDGET_COMPLETE)
        }
    }

    fun setDailyBudget(newDailyBudget: BigDecimal) {
        viewModelScope.launch {
            spendsRepository.setDailyBudget(newDailyBudget)
        }
    }

    // Spend handling

    // Last BLOCK reason from the rules engine; the editor shows it and clears it.
    val ruleBlockedBy: MutableStateFlow<String?> = MutableStateFlow(null)

    fun consumeRuleBlocked() {
        ruleBlockedBy.value = null
    }

    // Import must not consume a pending bill from the Home editor. A post-insert
    // notification failure must not invite a second insert of the same draft.
    fun saveScreenshot(tx: Transaction, onResult: (RuleApplyResult?) -> Unit) {
        viewModelScope.launch {
            val result = try {
                spendsRepository.addSpent(tx, fromScreenshot = true)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            onResult(result)
        }
    }

    fun addSpent(
        transactionForAdd: Transaction,
        learnMerchant: Boolean = false,
        onResult: (RuleApplyResult) -> Unit = {},
    ) {
        viewModelScope.launch {
            // Retry after an attachment failure: the spend already exists, so only
            // re-attempt the bill attachment and never insert the expense twice.
            val pendingBeforeAdd = pendingBillDraftStore.peek()
            val savedUid = pendingBeforeAdd?.savedTransactionUid
            if (pendingBeforeAdd != null && savedUid != null) {
                val saved = billRepository.saveDraft(
                    transactionUid = savedUid,
                    draft = pendingBeforeAdd.draft,
                    stagedImage = pendingBeforeAdd.stagedImage,
                    verified = pendingBeforeAdd.verified,
                )
                if (saved.isSuccess) {
                    pendingBillDraftStore.clear()
                    AppFeedback.play(FeedbackEvent.SAVE_SUCCESS)
                    onResult(RuleApplyResult())
                } else {
                    AppFeedback.play(FeedbackEvent.SAVE_BLOCKED)
                    onResult(RuleApplyResult(saveFailed = true, attachmentFailed = true))
                }
                return@launch
            }

            val result = spendsRepository.addSpent(transactionForAdd, learnMerchant)
            result.blockedByRuleName?.let { ruleBlockedBy.value = it }
            if (result.saveFailed) {
                AppFeedback.play(FeedbackEvent.SAVE_BLOCKED)
                onResult(result)
                return@launch
            }
            if (result.blocked) {
                AppFeedback.play(FeedbackEvent.SAVE_BLOCKED)
                onResult(result)
                return@launch
            }

            var finalResult = result
            // A bill draft prepared while creating this expense attaches once
            // the insert has assigned the row id. Failure keeps the draft and
            // remembers the saved transaction so retry does not duplicate it.
            val pending = pendingBillDraftStore.peek()
            if (pending != null && transactionForAdd.uid != 0) {
                val saved = billRepository.saveDraft(
                    transactionUid = transactionForAdd.uid,
                    draft = pending.draft,
                    stagedImage = pending.stagedImage,
                    verified = pending.verified,
                )
                if (saved.isSuccess) {
                    pendingBillDraftStore.clear()
                } else {
                    pendingBillDraftStore.set(pending.copy(savedTransactionUid = transactionForAdd.uid))
                    finalResult = result.copy(attachmentFailed = true)
                }
            }
            AppFeedback.play(
                if (finalResult.attachmentFailed) FeedbackEvent.SAVE_BLOCKED
                else FeedbackEvent.SAVE_SUCCESS
            )
            onResult(finalResult)
        }
    }

    fun editSpent(
        oldTransaction: Transaction,
        newTransaction: Transaction,
        learnMerchant: Boolean = true,
        onResult: (RuleApplyResult) -> Unit = {},
    ) {
        viewModelScope.launch {
            val result = spendsRepository.editSpent(oldTransaction, newTransaction, learnMerchant)
            result.blockedByRuleName?.let { ruleBlockedBy.value = it }
            if (result.saveFailed) {
                AppFeedback.play(FeedbackEvent.SAVE_BLOCKED)
                onResult(result)
                return@launch
            }
            AppFeedback.play(
                if (result.blocked) FeedbackEvent.SAVE_BLOCKED else FeedbackEvent.SAVE_SUCCESS
            )
            onResult(result)
        }
    }

    fun removeSpent(
        transactionForRemove: Transaction,
        silent: Boolean = false,
        onResult: ((Boolean) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            val removed = spendsRepository.removeSpent(transactionForRemove, silent)
            if (removed == null) {
                onResult?.invoke(false)
                return@launch
            }

            if (!silent) {
                pushUndo(UndoRemoval.Single(removed))
                lastRemovedTransaction.value = removed
            }
            onResult?.invoke(true)
        }
    }

    fun undoRemoveSpent(entry: RemovedEntry) {
        viewModelScope.launch {
            spendsRepository.undoRemove(entry)
            dropUndo(UndoRemoval.Single(entry))
        }
    }

    fun removeSpentBulk(transactionsForRemove: List<Transaction>) {
        viewModelScope.launch {
            val batch = spendsRepository.removeSpendsBulk(transactionsForRemove) ?: return@launch
            pushUndo(UndoRemoval.Batch(batch))
            lastRemovedBatch.value = batch
        }
    }

    fun undoRemoveSpentBulk(batch: RemovedBatch) {
        viewModelScope.launch {
            spendsRepository.undoRemove(batch)
            dropUndo(UndoRemoval.Batch(batch))
        }
    }

    // Pops and undoes the most recent removal (stack-level undo for a future UI).
    fun undoLatest() {
        val latest = undoStack.value.lastOrNull() ?: return
        when (latest) {
            is UndoRemoval.Single -> undoRemoveSpent(latest.entry)
            is UndoRemoval.Batch -> undoRemoveSpentBulk(latest.batch)
        }
    }

    private fun pushUndo(action: UndoRemoval) {
        undoStack.value = (undoStack.value + action).takeLast(MAX_UNDO_ENTRIES)
    }

    private fun dropUndo(action: UndoRemoval) {
        undoStack.value = undoStack.value.toMutableList().also { it.remove(action) }
    }

    // onBackfilled receives how many sibling rows followed the new category, so History
    // can report it in a snackbar.
    fun setSpentCategoryBulk(
        transactions: List<Transaction>,
        category: String?,
        onBackfilled: (Int) -> Unit = {},
    ) {
        viewModelScope.launch {
            onBackfilled(spendsRepository.setSpentCategoryBulk(transactions, category))
        }
    }

    // Other

    fun changeDisplayCurrency(currency: ExtendCurrency) {
        viewModelScope.launch {
            spendsRepository.changeDisplayCurrency(currency)
        }
    }

    fun changeRestedBudgetDistributionMethod(method: RestedBudgetDistributionMethod) {
        viewModelScope.launch {
            spendsRepository.changeRestedBudgetDistributionMethod(method)
        }
    }

    fun hideOverspendingWarn(hide: Boolean) {
        viewModelScope.launch {
            spendsRepository.hideOverspendingWarn(hide)
        }
    }

    // Re-arms the one-shot end-of-period notification for the (possibly changed) finish date.
    // Scheduling is opt-in: with the setting off the alarm is cancelled instead. The alarm is
    // always keyed to the same request code, so a new schedule silently replaces any stale one.
    private suspend fun syncPeriodFinishAlarm(finishDate: Date) {
        val enabled = settingsRepository.isPeriodFinishEnabled().first()
        if (enabled) {
            PeriodFinishScheduler.schedule(context, finishDate)
        } else {
            PeriodFinishScheduler.cancel(context)
        }
    }

    // Need to be refactored

    fun howMuchBudgetRest(): StateFlow<BigDecimal> = restBudget

    // Background tasks
    private fun runChangeDayAction() {
        viewModelScope.launch {
            // runChangeDayAction is triggered from init AND from the 5s polling loop, and it
            // suspends on DataStore reads — without a lock two overlapping runs could both
            // pass the "day changed" check and redistribute the budget / charge recurring
            // payments twice.
            changeDayMutex.withLock {
                val lastChangeDailyBudgetDate = spendsRepository.getLastChangeDailyBudgetDate().first()
                val finishPeriodDate = spendsRepository.getFinishPeriodDate().first()
                val finishPeriodActualDate = spendsRepository.getFinishPeriodActualDate().first()
                val dailyBudget = spendsRepository.getDailyBudget().first()
                val spentFromDailyBudget = spendsRepository.getSpentFromDailyBudget().first()
                val restedBudgetDistributionMethod =
                    spendsRepository.getRestedBudgetDistributionMethod().first()

                val finishDayNotReached = if (finishPeriodActualDate === null) {
                    finishPeriodDate !== null
                            && countDaysToToday(finishPeriodDate) > 0
                } else {
                    countDaysToToday(finishPeriodActualDate) > 0
                }

                val finishTimeReached = if (finishPeriodActualDate === null) {
                    finishPeriodDate !== null
                            && finishPeriodDate.time <= Date().time
                } else {
                    finishPeriodActualDate.time <= Date().time
                }

                when {
                    lastChangeDailyBudgetDate !== null
                            && !isToday(lastChangeDailyBudgetDate)
                            && finishDayNotReached -> {
                        if (dailyBudget - spentFromDailyBudget > BigDecimal.ZERO) {
                            when (restedBudgetDistributionMethod) {
                                RestedBudgetDistributionMethod.ASK -> {
                                    requireDistributionRestedBudget.value = true
                                    // One-shot per day: even if the user dismisses the sheet,
                                    // don't re-evaluate this branch every poll (which used to
                                    // freeze the daily budget and double-charge recurring payments).
                                    spendsRepository.markDailyBudgetDistributionHandled()
                                }

                                RestedBudgetDistributionMethod.REST -> {
                                    val whatBudgetForDay =
                                        spendsRepository.whatBudgetForDay(applyTodaySpends = true)
                                    spendsRepository.rolloverDailyBudget(whatBudgetForDay)
                                }

                                RestedBudgetDistributionMethod.ADD_TODAY -> {
                                    val notSpent = spendsRepository.howMuchNotSpent(
                                        excludeSkippedPart = true,
                                    )

                                    spendsRepository.rolloverDailyBudget(notSpent)
                                }

                                RestedBudgetDistributionMethod.GOALS -> {
                                    spendsRepository.allocateLeftoverToNearestGoal()
                                    spendsRepository.rolloverDailyBudget(
                                        spendsRepository.whatBudgetForDay(applyTodaySpends = true),
                                    )
                                }
                            }
                        } else {
                            val whatBudgetForDay =
                                spendsRepository.whatBudgetForDay(applyTodaySpends = true)
                            spendsRepository.rolloverDailyBudget(whatBudgetForDay)
                        }
                    }

                    lastChangeDailyBudgetDate === null -> {
                        requireSetBudget.value = true
                    }

                    finishTimeReached -> {
                        // Celebrate only the transition: this branch is re-evaluated by
                        // the polling loop while the period stays finished.
                        if (!periodFinished.value) {
                            periodFinished.value = true
                            AppFeedback.play(FeedbackEvent.BUDGET_COMPLETE)
                        }
                    }
                }

                processDueRecurringPayments()

                val newDailyBudget = spendsRepository.getDailyBudget().first()
                val newSpentFromDailyBudget = spendsRepository.getSpentFromDailyBudget().first()

                // Bug fix: hide the overspending warning again once today is back under budget
                if (newDailyBudget - newSpentFromDailyBudget > BigDecimal.ZERO) {
                    hideOverspendingWarn(false)
                }
            }
        }
    }

    // One expanded occurrence of a template inside the unapplied window. nextDate is
    // carried so the template can advance exactly once after the window is handled.
    private data class DueRecurringCharge(
        val template: RecurringTemplate,
        val date: LocalDate,
        val nextDate: LocalDate,
    )

    // Applies recurring payments for every day since the last application, so payments
    // are never skipped when the app is closed on the due day. Each template expands its
    // own occurrences (a weekly plan can hit several times, a monthly plan missed while
    // the app was closed is still charged) and next_payment_date advances so the same
    // occurrence can never be charged twice. Self-guarded by a dedicated DataStore key,
    // independent of the budget-distribution date. The mode setting decides what happens
    // to the due payments: OFF skips recording, SILENT records them, ASK queues them for
    // the confirm sheet via pendingRecurringCharges.
    private suspend fun processDueRecurringPayments() {
        val lastApplied = spendsRepository.getLastRecurringAppliedDate().first()
        val today = roundToDay(Date())
        val finishPeriodDate = spendsRepository.getFinishPeriodDate().first()
            ?: return
        if (finishPeriodDate.time < today.time) return

        // First run: seed without charging retroactively
        if (lastApplied == null) {
            spendsRepository.setLastRecurringAppliedDate(today)
            return
        }

        val mode = settingsRepository.getRecurringAutoApplyMode().first()
        val windowStart = roundToDay(lastApplied).toLocalDate()
        val todayDate = today.toLocalDate()

        val dueCharges = recurringDao.getAllNow()
            .filter { it.isEffectivelyActive }
            .flatMap { template ->
                // Never re-expand an occurrence already charged/queued: the stored next
                // date is the lower bound when it is ahead of the unapplied window.
                val from = template.nextPaymentDate?.toLocalDate()
                    ?.takeIf { it.isAfter(windowStart) }
                    ?: windowStart
                val anchor = template.phaseAnchor(windowStart)
                template.cadenceSpec
                    .occurrencesBetween(anchor, from, todayDate)
                    .map { date ->
                        DueRecurringCharge(
                            template = template,
                            date = date,
                            nextDate = template.cadenceSpec.nextOccurrence(anchor, date),
                        )
                    }
            }

        if (dueCharges.isEmpty()) {
            spendsRepository.setLastRecurringAppliedDate(today)
            return
        }

        val dueTransactions = dueCharges.map { charge ->
            Transaction(
                type = TransactionType.SPENT,
                value = charge.template.amount,
                date = charge.date.toDate(),
                comment = charge.template.comment,
                recurringTemplateId = charge.template.id,
            )
        }

        var silentInserted = 0
        when (mode) {
            RecurringAutoApplyMode.SILENT -> {
                // Charge and mark ONE template at a time, and only advance templates
                // whose charge was actually inserted: a BLOCK-rule-blocked charge must
                // not move next_payment_date or the occurrence disappears. Failed
                // templates stay queued (the window does not advance either), so they
                // regenerate and are retried on the next run.
                var allInserted = true
                dueCharges.groupBy { it.template.id }.forEach { (_, charges) ->
                    val inserted = mutableListOf<DueRecurringCharge>()
                    // Stop at the first failed occurrence of each template: charging a
                    // later one would advance next_payment_date past the failed date.
                    for (charge in charges.sortedBy { it.date }) {
                        val tx = Transaction(
                            type = TransactionType.SPENT,
                            value = charge.template.amount,
                            date = charge.date.toDate(),
                            comment = charge.template.comment,
                            recurringTemplateId = charge.template.id,
                        )
                        val result = spendsRepository.addSpent(tx)
                        val ok = !result.blocked && !result.saveFailed && tx.uid != 0
                        if (!ok) {
                            allInserted = false
                            Log.w(
                                "SpendsViewModel",
                                "Recurring charge ${charge.date} not recorded" +
                                    (result.blockedByRuleName?.let { " (blocked by rule $it)" } ?: ""),
                            )
                            break
                        }
                        inserted += charge
                    }
                    if (inserted.isNotEmpty()) {
                        recordChargedTemplates(inserted)
                        silentInserted += inserted.size
                    }
                }
                if (allInserted) {
                    spendsRepository.setLastRecurringAppliedDate(today)
                }
            }

            RecurringAutoApplyMode.ASK -> {
                // Advancing is deferred to confirm/skip so a charge the user confirms
                // but a BLOCK rule refuses is not lost: unadvanced templates regenerate
                // and re-queue on the next run. A dismissed sheet still advances via
                // skipRecurringCharges, so nothing back-charges later.
                val wasEmpty = pendingRecurringCharges.value.isEmpty()
                pendingChargePlan = dueCharges
                pendingRecurringCharges.value = dueTransactions
                if (wasEmpty) {
                    DynamicIslandController.publish(
                        title = context.getString(R.string.recurring_due_notification_title),
                        text = context.getString(R.string.island_recurring_due_text, dueTransactions.size),
                        tone = DynamicIslandTone.WARNING,
                        iconRes = R.drawable.ic_autorenew,
                        actionSheet = RECURRING_CHARGE_CONFIRM_SHEET,
                    )
                }
            }

            RecurringAutoApplyMode.OFF -> {
                // Left to the daily reminder notification; nothing is recorded
                // automatically, and the dates still advance so switching the mode on
                // later never back-charges old occurrences.
                advanceQueuedTemplates(dueCharges)
                spendsRepository.setLastRecurringAppliedDate(today)
            }
        }
        if (silentInserted > 0) {
            publishRecurringApplied(silentInserted)
        }
    }

    private fun publishRecurringApplied(count: Int) {
        if (count <= 0) return
        DynamicIslandController.publish(
            title = context.getString(R.string.island_recurring_applied_title),
            text = context.getString(R.string.island_recurring_applied_text, count),
            tone = DynamicIslandTone.SUCCESS,
            iconRes = R.drawable.ic_autorenew,
            actionSheet = RECURRING_PAYMENTS_SHEET,
        )
    }

    // A recorded charge sets the paid date, the advanced next date and ACTIVE state.
    private suspend fun recordChargedTemplates(charges: List<DueRecurringCharge>) {
        lastChargePerTemplate(charges).forEach { charge ->
            recurringDao.recordPayment(
                id = charge.template.id,
                lastPaidDate = charge.date.toDate().time,
                nextPaymentDate = charge.nextDate.toDate().time,
            )
        }
    }

    // Queued (ASK) or intentionally skipped (OFF) occurrences advance the next date only:
    // nothing was paid yet, so last_paid_date must stay untouched.
    private suspend fun advanceQueuedTemplates(charges: List<DueRecurringCharge>) {
        lastChargePerTemplate(charges).forEach { charge ->
            recurringDao.advanceNextPayment(
                id = charge.template.id,
                nextPaymentDate = charge.nextDate.toDate().time,
            )
        }
    }

    private fun lastChargePerTemplate(charges: List<DueRecurringCharge>): List<DueRecurringCharge> =
        charges
            .groupBy { it.template.id }
            .filterKeys { it > 0 }
            .values
            .map { rows -> rows.maxBy { it.date } }

    fun confirmRecurringCharges() {
        val pending = pendingRecurringCharges.value.orEmpty()
        if (pending.isEmpty()) return
        val plan = pendingChargePlan
        pendingChargePlan = emptyList()
        pendingRecurringCharges.value = emptyList()
        viewModelScope.launch {
            if (plan.isEmpty() || plan.size != pending.size) {
                pending.forEach { spendsRepository.addSpent(it) }
                publishRecurringApplied(pending.size)
                return@launch
            }
            // Advance only templates whose charge was actually inserted: a BLOCK rule
            // must not move next_payment_date, so failures regenerate and re-queue
            // on the next run instead of disappearing. Stop at the first failed
            // occurrence per template so a later date cannot skip past it.
            val inserted = mutableListOf<DueRecurringCharge>()
            val failedTemplateIds = HashSet<Int>()
            for (index in plan.indices) {
                val charge = plan[index]
                if (charge.template.id in failedTemplateIds) continue
                val tx = pending[index]
                val result = spendsRepository.addSpent(tx)
                val ok = !result.blocked && !result.saveFailed && tx.uid != 0
                if (!ok) {
                    failedTemplateIds += charge.template.id
                    Log.w(
                        "SpendsViewModel",
                        "Confirmed recurring charge ${charge.date} not recorded" +
                            (result.blockedByRuleName?.let { " (blocked by rule $it)" } ?: ""),
                    )
                } else {
                    inserted += charge
                }
            }
            if (inserted.isNotEmpty()) {
                recordChargedTemplates(inserted)
                publishRecurringApplied(inserted.size)
            }
            if (inserted.size == plan.size) {
                spendsRepository.setLastRecurringAppliedDate(roundToDay(Date()))
            }
        }
    }

    fun skipRecurringCharges() {
        val plan = pendingChargePlan
        pendingChargePlan = emptyList()
        pendingRecurringCharges.value = emptyList()
        if (plan.isEmpty()) return
        viewModelScope.launch {
            // Skipping drops the queued occurrences on purpose, so advance them (and the
            // window) exactly like the OFF mode does - nothing back-charges later.
            advanceQueuedTemplates(plan)
            spendsRepository.setLastRecurringAppliedDate(roundToDay(Date()))
        }
    }

    private fun filterByPeriod(
        list: List<Transaction>,
        startDate: Date?,
        finishDate: Date?,
    ): List<Transaction> {
        if (startDate == null && finishDate == null) return list
        return list.filter { tx ->
            val afterStart = startDate == null || !tx.date.before(startDate)
            val beforeFinish = finishDate == null || !tx.date.after(finishDate)
            afterStart && beforeFinish
        }
    }

    private fun runScheduledDetectChangeDayTask() {
        var currentDay = Date()

        viewModelScope.launch {
            while (true) {
                delay(5000L)

                if (isToday(currentDay)) continue

                currentDay = Date()
                runChangeDayAction()
            }
        }
    }
}
