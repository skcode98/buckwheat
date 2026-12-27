package com.danilkinkin.buckwheat.wallet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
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
        val scheme = MaterialTheme.colorScheme
        val masked = com.danilkinkin.buckwheat.util.NumberDisplayConfig.maskAmounts
        val future = (forecast.projectedTotal - spent).max(BigDecimal.ZERO)
        fun money(amount: BigDecimal) = numberFormat(context, amount, currency, exact = true)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_equalizer), null, tint = scheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.forecast_date, prettyDate(finishDate, pattern = "dd MMM")),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (!masked) Text(stringResource(R.string.forecast_usage,
                    forecast.projectedPercent.setScale(0, RoundingMode.HALF_UP).toPlainString()),
                    color = if (over) scheme.error else scheme.primary, style = MaterialTheme.typography.labelLarge)
            }
            Text(stringResource(if (over) R.string.forecast_excess else R.string.forecast_balance),
                style = MaterialTheme.typography.bodyMedium)
            Text(money(remaining.abs()), style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold, color = if (over) scheme.error else scheme.primary)
            if (!masked) ForecastTrack(spent, future, budget.max(forecast.projectedTotal))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ForecastMetric(R.string.forecast_paid, money(spent), Modifier.weight(1f), scheme.primary)
                ForecastMetric(R.string.forecast_extra, money(future), Modifier.weight(1f), scheme.tertiary)
            }
            Text(stringResource(R.string.forecast_total, money(forecast.projectedTotal), money(budget)),
                style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(if (expanded) R.string.forecast_hide else R.string.forecast_show),
                style = MaterialTheme.typography.labelLarge, color = scheme.primary)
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
            val days = (countDays(finishDate, Date()) - 1).coerceAtLeast(0)
            val estimates = allocateForecast(future, previous.ifEmpty { actual })
            val sorted = (actual.keys + estimates.keys).sortedByDescending {
                (actual[it] ?: BigDecimal.ZERO) + (estimates[it] ?: BigDecimal.ZERO)
            }
            val maximum = sorted.firstOrNull()?.let {
                (actual[it] ?: BigDecimal.ZERO) + (estimates[it] ?: BigDecimal.ZERO)
            } ?: BigDecimal.ZERO
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                if (days > 0) {
                    Text(stringResource(R.string.forecast_pace,
                        money(future.divide(days.toBigDecimal(), 2, RoundingMode.HALF_UP)), days),
                        Modifier.fillMaxWidth().background(scheme.secondaryContainer, RoundedCornerShape(14.dp))
                            .padding(12.dp), color = scheme.onSecondaryContainer, style = MaterialTheme.typography.titleSmall)
                }
                Text(stringResource(R.string.patterns_category_forecasts),
                    Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(if (previous.isEmpty()) R.string.forecast_current_mix else R.string.forecast_past_mix),
                    style = MaterialTheme.typography.bodySmall)
                sorted.forEach { key ->
                    val name = when (key) {
                        is CategoryKey.BuiltIn -> stringResource(key.category.labelRes)
                        is CategoryKey.Custom -> key.name
                    }
                    val paid = actual[key] ?: BigDecimal.ZERO
                    val extra = estimates[key] ?: BigDecimal.ZERO
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text(money(paid + extra), Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.titleSmall, color = scheme.primary)
                    }
                    if (!masked) ForecastTrack(paid, extra, maximum)
                    Text(stringResource(R.string.forecast_split, money(paid), money(extra)),
                        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ForecastMetric(label: Int, value: String, modifier: Modifier, color: androidx.compose.ui.graphics.Color) {
    Column(modifier) {
        Text(stringResource(label), color = color, style = MaterialTheme.typography.labelLarge)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ForecastTrack(paid: BigDecimal, extra: BigDecimal, scale: BigDecimal) {
    if (scale.signum() <= 0) return
    val scheme = MaterialTheme.colorScheme
    fun fraction(amount: BigDecimal) = amount.divide(scale, 6, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(10.dp).clip(RoundedCornerShape(50))
        .background(scheme.outlineVariant)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction(paid + extra)).background(scheme.tertiary))
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction(paid)).background(scheme.primary))
    }
}
