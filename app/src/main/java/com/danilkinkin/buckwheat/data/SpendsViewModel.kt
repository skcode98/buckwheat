package com.danilkinkin.buckwheat.data

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.billbreakdown.data.BillRepository
import com.danilkinkin.buckwheat.billbreakdown.data.PendingBillDraftStore
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.budget.budgetCurrencyStoreKey
import com.danilkinkin.buckwheat.data.dao.RecurringDao
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.notifications.PeriodFinishScheduler
import com.danilkinkin.buckwheat.patterns.PatternDataset
import com.danilkinkin.buckwheat.patterns.PatternPeriod
import com.danilkinkin.buckwheat.patterns.PatternSpend
import com.danilkinkin.buckwheat.patterns.TagSuggestion
import com.danilkinkin.buckwheat.patterns.buildTagSuggestions
import com.danilkinkin.buckwheat.patterns.forecast
import com.danilkinkin.buckwheat.util.countDaysToToday
import com.danilkinkin.buckwheat.util.isToday
import com.danilkinkin.buckwheat.util.roundToDay
import java.util.Calendar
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
    val accounts: StateFlow<List<com.danilkinkin.buckwheat.data.entities.Account>> =
        spendsRepository.getAccounts()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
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
        val allTransactions = archived.map { tx ->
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
        val allSpends = archived.map { tx ->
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
    var periodFinished = MutableStateFlow(false)
    var lastRemovedTransaction: MutableStateFlow<Transaction?> = MutableStateFlow(null)
    var lastRemovedBatch: MutableStateFlow<List<Transaction>> = MutableStateFlow(emptyList())
    var pendingRecurringCharges: MutableStateFlow<List<Transaction>> = MutableStateFlow(emptyList())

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

    fun setBudget(newBudget: BigDecimal, newFinishDate: Date, newStartDate: Date? = null) {
        viewModelScope.launch {
            try {
                spendsRepository.setBudget(newBudget, newFinishDate, newStartDate)
            } catch (e: Exception) {
                return@launch
            }

            requireSetBudget.value = false
            periodFinished.value = false
            syncPeriodFinishAlarm(newFinishDate)
        }
    }

    fun changeBudget(newBudget: BigDecimal, newFinishDate: Date, newStartDate: Date? = null) {
        viewModelScope.launch {
            spendsRepository.changeBudget(newBudget, newFinishDate, newStartDate)

            requireSetBudget.value = false
            periodFinished.value = false
            syncPeriodFinishAlarm(newFinishDate)
        }
    }

    fun importTransactions(transactions: List<Transaction>) {
        viewModelScope.launch {
            spendsRepository.importTransactions(transactions)
        }
    }

    fun finishBudget() {
        viewModelScope.launch {
            spendsRepository.finishBudget(Date())

            requireSetBudget.value = false
            periodFinished.value = true
            // The period ended now, so the scheduled end-of-period alarm is no longer needed.
            PeriodFinishScheduler.cancel(context)
        }
    }

    fun setDailyBudget(newDailyBudget: BigDecimal) {
        viewModelScope.launch {
            spendsRepository.setDailyBudget(newDailyBudget)
        }
    }

    // Spend handling

    fun addSpent(transactionForAdd: Transaction) {
        viewModelScope.launch {
            spendsRepository.addSpent(transactionForAdd)

            // A bill draft prepared while creating this expense attaches once
            // the insert has assigned the row id. Failure keeps the draft.
            val pending = pendingBillDraftStore.peek() ?: return@launch
            if (transactionForAdd.uid == 0) return@launch
            val saved = billRepository.saveDraft(
                transactionUid = transactionForAdd.uid,
                draft = pending.draft,
                stagedImage = pending.stagedImage,
                verified = pending.verified,
            )
            if (saved.isSuccess) pendingBillDraftStore.clear()
        }
    }

    fun editSpent(oldTransaction: Transaction, newTransaction: Transaction) {
        viewModelScope.launch {
            spendsRepository.editSpent(oldTransaction, newTransaction)
        }
    }

    fun removeSpent(transactionForRemove: Transaction, silent: Boolean = false) {
        viewModelScope.launch {
            spendsRepository.removeSpent(transactionForRemove, silent)

            if (!silent) {
                lastRemovedTransaction.value = transactionForRemove
            }
        }
    }

    fun undoRemoveSpent(transaction: Transaction) {
        viewModelScope.launch {
            spendsRepository.addSpent(transaction)
        }
    }

    fun removeSpentBulk(transactionsForRemove: List<Transaction>) {
        // Publish the undo batch BEFORE mutating, so even a failure mid-removal
        // leaves a restorable record of what was selected.
        lastRemovedBatch.value = transactionsForRemove
        viewModelScope.launch {
            spendsRepository.removeSpendsBulk(transactionsForRemove)
        }
    }

    fun undoRemoveSpentBulk(transactions: List<Transaction>) {
        viewModelScope.launch {
            transactions.forEach {
                spendsRepository.addSpent(it)
            }
        }
    }

    fun setSpentCategoryBulk(transactions: List<Transaction>, category: String?) {
        viewModelScope.launch {
            spendsRepository.setSpentCategoryBulk(transactions, category)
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
                                    setDailyBudget(whatBudgetForDay)
                                }

                                RestedBudgetDistributionMethod.ADD_TODAY -> {
                                    val notSpent = spendsRepository.howMuchNotSpent(
                                        excludeSkippedPart = true,
                                    )

                                    setDailyBudget(notSpent)
                                }

                                RestedBudgetDistributionMethod.GOALS -> {
                                    spendsRepository.allocateLeftoverToNearestGoal()
                                    setDailyBudget(
                                        spendsRepository.whatBudgetForDay(applyTodaySpends = true),
                                    )
                                }
                            }
                        } else {
                            val whatBudgetForDay =
                                spendsRepository.whatBudgetForDay(applyTodaySpends = true)
                            setDailyBudget(whatBudgetForDay)
                        }
                    }

                    lastChangeDailyBudgetDate === null -> {
                        requireSetBudget.value = true
                    }

                    finishTimeReached -> {
                        periodFinished.value = true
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

    // Applies recurring payments for every day since the last application, so payments
    // are never skipped when the app is closed on the due day. Self-guarded by a dedicated
    // DataStore key, independent of the budget-distribution date. The mode setting decides
    // what happens to the due payments: OFF skips recording, SILENT records them, ASK queues
    // them for the confirm sheet via pendingRecurringCharges.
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

        var cursor = roundToDay(lastApplied)
        var guard = 0
        val maxBackfillDays = 366
        val dueTransactions: MutableList<Transaction> = mutableListOf()
        // One shared clamp rule everywhere (UI text, SafeToSpend reserve, charging):
        // a day-31 template is due on the last day of shorter months.
        val enabledTemplates = recurringDao.getAllNow().filter { it.enabled }
        while (cursor.time < today.time && guard < maxBackfillDays) {
            val calendar = Calendar.getInstance().apply { time = cursor }
            val maxDay = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
            val currentDayOfMonth = calendar.get(Calendar.DAY_OF_MONTH)

            enabledTemplates
                .filter { minOf(it.dayOfMonth, maxDay) == currentDayOfMonth }
                .forEach { template ->
                    dueTransactions += Transaction(
                        type = TransactionType.SPENT,
                        value = template.amount,
                        date = Date(cursor.time),
                        comment = template.comment,
                    )
                }
            calendar.add(Calendar.DAY_OF_YEAR, 1)
            cursor = calendar.time
            guard++
        }

        if (dueTransactions.isEmpty()) {
            spendsRepository.setLastRecurringAppliedDate(today)
            return
        }

        when (mode) {
            RecurringAutoApplyMode.SILENT -> {
                // Charge FIRST, marker after: advancing the marker first would permanently
                // skip every remaining due payment if the process dies mid-loop.
                dueTransactions.forEach { spendsRepository.addSpent(it) }
                spendsRepository.setLastRecurringAppliedDate(today)
            }

            RecurringAutoApplyMode.ASK -> {
                // The queue survives only while the app is running; a dismissed or skipped
                // sheet simply drops the pending payments for that day, so advance now.
                spendsRepository.setLastRecurringAppliedDate(today)
                pendingRecurringCharges.value = dueTransactions
            }

            RecurringAutoApplyMode.OFF -> {
                // Left to the daily reminder notification; nothing is recorded automatically.
                spendsRepository.setLastRecurringAppliedDate(today)
            }
        }
    }

    fun confirmRecurringCharges() {
        val pending = pendingRecurringCharges.value.orEmpty()
        if (pending.isEmpty()) return
        pendingRecurringCharges.value = emptyList()
        viewModelScope.launch {
            pending.forEach { spendsRepository.addSpent(it) }
        }
    }

    fun skipRecurringCharges() {
        pendingRecurringCharges.value = emptyList()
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
