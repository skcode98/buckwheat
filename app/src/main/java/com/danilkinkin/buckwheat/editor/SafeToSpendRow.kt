package com.danilkinkin.buckwheat.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.SafeToSpend
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.isBudgetPaused
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.settings.RecurringPaymentsViewModel
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.toLocalDate
import java.time.LocalDate

// Compact "Safe today ₹X" label that lives INSIDE the date/time pill row (left side),
// sharing its vertical space instead of taking a full-width row of its own in the
// editor column. Hidden until a budget exists.
@Composable
fun SafeTodayText(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    recurringViewModel: RecurringPaymentsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val budget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val periodSpent by spendsViewModel.periodSpent.collectAsStateWithLifecycle()
    val spentToday by spendsViewModel.spentFromDailyBudget.collectAsStateWithLifecycle()
    val finishDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val actualEnd by spendsViewModel.finishPeriodActualDate.collectAsStateWithLifecycle()
    val startDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val budgetScope by spendsViewModel.budgetScope.collectAsStateWithLifecycle()
    val allAccounts by spendsViewModel.accounts.collectAsStateWithLifecycle()
    val budgetCurrency by spendsViewModel.budgetCurrency.collectAsStateWithLifecycle()
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle(
        com.danilkinkin.buckwheat.data.ExtendCurrency.none(),
    )
    val templates by recurringViewModel.templates.collectAsStateWithLifecycle()

    if (budget <= java.math.BigDecimal.ZERO) return

    val today = LocalDate.now()
    val finish = finishDate?.toLocalDate() ?: return
    if (finish < today || startDate.toLocalDate() > today || actualEnd?.after(java.util.Date()) == false ||
        isBudgetPaused(budgetCurrency, currency.value)) return
    // Recurring templates carry no account: BudgetScope attributes them to the default
    // account. Only count them when that account is inside the plan scope (mirrors
    // wallet/SpendForecastCard.kt scope filter). A non-default-only plan must not include
    // unrelated default-account bills in "safe today".
    val scopeIds = parseAccountIds(budgetScope.accountIds)
    val defaultAccountId = AccountBalances.defaultAccountId(allAccounts)
    val bills = if (isAccountInBudgetScope(null, scopeIds, defaultAccountId)) templates else emptyList()
    val upcoming = SafeToSpend.upcomingRecurringTotal(bills, today, periodFinish = finish)
    val result = SafeToSpend.calculate(
        budget = budget,
        periodSpent = periodSpent,
        spentToday = spentToday,
        upcomingRecurringTotal = upcoming,
        today = today,
        periodFinish = finish,
    )

    var showDetails by rememberSaveable { mutableStateOf(false) }
    val safeAmount = numberFormat(context, result.safeToday, currency)
    Surface(
        onClick = { showDetails = true },
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = CircleShape,
    ) {
        Text(
            text = "${stringResource(R.string.safe_to_spend_label)} $safeAmount",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
    if (showDetails) {
        var expanded by rememberSaveable { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text(stringResource(R.string.safe_to_spend_label), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                ) {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.safe_left_today), style = MaterialTheme.typography.labelLarge)
                            Text(safeAmount, style = MaterialTheme.typography.displaySmall)
                            if (!NumberDisplayConfig.maskAmounts && result.dailyAllowance.signum() > 0) {
                                val left = result.safeToday.divide(result.dailyAllowance, 4, java.math.RoundingMode.HALF_UP)
                                LinearProgressIndicator(progress = { left.toFloat().coerceIn(0f, 1f) },
                                    color = MaterialTheme.colorScheme.tertiary,
                                    trackColor = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.14f),
                                    modifier = Modifier.fillMaxWidth().height(8.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    DetailRow(stringResource(R.string.safe_row_daily_allowance), numberFormat(context, result.dailyAllowance, currency))
                    DetailRow(stringResource(R.string.safe_row_spent_today), numberFormat(context, spentToday, currency))
                    TextButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(stringResource(if (expanded) R.string.forecast_hide_calculation else R.string.safe_calculation))
                    }
                    if (expanded) {
                        DetailRow(
                            label = stringResource(R.string.safe_row_budget_left_today),
                            value = numberFormat(context, budget - periodSpent + spentToday, currency),
                        )
                        DetailRow(
                            label = stringResource(R.string.safe_row_bills_reserved),
                            value = numberFormat(context, result.upcomingRecurringTotal, currency),
                        )
                        DetailRow(stringResource(R.string.safe_row_days_left), result.daysRemaining.toString())
                        Divider(modifier = Modifier.padding(top = 8.dp, bottom = 10.dp))
                        Text(
                            text = stringResource(R.string.safe_today_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDetails = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1.5f),
        )
        Text(text = value, style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}
