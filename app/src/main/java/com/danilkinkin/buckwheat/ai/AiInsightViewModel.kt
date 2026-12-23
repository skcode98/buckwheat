package com.danilkinkin.buckwheat.ai

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.analytics.findPreviousPeriod
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.categoryTotals
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.di.GetCurrentDateUseCase
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.util.NamedAmount
import com.danilkinkin.buckwheat.util.countDays
import com.danilkinkin.buckwheat.util.mergeNamedAmounts
import com.danilkinkin.buckwheat.util.toLocalDate
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

sealed interface AiInsightUiState {
    data object Idle : AiInsightUiState
    data object Loading : AiInsightUiState

    // The offline engine always produces a report; when AI is configured it tries to upgrade the
    // narrative in the background (aiLoading) and swaps in the AI text on success.
    data class Report(
        val data: MonthOverviewData,
        val text: String,
        val isAi: Boolean,
        val aiFailure: String?,
        val aiLoading: Boolean,
    ) : AiInsightUiState

    data class Error(val message: String) : AiInsightUiState
}

@HiltViewModel
class AiInsightViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val spendsRepository: SpendsRepository,
    private val getCurrentDateUseCase: GetCurrentDateUseCase,
) : ViewModel() {
    private val _state = MutableStateFlow<AiInsightUiState>(AiInsightUiState.Idle)
    val state: StateFlow<AiInsightUiState> = _state

    // Null = the current period. A completed period id re-scopes every card in the report.
    private val _selectedPeriodId = MutableStateFlow<Int?>(null)
    val selectedPeriodId: StateFlow<Int?> = _selectedPeriodId

    // Completed periods for the month selector (newest first), independent of report state
    // so the selector stays usable while a report is loading or failed.
    val periods: StateFlow<List<BudgetPeriod>> = spendsRepository.getAllBudgetPeriods()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var generateJob: Job? = null

    // Switches the report to a completed period (or back to the current one). The previous report
    // is invalidated and any in-flight generation is cancelled so stale text can never land.
    fun selectPeriod(periodId: Int?) {
        if (_selectedPeriodId.value == periodId) return
        _selectedPeriodId.value = periodId
        generateJob?.cancel()
        _state.value = AiInsightUiState.Idle
    }

    fun generate() {
        val current = _state.value
        if (current is AiInsightUiState.Loading) return
        if (current is AiInsightUiState.Report && current.aiLoading) return
        val periodId = _selectedPeriodId.value
        generateJob = viewModelScope.launch {
            _state.value = AiInsightUiState.Loading
            val data = runCatchingCancellable { buildOverviewData(periodId) }.getOrNull()
            // The selected period changed while loading: drop the stale result.
            if (_selectedPeriodId.value != periodId) return@launch
            if (data == null) {
                _state.value = AiInsightUiState.Error("Could not load period data")
                return@launch
            }
            val offlineText = buildOfflineReport(
                summary = data.summary,
                spends = data.spends.map { WindowSpend(it.date, it.value, it.category) },
            )
            val offlineReport = AiInsightUiState.Report(
                data = data,
                text = offlineText,
                isAi = false,
                aiFailure = null,
                aiLoading = true,
            )
            _state.value = offlineReport
            val ai = runCatchingCancellable { generateAiInsight(context, data.summary) }.getOrNull()
            // Same guard after the AI call: cancellation is swallowed by runCatching.
            if (_selectedPeriodId.value != periodId) return@launch
            _state.value = when (ai) {
                is AiInsightResult.Success -> offlineReport.copy(
                    text = ai.report,
                    isAi = true,
                    aiFailure = null,
                    aiLoading = false,
                )
                is AiInsightResult.Failure -> offlineReport.copy(
                    aiFailure = ai.message,
                    aiLoading = false,
                )
                AiInsightResult.NotConfigured -> offlineReport.copy(aiLoading = false)
                null -> offlineReport.copy(
                    aiFailure = "unknown error",
                    aiLoading = false,
                )
            }
        }
    }

    private suspend fun buildOverviewData(periodId: Int?): MonthOverviewData {
        val periods = spendsRepository.getAllBudgetPeriods().first()
        val selected = periodId?.let { id -> periods.firstOrNull { it.id == id } }
        return if (selected != null) {
            buildArchivedOverviewData(selected, periods)
        } else {
            buildCurrentOverviewData(periods)
        }
    }

    private suspend fun buildCurrentOverviewData(periods: List<BudgetPeriod>): MonthOverviewData {
        val now = getCurrentDateUseCase()
        val today = now.toLocalDate()
        val startDate = spendsRepository.getStartPeriodDate().first()
        val finishDate = spendsRepository.getFinishPeriodActualDate().first()
            ?: spendsRepository.getFinishPeriodDate().first()
            ?: now
        val accountIds = spendsRepository.getBudgetAccountIds().first()
        val defaultAccountId = if (parseAccountIds(accountIds).isNotEmpty()) {
            spendsRepository.getDefaultAccountId()
        } else {
            null
        }
        // One window for every section: the active period's dates and account scope. The
        // transactions table also holds rows of earlier periods and out-of-period imports.
        val spends = scopeToPeriod(
            transactions = spendsRepository.getSpendsInRange(startDate, finishDate).first()
                .filter { !it.isBudgetMarker },
            start = startDate,
            finish = finishDate,
            accountIds = accountIds,
            defaultAccountId = defaultAccountId,
        )
        val transactions = scopeToPeriod(
            transactions = spendsRepository.getTransactionsInRange(startDate, finishDate).first(),
            start = startDate,
            finish = finishDate,
            accountIds = accountIds,
            defaultAccountId = defaultAccountId,
        )
        val spent = spends.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
        val dailyBudget = spendsRepository.getDailyBudget().first()
        val previousPeriodTotal = findPreviousPeriod(periods, startDate, finishDate)?.totalSpent
        val biggest = spends.maxByOrNull { it.value }
        val currency = spendsRepository.getCurrency().first()

        val summary = SpendInsightSummary(
            currencyCode = currency.value.orEmpty(),
            budget = spendsRepository.getBudget().first(),
            spent = spent,
            startDate = startDate.toLocalDate(),
            endDate = finishDate.toLocalDate(),
            today = today,
            transactionCount = spends.size,
            categories = categoryInsights(spends, spent),
            biggestSpend = biggest?.value,
            biggestSpendComment = biggest?.comment,
            overspendDays = overspendDayCount(
                spends = spends.map { WindowSpend(it.date, it.value, it.category) },
                start = startDate.toLocalDate(),
                finish = finishDate.toLocalDate(),
                today = today,
                dailyBudget = dailyBudget,
            ),
            previousPeriodTotal = previousPeriodTotal,
            dailyBudget = dailyBudget,
        )

        return MonthOverviewData(
            summary = summary,
            spends = spends,
            transactions = transactions,
            periods = periods,
            startDate = startDate,
            finishDate = finishDate,
            currency = currency,
            periodType = null,
        )
    }

    // A completed period is fully in the past: its archived rows and stored budget/dates are the
    // source of truth, and "today" is its end so the narrative reads as a finished month.
    private suspend fun buildArchivedOverviewData(
        period: BudgetPeriod,
        periods: List<BudgetPeriod>,
    ): MonthOverviewData {
        val startDate = period.startDate
        val finishDate = period.actualFinishDate ?: period.finishDate
        val accountIds = period.accountIds
        val defaultAccountId = if (parseAccountIds(accountIds).isNotEmpty()) {
            spendsRepository.getDefaultAccountId()
        } else {
            null
        }
        // Same scoping rules as the current period: only this period's rows, its dates and
        // its account scope, so every card describes the selected month.
        val transactions = scopeToPeriod(
            transactions = archivedForPeriod(period).map { it.toTransaction() },
            start = startDate,
            finish = finishDate,
            accountIds = accountIds,
            defaultAccountId = defaultAccountId,
        )
        val spends = transactions.filter {
            it.type == TransactionType.SPENT && !it.isBudgetMarker
        }
        val start = startDate.toLocalDate()
        val end = finishDate.toLocalDate()
        val spent = spends.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
        val dailyBudget = if (period.budget > BigDecimal.ZERO) {
            val days = countDays(finishDate, startDate).coerceAtLeast(1)
            period.budget.divide(BigDecimal(days), 2, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }
        val biggest = spends.maxByOrNull { it.value }
        val currencyCode = period.currencyCode

        val summary = SpendInsightSummary(
            currencyCode = currencyCode,
            budget = period.budget,
            spent = spent,
            startDate = start,
            endDate = end,
            today = end,
            transactionCount = spends.size,
            categories = categoryInsights(spends, spent),
            biggestSpend = biggest?.value,
            biggestSpendComment = biggest?.comment,
            overspendDays = overspendDayCount(
                spends = spends.map { WindowSpend(it.date, it.value, it.category) },
                start = start,
                finish = end,
                today = end,
                dailyBudget = dailyBudget,
            ),
            previousPeriodTotal = findPreviousPeriod(
                periods,
                startDate,
                finishDate,
                period.periodType,
            )?.totalSpent,
            dailyBudget = dailyBudget,
        )

        return MonthOverviewData(
            summary = summary,
            spends = spends,
            transactions = transactions,
            periods = periods,
            startDate = startDate,
            finishDate = finishDate,
            currency = ExtendCurrency.getInstance(currencyCode.takeIf { it.isNotBlank() }),
            periodType = period.periodType,
        )
    }

    private suspend fun archivedForPeriod(period: BudgetPeriod): List<ArchivedTransaction> =
        spendsRepository.getAllArchivedTransactions().first()
            .filter { it.periodId == period.id }

    private fun categoryInsights(
        spends: List<Transaction>,
        spent: BigDecimal,
    ): List<CategorySpendInsight> {
        val named = categoryTotals(spends).map { (key, amount) ->
            NamedAmount(
                name = when (key) {
                    is CategoryKey.BuiltIn -> context.getString(key.category.labelRes)
                    is CategoryKey.Custom -> key.name
                },
                amount = amount,
            )
        }
        return mergeNamedAmounts(named).map { merged ->
            CategorySpendInsight(
                name = merged.name,
                amount = merged.amount,
                percent = if (spent > BigDecimal.ZERO) {
                    merged.amount.multiply(BigDecimal(100))
                        .divide(spent, 0, RoundingMode.HALF_EVEN)
                        .toInt()
                } else {
                    0
                },
            )
        }
    }
}

// runCatching also catches CancellationException, which would keep superseded work
// running after a period switch; cancellation must always propagate.
private suspend fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
