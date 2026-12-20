package com.danilkinkin.buckwheat.data.budget

import android.content.Context
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.budgetStoreKey
import com.danilkinkin.buckwheat.di.currencyStoreKey
import com.danilkinkin.buckwheat.di.spentFromDailyBudgetStoreKey
import com.danilkinkin.buckwheat.di.spentStoreKey
import com.danilkinkin.buckwheat.di.startPeriodDateStoreKey
import com.danilkinkin.buckwheat.notifications.BudgetAlertNotifier
import com.danilkinkin.buckwheat.util.toLocalDate
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

data class BudgetAlert(
    val alertId: Int,
    val progress: BigDecimal,
    val budget: BigDecimal,
    val currency: ExtendCurrency,
)

// Posts the 80%/100% overall-budget alerts at most once per threshold per budget period.
// The ledger is keyed by the period start epoch day and persisted BEFORE the notification is
// posted (a crash between the two must never re-post the same alert). Modelled on
// CategoryCapTracker; SpendsRepository calls it after the period counters change.
@Singleton
class BudgetAlertTracker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
) {
    private val notificationMutex = Mutex()

    suspend fun checkBudgetAlert(
        notify: suspend (BudgetAlert) -> Unit = { alert ->
            BudgetAlertNotifier.notify(
                context = context,
                alertId = alert.alertId,
                progress = alert.progress,
                budget = alert.budget,
                currency = alert.currency,
            )
        },
    ) {
        notificationMutex.withLock {
            val prefs = context.budgetDataStore.data.first()
            // A budget saved in another currency is paused: no alerts, no prompts.
            if (isBudgetPaused(prefs[budgetCurrencyStoreKey], prefs[currencyStoreKey])) return
            if (!settingsRepository.isBudgetAlertsEnabled().first()) return

            val budget = prefs[budgetStoreKey]?.toBigDecimalOrNull() ?: return
            if (budget <= BigDecimal.ZERO) return
            val periodStart = prefs[startPeriodDateStoreKey]?.let { Date(it) } ?: return
            val periodKey = periodStart.toLocalDate().toEpochDay()

            val progress = (prefs[spentStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO) +
                (prefs[spentFromDailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO)
            val newLevel = budgetLevel(progress, budget)

            val stored = settingsRepository.getBudgetAlertNotified()
            val ledger = pruneBudgetAlertNotified(stored, periodKey)
            if (ledger != stored) {
                // Prune old-period entries even when nothing new is reached.
                settingsRepository.setBudgetAlertNotified(ledger)
            }

            val reached = alertIdsToMark(budgetLevelForAlertIds(ledger.keys), newLevel)
            if (reached.isEmpty()) return

            // Record first, notify second (crash safety).
            settingsRepository.setBudgetAlertNotified(ledger + reached.associateWith { periodKey })

            val currency = prefs[currencyStoreKey]?.let { ExtendCurrency.getInstance(it) }
                ?: ExtendCurrency.none()
            // A jump past 100 marks both ids but announces only the highest.
            val alertId = if (BUDGET_ALERT_REACHED_ID in reached) {
                BUDGET_ALERT_REACHED_ID
            } else {
                BUDGET_ALERT_NEAR_ID
            }
            notify(BudgetAlert(alertId, progress, budget, currency))
        }
    }

    // Drops announced levels the current counters no longer justify (spend removed/edited
    // down or the budget raised), so the same threshold can announce again after a recross.
    suspend fun resyncBudgetAlertNotified() {
        notificationMutex.withLock {
            val prefs = context.budgetDataStore.data.first()
            val budget = prefs[budgetStoreKey]?.toBigDecimalOrNull() ?: return
            if (budget <= BigDecimal.ZERO) return
            val periodStart = prefs[startPeriodDateStoreKey]?.let { Date(it) } ?: return
            val periodKey = periodStart.toLocalDate().toEpochDay()

            val progress = (prefs[spentStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO) +
                (prefs[spentFromDailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO)
            val maxAnnouncedId = when (budgetLevel(progress, budget)) {
                BudgetLevel.OK -> 0
                BudgetLevel.WARNING -> BUDGET_ALERT_NEAR_ID
                BudgetLevel.OVER -> BUDGET_ALERT_REACHED_ID
            }

            val stored = settingsRepository.getBudgetAlertNotified()
            val ledger = pruneBudgetAlertNotified(stored, periodKey)
                .filterKeys { it <= maxAnnouncedId }
            if (ledger != stored) {
                settingsRepository.setBudgetAlertNotified(ledger)
            }
        }
    }

    suspend fun clearBudgetAlertNotified() {
        settingsRepository.clearBudgetAlertNotified()
    }
}
