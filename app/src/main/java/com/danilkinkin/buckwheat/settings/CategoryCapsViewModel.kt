package com.danilkinkin.buckwheat.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.tools.ToolsStore
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.autoAssignCategoryCaps
import com.danilkinkin.buckwheat.data.categories.categoryTotals
import com.danilkinkin.buckwheat.data.categories.requirementPeriods
import com.danilkinkin.buckwheat.data.dao.BudgetPeriodDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.di.CategoryCapTracker
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.budgetStoreKey
import com.danilkinkin.buckwheat.di.currencyStoreKey
import com.danilkinkin.buckwheat.di.finishPeriodDateStoreKey
import com.danilkinkin.buckwheat.di.startPeriodDateStoreKey
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.math.BigDecimal
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class CategoryCapsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val categoryCapTracker: CategoryCapTracker,
    private val transactionDao: TransactionDao,
    private val budgetPeriodDao: BudgetPeriodDao,
) : ViewModel() {
    val caps: StateFlow<Map<String, BigDecimal>> = settingsRepository.getCategoryCaps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _categorySpends = MutableStateFlow<Map<String, BigDecimal>>(emptyMap())
    val categorySpends: StateFlow<Map<String, BigDecimal>> = _categorySpends

    private val _currency = MutableStateFlow(ExtendCurrency.none())
    val currency: StateFlow<ExtendCurrency> = _currency

    private val _budget = MutableStateFlow(BigDecimal.ZERO)
    val budget: StateFlow<BigDecimal> = _budget

    private val _periodLimits = MutableStateFlow<List<com.danilkinkin.buckwheat.tools.BudgetCategoryLimit>>(emptyList())
    val periodLimits: StateFlow<List<com.danilkinkin.buckwheat.tools.BudgetCategoryLimit>> = _periodLimits

    private var periodKey: String = "current"
    private val startedAt = System.currentTimeMillis() / 1000

    init {
        loadCategorySpends()
        loadCurrency()
    }

    private fun loadPeriodLimits(start: Date?, budgetValue: BigDecimal) {
        periodKey = start?.time?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault())
            .toLocalDate().toEpochDay().toString() } ?: "current"
        _budget.value = budgetValue
        _periodLimits.value = ToolsStore.limitsForPeriod(context, periodKey)
    }

    fun addOrUpdatePeriodLimit(category: String, value: BigDecimal, mode: com.danilkinkin.buckwheat.tools.LimitMode) {
        val clean = category.trim()
        if (clean.isEmpty() || value <= BigDecimal.ZERO) return
        val next = _periodLimits.value.filterNot { it.category.equals(clean, ignoreCase = true) } +
            com.danilkinkin.buckwheat.tools.BudgetCategoryLimit(clean, value, mode)
        _periodLimits.value = next
        ToolsStore.setLimitsForPeriod(context, periodKey, next)
    }

    fun removePeriodLimit(category: String) {
        val next = _periodLimits.value.filterNot { it.category == category }
        _periodLimits.value = next
        ToolsStore.setLimitsForPeriod(context, periodKey, next)
    }

    fun loadCategorySpends() {
        viewModelScope.launch {
            _categorySpends.value = categoryCapTracker.getPeriodCategorySpends()
        }
    }

    private fun loadCurrency() {
        viewModelScope.launch {
            val prefs = context.budgetDataStore.data.first()
            _currency.value = prefs[currencyStoreKey]?.let { ExtendCurrency.getInstance(it) }
                ?: ExtendCurrency.none()
            loadPeriodLimits(
                prefs[startPeriodDateStoreKey]?.let { Date(it) },
                prefs[budgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            )
        }
    }

    // `amount == null` or non-positive clears the cap for the category.
    fun setCap(name: String, amount: BigDecimal?) {
        viewModelScope.launch {
            val current = settingsRepository.getCategoryCaps().first()
            settingsRepository.setCategoryCaps(
                if (amount == null || amount <= BigDecimal.ZERO) current - name
                else current + (name to amount)
            )
        }
    }

    // Divides the current budget across all categories by their typical monthly spend
    // (averaged over completed periods; the current period is only used when there is no
    // archived history so a half-finished month never dilutes the requirement); categories
    // with no history get the mean requirement so every category receives a cap. Replaces
    // every cap so the user starts from the allocation and can reassign per category.
    fun autoAssignBudget(categories: List<String>) {
        viewModelScope.launch {
            val prefs = context.budgetDataStore.data.first()
            val budget = prefs[budgetStoreKey]?.toBigDecimalOrNull() ?: return@launch
            if (budget <= BigDecimal.ZERO) return@launch

            val start = prefs[startPeriodDateStoreKey]?.let { Date(it) }
            val finish = prefs[finishPeriodDateStoreKey]?.let { Date(it) }

            val currentSpends = transactionDao.getAllNow()
                .filter { it.type == TransactionType.SPENT }
                .filter { tx ->
                    start == null || finish == null ||
                        (!tx.date.before(start) && !tx.date.after(finish))
                }

            val archived = budgetPeriodDao.getAllArchivedNow()
                .filter { it.type == TransactionType.SPENT }
                .groupBy { it.periodId }
                .values
                .map { group -> categoryTotals(group.map { it.toTransaction() }) }

            settingsRepository.setCategoryCaps(
                autoAssignCategoryCaps(
                    budget = budget,
                    categories = categories,
                    periods = requirementPeriods(categoryTotals(currentSpends), archived),
                )
            )
        }
    }
}
