package com.danilkinkin.buckwheat.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.data.RecurringAutoApplyMode
import com.danilkinkin.buckwheat.data.dao.RecurringDao
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.SpendsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class RecurringPaymentsViewModel @Inject constructor(
    private val recurringDao: RecurringDao,
    private val settingsRepository: SettingsRepository,
    private val spendsRepository: SpendsRepository,
) : ViewModel() {
    val templates: StateFlow<List<RecurringTemplate>> = recurringDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val suggestions: StateFlow<List<RecurringSuggestion>> = combine(
        spendsRepository.getAllTransactions(),
        recurringDao.getAll(),
    ) { transactions, templates ->
        RecurringSuggestions.detect(transactions, templates, LocalDate.now())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val autoApplyMode: StateFlow<RecurringAutoApplyMode> =
        settingsRepository.getRecurringAutoApplyMode()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecurringAutoApplyMode.SILENT)

    fun setAutoApplyMode(mode: RecurringAutoApplyMode) {
        viewModelScope.launch {
            settingsRepository.setRecurringAutoApplyMode(mode)
        }
    }

    fun addTemplate(amount: BigDecimal, comment: String, dayOfMonth: Int) {
        if (amount <= BigDecimal.ZERO || comment.isBlank() || dayOfMonth !in 1..31) return
        viewModelScope.launch {
            recurringDao.insert(
                RecurringTemplate(
                    amount = amount,
                    comment = comment.trim(),
                    dayOfMonth = dayOfMonth,
                )
            )
        }
    }

    fun toggleEnabled(template: RecurringTemplate) {
        viewModelScope.launch {
            recurringDao.update(template.copy(enabled = !template.enabled))
        }
    }

    fun updateTemplate(template: RecurringTemplate, amount: BigDecimal, comment: String, dayOfMonth: Int) {
        if (amount <= BigDecimal.ZERO || comment.isBlank() || dayOfMonth !in 1..31) return
        viewModelScope.launch {
            recurringDao.update(
                template.copy(
                    amount = amount,
                    comment = comment.trim(),
                    dayOfMonth = dayOfMonth,
                )
            )
        }
    }

    fun deleteTemplate(id: Int) {
        viewModelScope.launch {
            recurringDao.deleteById(id)
        }
    }
}
