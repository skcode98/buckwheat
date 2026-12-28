package com.danilkinkin.buckwheat.wallet

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.geometry.CornerRadius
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
    val first = start.toLocalDate()
    val last = end?.toLocalDate() ?: return
    val today = minOf(LocalDate.now(), last)
    if (today < first) return
    val prior = remember(periods, scope, currency, first) {
        periods.filter {
            !it.paused && !it.isImported && it.currencyCode == currency.value &&
                parseAccountIds(it.accountIds) == parseAccountIds(scope.accountIds) &&
                it.trackType == scope.trackType && it.budgetType == scope.budgetType &&
                (it.actualFinishDate ?: it.finishDate).toLocalDate() < first
        }.sortedByDescending { it.actualFinishDate ?: it.finishDate }.take(3)
    }
    val archive = remember(history, prior, accounts, scope) {
        val byId = prior.associateBy { it.id }
        val ids = parseAccountIds(scope.accountIds)
        val default = AccountBalances.defaultAccountId(accounts)
        history.filter { row ->
            val period = byId[row.periodId] ?: return@filter false
            row.type == TransactionType.SPENT && !row.isBudgetMarker &&
                isAccountInBudgetScope(row.accountId, ids, default) &&
                row.date.toLocalDate() in period.startDate.toLocalDate()..(period.actualFinishDate ?: period.finishDate).toLocalDate()
        }.map { it.toTransaction() }
    }
    val actual = remember(current, first, today) {
        current.filter { it.type == TransactionType.SPENT && !it.isBudgetMarker && it.date.toLocalDate() in first..today }
    }
    val spent = remember(actual) { actual.sumOf { it.value } }
    val actualByDay = remember(actual) {
        actual.groupBy { it.date.toLocalDate() }.mapValues { (_, entries) -> entries.sumOf { it.value } }.toSortedMap()
    }
    val daily = remember(prior, archive, actual, first, today, last) {
        val observed = mutableMapOf<LocalDate, BigDecimal>()
        fun include(from: LocalDate, to: LocalDate) {
            for (epoch in from.toEpochDay()..to.toEpochDay()) observed[LocalDate.ofEpochDay(epoch)] = BigDecimal.ZERO
        }
        prior.forEach { include(it.startDate.toLocalDate(), (it.actualFinishDate ?: it.finishDate).toLocalDate()) }
        include(first, today)
        for (row in archive + actual) {
            val day = row.date.toLocalDate()
            observed[day] = observed.getValue(day) + row.value
        }
        val elapsed = today.toEpochDay() - first.toEpochDay() + 1
        predictDays(observed, spent.divide(elapsed.toBigDecimal(), 6, RoundingMode.HALF_UP), today.plusDays(1), last)
    }
    val weights = remember(archive, actual) { categoryTotals(archive).ifEmpty { categoryTotals(actual) }.toMap() }
    val paid = remember(actual) { categoryTotals(actual).toMap() }
    var horizon by rememberSaveable(first, last) { mutableIntStateOf(0) }
    val locale = LocalConfiguration.current.locales[0]
    val weekEnd = today.with(WeekFields.of(locale).dayOfWeek(), 7)
    val cutoff = minOf(last, when (horizon) { 1 -> weekEnd; 2 -> today.withDayOfMonth(today.lengthOfMonth()); else -> last })
    val upcoming = remember(daily, cutoff) { daily.filterKeys { it <= cutoff } }
    val extra = upcoming.values.sumOf { it }
    val total = spent + extra
    val balance = budget - total
    val estimates = allocateForecast(extra, weights)
    val ranked = (paid.keys + estimates.keys).sortedByDescending {
        paid.getOrDefault(it, BigDecimal.ZERO) + estimates.getOrDefault(it, BigDecimal.ZERO)
    }
    val context = LocalContext.current
    val masked = NumberDisplayConfig.maskAmounts
    fun money(amount: BigDecimal) = numberFormat(context, amount, currency, exact = true)
    val scheme = MaterialTheme.colorScheme
    val cutoffText = prettyDate(cutoff.toDate(), "dd MMM")
    val usage = if (budget.signum() > 0) total.divide(budget, 2, RoundingMode.HALF_UP).toFloat() else 0f

    Column(
        Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = LocalBottomSheetScrollState.current.topPadding, bottom = LocalWindowInsets.current.calculateBottomPadding())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ---------- Header ----------
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.bill_close))
            }
            Text(stringResource(R.string.forecast_date, prettyDate(last.toDate(), "dd MMM")),
                style = MaterialTheme.typography.titleLarge)
        }

        // ---------- Big projection card ----------
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = scheme.primaryContainer,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.forecast_spend_through, cutoffText),
                        style = MaterialTheme.typography.labelLarge)
                    Text(money(total), style = MaterialTheme.typography.displaySmall)
                }
                // Budget usage progress bar (graphical, not text)
                LinearProgressIndicator(
                    progress = { usage.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    trackColor = scheme.onSurfaceVariant.copy(alpha = 0.2f),
                )
                Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (balance.signum() < 0) R.string.forecast_over else R.string.forecast_left,
                        money(balance.abs())), style = MaterialTheme.typography.bodyLarge)
                    Text(if (usage >= 1f) stringResource(R.string.forecast_usage, (usage * 100).toInt())
                    else stringResource(R.string.forecast_usage, (usage * 100).toInt()),
                        style = MaterialTheme.typography.labelMedium)
                }
                // Horizon chips: Budget / Week / Month
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(R.string.forecast_period, R.string.forecast_week, R.string.forecast_month).forEachIndexed { i, label ->
                        FilterChip(
                            selected = horizon == i,
                            onClick = { horizon = i },
                            label = { Text(stringResource(label), style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }
            }
        }

        // ---------- Daily outlook (Canvas bar chart) ----------
        Text(stringResource(R.string.forecast_daily), style = MaterialTheme.typography.titleLarge)
        if (upcoming.isNotEmpty()) {
            val maximum = upcoming.values.maxOrNull() ?: BigDecimal.ZERO
            Canvas(
                modifier = Modifier.fillMaxWidth().height(140.dp).padding(horizontal = 16.dp),
            ) {
                val days = upcoming.keys.toList()
                val width = size.width
                val barWidth = width / days.size.coerceAtLeast(1) * 0.6f
                val gap = (width / days.size.coerceAtLeast(1)) * 0.4f
                val topY = 24f
                val bottomY = size.height - 24f
                val scale = if (maximum.signum() == 0) 1f else (bottomY - topY) / maximum.toFloat()
                var x = 8f
                upcoming.entries.forEach { (date, amount) ->
                    val barH = amount.toFloat() * scale
                    val barTop = bottomY - barH
                    val isToday = !date.isBefore(today)
                    drawRoundRect(
                        color = if (isToday) scheme.tertiary else scheme.primary.copy(alpha = 0.5f),
                        topLeft = Offset(x, barTop),
                        size = Size(barWidth.coerceAtLeast(6f), barH.coerceAtLeast(1f)),
                        cornerRadius = CornerRadius(4f),
                    )
                    x += barWidth + gap
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(money(extra), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.forecast_future, upcoming.size, money(extra),
                    money(if (upcoming.isEmpty()) BigDecimal.ZERO else extra.divide(upcoming.size.toBigDecimal(), 2, RoundingMode.HALF_UP))),
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        } else {
            Text(stringResource(R.string.forecast_no_future_days), style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant)
        }

        // ---------- Category distribution (graphical bars) ----------
        if (ranked.isNotEmpty()) {
            Text(stringResource(R.string.patterns_category_forecasts), style = MaterialTheme.typography.titleLarge)
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ranked.take(8).forEach { key ->
                    val label = when (key) {
                        is CategoryKey.BuiltIn -> stringResource(key.category.labelRes)
                        is CategoryKey.Custom -> key.name
                    }
                    val recorded = paid.getOrDefault(key, BigDecimal.ZERO)
                    val projected = estimates.getOrDefault(key, BigDecimal.ZERO)
                    val combined = recorded + projected
                    val share = if (total.signum() > 0) combined.divide(total, 4, RoundingMode.HALF_UP).toFloat() else 0f
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                            Text(money(combined), style = MaterialTheme.typography.bodyLarge)
                        }
                        LinearProgressIndicator(
                            progress = { share.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            trackColor = scheme.onSurfaceVariant.copy(alpha = 0.15f),
                        )
                        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.forecast_split, money(recorded), money(projected)),
                                style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}
