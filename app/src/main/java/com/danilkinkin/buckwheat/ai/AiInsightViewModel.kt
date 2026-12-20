package com.danilkinkin.buckwheat.ai

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.analytics.findPreviousPeriod
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.categoryTotals
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.di.GetCurrentDateUseCase
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.util.countDays
import com.danilkinkin.buckwheat.util.toLocalDate
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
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
            val data = runCatching { buildOverviewData(periodId) }.getOrNull()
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
            val ai = runCatching { generateAiInsight(context, data.summary) }.getOrNull()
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
        val today = getCurrentDateUseCase().toLocalDate()
        val startPeriodDate = spendsRepository.getStartPeriodDate().first()
        val finishPeriodDate = spendsRepository.getFinishPeriodActualDate().first()
            ?: spendsRepository.getFinishPeriodDate().first()
            ?: getCurrentDateUseCase()
        val spent = spendsRepository.getPeriodSpent().first()
        val spends = spendsRepository.getAllSpends().first()
        val transactions = spendsRepository.getAllTransactions().first()
        val dailyBudget = spendsRepository.getDailyBudget().first()
        val previousPeriodTotal = findPreviousPeriod(periods, startPeriodDate)?.totalSpent
        val biggest = spends.maxByOrNull { it.value }
        val currencyCode = spendsRepository.getCurrency().first().value ?: ""

        val summary = SpendInsightSummary(
            currencyCode = currencyCode,
            budget = spendsRepository.getBudget().first(),
            spent = spent,
            startDate = startPeriodDate.toLocalDate(),
            endDate = finishPeriodDate.toLocalDate(),
            today = today,
            transactionCount = spends.size,
            categories = categoryInsights(spends, spent),
            biggestSpend = biggest?.value,
            biggestSpendComment = biggest?.comment,
            overspendDays = overspendDayCount(
                spends = spends.map { WindowSpend(it.date, it.value, it.category) },
                start = startPeriodDate.toLocalDate(),
                finish = finishPeriodDate.toLocalDate(),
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
            startDate = startPeriodDate,
            finishDate = finishPeriodDate,
            currency = ExtendCurrency.getInstance(currencyCode.takeIf { it.isNotBlank() }),
        )
    }

    // A completed period is fully in the past: its archived rows and stored budget/dates are the
    // source of truth, and "today" is its end so the narrative reads as a finished month.
    private suspend fun buildArchivedOverviewData(
        period: BudgetPeriod,
        periods: List<BudgetPeriod>,
    ): MonthOverviewData {
        val archived = archivedForPeriod(period)
        val transactions = archived.map { it.toTransaction() }
        val spends = transactions.filter {
            it.type == TransactionType.SPENT && !it.isBudgetMarker
        }
        val startDate = period.startDate
        val finishDate = period.actualFinishDate ?: period.finishDate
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

        val summary = SpendInsightSummary(
            currencyCode = period.currencyCode,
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
            previousPeriodTotal = findPreviousPeriod(periods, startDate)?.totalSpent,
            dailyBudget = dailyBudget,
        )

        return MonthOverviewData(
            summary = summary,
            spends = spends,
            transactions = transactions,
            periods = periods,
            startDate = startDate,
            finishDate = finishDate,
            currency = ExtendCurrency.getInstance(period.currencyCode.takeIf { it.isNotBlank() }),
        )
    }

    private suspend fun archivedForPeriod(period: BudgetPeriod): List<ArchivedTransaction> =
        spendsRepository.getAllArchivedTransactions().first()
            .filter { it.periodId == period.id }

    private fun categoryInsights(
        spends: List<Transaction>,
        spent: BigDecimal,
    ): List<CategorySpendInsight> = categoryTotals(spends).map { (key, amount) ->
        CategorySpendInsight(
            name = when (key) {
                is CategoryKey.BuiltIn -> key.category.name
                is CategoryKey.Custom -> key.name
            },
            amount = amount,
            percent = if (spent > BigDecimal.ZERO) {
                amount.multiply(BigDecimal(100))
                    .divide(spent, 0, RoundingMode.HALF_EVEN)
                    .toInt()
            } else {
                0
            },
        )
    }
}
