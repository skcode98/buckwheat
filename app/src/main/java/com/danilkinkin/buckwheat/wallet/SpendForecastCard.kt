package com.danilkinkin.buckwheat.wallet

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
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
import com.danilkinkin.buckwheat.ui.LocalAppearance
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
    val first = start?.toLocalDate() ?: return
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
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
        .padding(top = LocalBottomSheetScrollState.current.topPadding,
            bottom = LocalWindowInsets.current.calculateBottomPadding())
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.bill_close)) }
            Text(stringResource(R.string.forecast_date, prettyDate(last.toDate(), "dd MMM")), style = MaterialTheme.typography.titleLarge)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(R.string.forecast_period, R.string.forecast_week, R.string.forecast_month).forEachIndexed { i, label ->
                FilterChip(selected = horizon == i, onClick = { horizon = i }, label = { Text(stringResource(label)) })
            }
        }
        Surface(shape = MaterialTheme.shapes.extraLarge, color = scheme.primaryContainer) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.forecast_spend_through, cutoffText), style = MaterialTheme.typography.labelLarge)
                Text(money(total), style = MaterialTheme.typography.displaySmall)
                if (!masked) {
                    SpendingPath(first, today, cutoff, actualByDay, upcoming, total)
                }
                Text(stringResource(R.string.forecast_split, money(spent), money(extra)))
                HorizontalDivider()
                Text(stringResource(if (balance.signum() < 0) R.string.forecast_over else R.string.forecast_left, money(balance.abs())))
            }
        }
        Text(stringResource(R.string.forecast_daily), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.forecast_daily_desc), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.forecast_future, upcoming.size, money(extra),
            money(if (upcoming.isEmpty()) BigDecimal.ZERO else extra.divide(upcoming.size.toBigDecimal(), 2, RoundingMode.HALF_UP))))
        if (upcoming.isNotEmpty()) {
            // Each column carries a date and an exact amount, including zero-spend estimates.
            val maximum = upcoming.values.maxOrNull() ?: BigDecimal.ZERO
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                upcoming.forEach { (date, amount) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(money(amount), style = MaterialTheme.typography.labelSmall)
                        if (!masked) {
                            val ratio = if (maximum.signum() == 0) 0f else amount.divide(maximum, 4, RoundingMode.HALF_UP).toFloat()
                            Box(Modifier.padding(vertical = 4.dp).width(28.dp).height(4.dp + 64.dp * ratio)
                                .background(scheme.tertiary, RoundedCornerShape(8.dp)))
                        }
                        Text(prettyDate(date.toDate(), "EEE d"), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Text(stringResource(R.string.forecast_model_note), style = MaterialTheme.typography.bodySmall)
        if (prior.isNotEmpty()) Text(stringResource(R.string.forecast_history_note, prior.size), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.patterns_category_forecasts), style = MaterialTheme.typography.titleLarge)
        val facts = StringBuilder("Budget $budget; recorded $spent; through $cutoff projected total $total; expected additional $extra. Currency ${currency.value}.")
        upcoming.entries.take(7).forEach { facts.append("\n${it.key}: expected ${it.value}") }
        Column(if (LocalAppearance.current.reduceMotion) Modifier else Modifier.animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ranked.forEach { key ->
                val label = when (key) {
                    is CategoryKey.BuiltIn -> stringResource(key.category.labelRes)
                    is CategoryKey.Custom -> key.name
                }
                val recorded = paid.getOrDefault(key, BigDecimal.ZERO)
                val projected = estimates.getOrDefault(key, BigDecimal.ZERO)
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text(money(recorded + projected), style = MaterialTheme.typography.titleMedium)
                    }
                    if (!masked && total.signum() > 0) {
                        val share = (recorded + projected).divide(total, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
                        LinearProgressIndicator(progress = { share }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    }
                    Text(stringResource(R.string.forecast_split, money(recorded), money(projected)), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (!masked) {
            ranked.take(6).forEach { key ->
                val name = when (key) {
                    is CategoryKey.BuiltIn -> stringResource(key.category.labelRes)
                    is CategoryKey.Custom -> key.name
                }
                facts.append("\n${name.take(60)}: recorded ${paid[key] ?: 0}, expected ${estimates[key] ?: 0}")
            }
            ForecastExplanation(facts.toString())
        }
    }
}

@Composable
private fun SpendingPath(
    first: LocalDate, today: LocalDate, cutoff: LocalDate,
    recorded: Map<LocalDate, BigDecimal>, estimates: Map<LocalDate, BigDecimal>, total: BigDecimal,
) {
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    val highlight = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.fillMaxWidth().height(100.dp).padding(vertical = 6.dp, horizontal = 4.dp)) {
        val days = cutoff.toEpochDay() - first.toEpochDay() + 1
        val scale = total.max(BigDecimal.ONE)
        fun x(day: LocalDate) = size.width * (day.toEpochDay() - first.toEpochDay() + 1) / days
        fun y(value: BigDecimal) = size.height * (1f - value.divide(scale, 5, RoundingMode.HALF_UP).toFloat())
        var cumulative = BigDecimal.ZERO
        val actualPath = Path().apply {
            moveTo(0f, size.height)
            for ((day, amount) in recorded) {
                lineTo(x(day), y(cumulative))
                cumulative += amount
                lineTo(x(day), y(cumulative))
            }
            lineTo(x(today), y(cumulative))
        }
        val now = Offset(x(today), y(cumulative))
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
        drawPath(actualPath, ink, style = stroke)
        actualPath.lineTo(now.x, size.height)
        actualPath.close()
        drawPath(actualPath, ink.copy(alpha = 0.09f))
        val futurePath = Path().apply {
            moveTo(now.x, now.y)
            for ((day, amount) in estimates) {
                cumulative += amount
                lineTo(x(day), y(cumulative))
            }
        }
        drawPath(futurePath, highlight, style = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 3.dp.toPx()))))
        drawCircle(ink, 4.dp.toPx(), now)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(prettyDate(first.toDate(), "MMM d"), style = MaterialTheme.typography.labelSmall)
        Text(prettyDate(cutoff.toDate(), "MMM d"), style = MaterialTheme.typography.labelSmall)
    }
}
