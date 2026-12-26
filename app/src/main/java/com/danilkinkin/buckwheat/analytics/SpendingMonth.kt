package com.danilkinkin.buckwheat.analytics

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ActivityMonth
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun SpendingMonth(
    spends: List<Transaction>,
    currency: ExtendCurrency,
    start: LocalDate,
    end: LocalDate,
    onOpen: (LocalDate) -> Unit,
) {
    if (end < start || NumberDisplayConfig.maskAmounts) return
    val context = LocalContext.current
    val rows = remember(spends, start, end) {
        spends.groupBy { it.date.toLocalDate() }.filterKeys { it in start..end }
    }
    val totals = remember(rows) { rows.mapValues { (_, items) -> items.sumOf { it.value } } }
    var selected by remember(start, end) { mutableStateOf(end) }
    val month = YearMonth.from(selected)
    val peak = totals.values.maxOrNull() ?: BigDecimal.ZERO
    fun total(day: LocalDate) = totals[day] ?: BigDecimal.ZERO
    fun week(last: LocalDate) = (0L..6L).sumOf { total(last.minusDays(it)) }
    Surface(shape = com.danilkinkin.buckwheat.ui.featureCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.spend_heatmap), style = MaterialTheme.typography.titleMedium)
            ActivityMonth(month, start, end, selected,
                intensity = { if (peak.signum() <= 0) 0f else total(it).divide(peak, 5, RoundingMode.UP).toFloat() },
                onMonth = { selected = minOf(it.atEndOfMonth(), end) },
                onDay = { selected = it })
            Text(selected.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                style = MaterialTheme.typography.labelLarge)
            Text(numberFormat(context, total(selected), currency), style = MaterialTheme.typography.headlineSmall)
            if (selected.minusDays(13) >= start) {
                val current = week(selected)
                val previous = week(selected.minusWeeks(1))
                val largest = maxOf(current, previous, BigDecimal.ONE)
                listOf(R.string.seven_ending to current, R.string.seven_before to previous).forEach { (label, sum) ->
                    Text(stringResource(label, numberFormat(context, sum, currency)),
                        style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(
                        progress = { sum.divide(largest, 5, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (selected > start) {
                Text(stringResource(R.string.day_before, numberFormat(context, total(selected.minusDays(1)), currency)))
            }
            val count = rows[selected]?.size ?: 0
            if (count > 0) {
                FilledTonalButton(onClick = { onOpen(selected) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.show_activity_day_count, count))
                }
            } else {
                Text(stringResource(R.string.no_spending_this_day), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
