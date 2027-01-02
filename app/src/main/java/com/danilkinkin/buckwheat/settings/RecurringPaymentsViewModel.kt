package com.danilkinkin.buckwheat.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.data.RecurringAutoApplyMode
import com.danilkinkin.buckwheat.data.dao.RecurringDao
import com.danilkinkin.buckwheat.data.entities.RecurringEndMode
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.util.toDate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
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

    fun addTemplate(
        amount: BigDecimal,
        comment: String,
        dayOfMonth: Int,
        cadence: RecurringCadence = RecurringCadence.Monthly,
        anchorDate: LocalDate? = null,
        endMode: RecurringEndMode = RecurringEndMode.NEVER,
        endDate: LocalDate? = null,
        remainingCount: Int? = null,
    ) {
        if (amount <= BigDecimal.ZERO || comment.isBlank() || dayOfMonth !in 1..31) return
        viewModelScope.launch {
            val today = LocalDate.now()
            // Anchor the monthly bill to a month that actually holds dayOfMonth (e.g. Jan 31
            // for a 31st bill). Clamping to the current (possibly short) month stores Feb 28,
            // and phaseAnchor then drifts every later cycle to Mar 28 instead of Mar 31.
            val anchor = anchorDate ?: anchorFor(dayOfMonth, today)
            recurringDao.insert(
                RecurringTemplate(
                    amount = amount,
                    comment = comment.trim(),
                    dayOfMonth = dayOfMonth,
                    cadence = cadence.storageKey,
                    anchorDate = anchor.toDate(),
                    // Store the first occurrence so due processing has a concrete date;
                    // a weekly cadence due today stays today instead of jumping a week.
                    nextPaymentDate = cadence.dueOnOrAfter(anchor, today).toDate(),
                    endMode = endMode,
                    endDate = endDate?.toDate(),
                    remainingCount = remainingCount?.takeIf { it > 0 },
                )
            )
        }
    }

    fun toggleEnabled(template: RecurringTemplate) {
        viewModelScope.launch {
            recurringDao.update(template.copy(enabled = !template.enabled))
        }
    }

    fun updateTemplate(
        template: RecurringTemplate,
        amount: BigDecimal,
        comment: String,
        dayOfMonth: Int,
        endMode: RecurringEndMode = template.endMode,
        endDate: LocalDate? = template.endDate?.let { java.time.ZoneId.systemDefault().let { z -> it.toInstant().atZone(z).toLocalDate() } },
        remainingCount: Int? = template.remainingCount,
    ) {
        if (amount <= BigDecimal.ZERO || comment.isBlank() || dayOfMonth !in 1..31) return
        viewModelScope.launch {
            val edited = template.copy(
                amount = amount,
                comment = comment.trim(),
                dayOfMonth = dayOfMonth,
                endMode = endMode,
                endDate = if (endMode == RecurringEndMode.UNTIL_DATE) endDate?.toDate() else null,
                remainingCount = if (endMode == RecurringEndMode.AFTER_COUNT) remainingCount?.takeIf { it > 0 } else null,
            )
            // For monthly bills the day-of-month IS the phase, so a changed day must
            // re-derive the anchor and next date; other cadences keep their anchor.
            val updated = if (template.cadenceSpec is RecurringCadence.Monthly) {
                val today = LocalDate.now()
                val anchor = anchorFor(dayOfMonth, today)
                edited.copy(
                    anchorDate = anchor.toDate(),
                    nextPaymentDate = template.cadenceSpec.dueOnOrAfter(anchor, today).toDate(),
                )
            } else {
                edited
            }
            recurringDao.update(updated)
        }
    }

    fun deleteTemplate(id: Int) {
        viewModelScope.launch {
            recurringDao.deleteById(id)
        }
    }

    // Places dayOfMonth in a month long enough to hold it, walking back from today.
    // Mirrors RecurringTemplate.phaseAnchor's fallback so a 31st bill anchors at Jan 31
    // (Jan 31, Feb 28, Mar 31) instead of clamping to Feb 28 and drifting to Mar 28.
    private fun anchorFor(dayOfMonth: Int, today: LocalDate): LocalDate {
        val day = dayOfMonth.coerceIn(1, 31)
        var month = YearMonth.from(today)
        var guard = 0
        while (month.lengthOfMonth() < day && guard < 12) {
            month = month.minusMonths(1)
            guard++
        }
        return month.atDay(day.coerceAtMost(month.lengthOfMonth()))
    }
}
