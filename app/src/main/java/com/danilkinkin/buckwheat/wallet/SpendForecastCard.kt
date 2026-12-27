package com.danilkinkin.buckwheat.wallet

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.categoryTotals
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.util.countDays
import java.math.BigDecimal
import java.math.RoundingMode
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.prettyDate
import java.util.Date
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.featureCardShape

@Composable
fun SpendForecastCard(
    forecast: SpendForecast,
    currency: ExtendCurrency,
    finishDate: Date,
    budget: BigDecimal,
    spent: BigDecimal,
    start: Date,
    model: SpendsViewModel,
) {
    var expanded by remember(start, finishDate) { mutableStateOf(false) }
    val context = LocalContext.current
    val remaining = (budget - forecast.projectedTotal).setScale(2, java.math.RoundingMode.HALF_UP)
    val over = remaining.signum() < 0

    Card(
        onClick = { expanded = !expanded },
        shape = featureCardShape,
        modifier = Modifier.fillMaxWidth(),
        colors = featureCardColors(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_equalizer),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    stringResource(
                        if (over) R.string.forecast_over else R.string.forecast_left,
                        numberFormat(context, remaining.abs(), currency, exact = true),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.forecast_projected,
                        forecast.projectedPercent.setScale(0, java.math.RoundingMode.HALF_UP)
                            .coerceAtMost(java.math.BigDecimal.valueOf(Int.MAX_VALUE.toLong())).toInt(),
                        numberFormat(context, forecast.projectedTotal, currency, exact = true),
                        prettyDate(finishDate, pattern = "dd MMM"),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(if (expanded) R.string.forecast_hide else R.string.forecast_show),
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (expanded) {
            val current by model.periodBudgetSpends.collectAsStateWithLifecycle()
            val periods by model.budgetPeriods.collectAsStateWithLifecycle()
            val history by model.archivedTransactions.collectAsStateWithLifecycle()
            val accounts by model.allAccounts.collectAsStateWithLifecycle()
            val scope by model.budgetScope.collectAsStateWithLifecycle()
            val previous = remember(periods, history, accounts, scope, start, currency) {
                val scopeIds = parseAccountIds(scope.accountIds)
                val ids = periods.filter {
                    !it.isImported && !it.paused && it.currencyCode == currency.value &&
                        (it.actualFinishDate ?: it.finishDate).before(start) &&
                        parseAccountIds(it.accountIds) == scopeIds
                }.sortedByDescending { it.actualFinishDate ?: it.finishDate }.take(3).map { it.id }
                val default = AccountBalances.defaultAccountId(accounts)
                categoryTotals(history.filter {
                    it.periodId in ids && !it.isBudgetMarker && it.type == TransactionType.SPENT &&
                        isAccountInBudgetScope(it.accountId, scopeIds, default)
                }.map { it.toTransaction() }).toMap()
            }
            val actual = remember(current) { categoryTotals(current).toMap() }
            val future = (forecast.projectedTotal - spent).max(BigDecimal.ZERO)
            val days = (countDays(finishDate, Date()) - 1).coerceAtLeast(0)
            val estimates = allocateForecast(future, previous.ifEmpty { actual })
            fun money(amount: BigDecimal) = numberFormat(context, amount, currency, exact = true)
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                Text(stringResource(R.string.forecast_so_far, money(spent), money(budget)))
                if (days > 0) {
                    Text(stringResource(R.string.forecast_future, days, money(future),
                        money(future.divide(days.toBigDecimal(), 2, RoundingMode.HALF_UP))))
                }
                Text(stringResource(R.string.patterns_category_forecasts),
                    Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(if (previous.isEmpty()) R.string.forecast_current_mix else R.string.forecast_past_mix),
                    style = MaterialTheme.typography.bodySmall)
                (actual.keys + estimates.keys).forEach { key ->
                    val name = when (key) {
                        is CategoryKey.BuiltIn -> stringResource(key.category.labelRes)
                        is CategoryKey.Custom -> key.name
                    }
                    val paid = actual[key] ?: BigDecimal.ZERO
                    Text(name, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge)
                    Text(stringResource(R.string.forecast_category_line, money(paid),
                        money(paid + (estimates[key] ?: BigDecimal.ZERO))), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
