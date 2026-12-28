package com.danilkinkin.buckwheat.wallet

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.categoryTotals
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.util.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.WeekFields
import androidx.compose.ui.platform.LocalConfiguration

const val FORECAST_SHEET = "budgetForecast"

@Composable
internal fun ForecastSheet(model: SpendsViewModel, onBack: () -> Unit) {
    val budget by model.budget.collectAsStateWithLifecycle()
    val start by model.startPeriodDate.collectAsStateWithLifecycle()
    val end by model.finishPeriodDate.collectAsStateWithLifecycle()
    val currency by model.currency.collectAsStateWithLifecycle()
    val current by model.periodBudgetSpends.collectAsStateWithLifecycle()
    val periods by model.budgetPeriods.collectAsStateWithLifecycle()
    val history by model.archivedTransactions.collectAsStateWithLifecycle()
    val accounts by model.allAccounts.collectAsStateWithLifecycle()
    val scope by model.budgetScope.collectAsStateWithLifecycle()
    val templates by model.recurringTemplates.collectAsStateWithLifecycle()
    val pending by model.pendingRecurringCharges.collectAsStateWithLifecycle()
    val first = start.toLocalDate()
    val last = end?.toLocalDate() ?: return
    val today = minOf(LocalDate.now(), last)
    if (today < first) return
    var horizon by rememberSaveable(first, last) { mutableIntStateOf(2) }
    var explain by rememberSaveable { mutableStateOf(false) }
    val cutoff = minOf(last, when (horizon) {
        0 -> today.plusDays(1)
        1 -> today.with(WeekFields.of(LocalConfiguration.current.locales[0]).dayOfWeek(), 7)
        else -> today.withDayOfMonth(today.lengthOfMonth())
    })
    val ids = parseAccountIds(scope.accountIds)
    val defaultAccount = AccountBalances.defaultAccountId(accounts)
    val bills = if (isAccountInBudgetScope(null, ids, defaultAccount)) templates else emptyList()
    val prior = remember(periods, scope, currency, first) {
        periods.filter {
            !it.paused && !it.isImported && it.currencyCode == currency.value &&
                parseAccountIds(it.accountIds) == ids && it.trackType == scope.trackType &&
                it.budgetType == scope.budgetType && (it.actualFinishDate ?: it.finishDate).toLocalDate() < first
        }.sortedByDescending { it.actualFinishDate ?: it.finishDate }.take(3)
    }
    val archive = remember(history, prior, ids, defaultAccount) {
        val byId = prior.associateBy { it.id }
        history.filter { row ->
            val period = byId[row.periodId] ?: return@filter false
            row.type == TransactionType.SPENT && !row.isBudgetMarker &&
                isAccountInBudgetScope(row.accountId, ids, defaultAccount) &&
                row.date.toLocalDate() in period.startDate.toLocalDate()..(period.actualFinishDate ?: period.finishDate).toLocalDate()
        }.map { it.toTransaction() }
    }
    val actual = remember(current, first, today) {
        current.filter { it.type == TransactionType.SPENT && !it.isBudgetMarker && it.date.toLocalDate() in first..today }
    }
    val spent = remember(actual) { actual.sumOf { it.value } }
    val split = remember(actual, archive, bills, pending, ids, defaultAccount, today, cutoff) {
        splitForecastBills(archive + actual, bills, today, cutoff,
            pending.filter { isAccountInBudgetScope(it.accountId, ids, defaultAccount) })
    }
    val everyday = remember(split.everyday, prior, first, today, cutoff) {
        val observations = mutableMapOf<LocalDate, BigDecimal>()
        fun include(from: LocalDate, to: LocalDate) {
            for (epoch in from.toEpochDay()..to.toEpochDay()) observations[LocalDate.ofEpochDay(epoch)] = BigDecimal.ZERO
        }
        prior.forEach { include(it.startDate.toLocalDate(), (it.actualFinishDate ?: it.finishDate).toLocalDate()) }
        include(first, today)
        for (row in split.everyday) {
            val day = row.date.toLocalDate()
            observations[day] = observations.getValue(day) + row.value
        }
        val currentTotal = observations.filterKeys { it >= first }.values.sumOf { it }
        val elapsed = today.toEpochDay() - first.toEpochDay() + 1
        val pace = currentTotal.divide(elapsed.toBigDecimal(), 6, RoundingMode.HALF_UP)
        predictDays(observations, pace, today.plusDays(1), cutoff).values.sumOf { it }
    }
    val categories = remember(split.everyday, first, everyday) {
        val (past, recent) = split.everyday.partition { it.date.toLocalDate() < first }
        allocateForecast(everyday, categoryTotals(past).ifEmpty { categoryTotals(recent) }.toMap())
            .entries.sortedByDescending { it.value }
    }
    val total = spent + everyday + split.scheduled
    val balance = budget - total
    val masked = NumberDisplayConfig.maskAmounts
    val context = LocalContext.current
    fun money(value: BigDecimal) = numberFormat(context, value, currency, exact = true)
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
        .padding(top = LocalBottomSheetScrollState.current.topPadding, bottom = LocalWindowInsets.current.calculateBottomPadding())
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.bill_close)) }
            Text(stringResource(R.string.prediction_heading), style = MaterialTheme.typography.titleLarge)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(R.string.forecast_day, R.string.forecast_week, R.string.forecast_month).forEachIndexed { index, label ->
                FilterChip(selected = horizon == index, onClick = { horizon = index }, label = { Text(stringResource(label)) })
            }
        }
        Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primaryContainer) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.forecast_spend_through, prettyDate(cutoff.toDate(), "dd MMM")))
                Text(money(total), style = MaterialTheme.typography.displaySmall)
                Text(stringResource(if (balance.signum() < 0) R.string.forecast_over else R.string.forecast_left, money(balance.abs())))
                if (!masked) {
                    val scale = budget.max(total)
                    Row(Modifier.fillMaxWidth().height(12.dp)) {
                        for ((amount, color) in listOf(spent to colors.primary, everyday to colors.tertiary,
                            split.scheduled to colors.secondary, balance to colors.surfaceVariant)) {
                            if (amount.signum() > 0 && scale.signum() > 0) {
                                Spacer(Modifier.fillMaxHeight().weight(amount.divide(scale, 8, RoundingMode.HALF_UP)
                                    .toFloat().coerceAtLeast(0.000001f)).background(color))
                            }
                        }
                    }
                }
                PredictionLine(stringResource(R.string.forecast_paid), money(spent))
                PredictionLine(stringResource(R.string.forecast_everyday), money(everyday))
                PredictionLine(stringResource(R.string.forecast_bills), money(split.scheduled))
            }
        }
        if (!masked && categories.isNotEmpty()) {
            Text(stringResource(R.string.forecast_categories), style = MaterialTheme.typography.titleMedium)
            for ((key, amount) in categories) {
                val label = when (key) {
                    is CategoryKey.BuiltIn -> stringResource(key.category.labelRes)
                    is CategoryKey.Custom -> key.name
                }
                PredictionLine(label, money(amount))
                LinearProgressIndicator(progress = { amount.divide(everyday, 4, RoundingMode.HALF_UP).toFloat() },
                    modifier = Modifier.fillMaxWidth())
            }
        }
        TextButton(onClick = { explain = !explain }) {
            Text(stringResource(if (explain) R.string.forecast_hide_calculation else R.string.forecast_why))
        }
        if (explain) {
            Text(if (prior.isEmpty()) stringResource(R.string.forecast_current_only)
                else stringResource(R.string.forecast_history_note, prior.size))
            Text(stringResource(R.string.forecast_model_note))
        }
    }
}

@Composable
private fun PredictionLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}
