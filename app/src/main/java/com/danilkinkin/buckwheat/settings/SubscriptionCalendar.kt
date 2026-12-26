package com.danilkinkin.buckwheat.settings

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
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.phaseAnchor
import com.danilkinkin.buckwheat.data.entities.resolvedNextPaymentDate
import com.danilkinkin.buckwheat.util.numberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun SubscriptionCalendar(templates: List<RecurringTemplate>, currency: ExtendCurrency) {
    val today = LocalDate.now()
    val context = LocalContext.current
    var month by remember(today) { mutableStateOf(YearMonth.from(today)) }
    val last = today.plusYears(1)
    val due = remember(month, templates, today) {
        val start = maxOf(today, month.atDay(1))
        val end = minOf(last, month.atEndOfMonth())
        templates.filter { it.isEffectivelyActive }.flatMap { template ->
            val next = template.resolvedNextPaymentDate(today)
            val dates = template.cadenceSpec.occurrencesBetween(
                template.phaseAnchor(today), maxOf(start, next.plusDays(1)), end.plusDays(1))
            (if (next in start..end) listOf(next) + dates else dates).map { it to template }
        }.groupBy({ it.first }, { it.second })
    }
    var selected by remember(month, due) { mutableStateOf(due.keys.minOrNull() ?: maxOf(today, month.atDay(1))) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.subscription_calendar), style = MaterialTheme.typography.titleMedium)
            ActivityMonth(month, today, last, selected,
                intensity = { due[it].orEmpty().size / 3f },
                onMonth = { month = it }, onDay = { selected = it })
            Text(selected.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                style = MaterialTheme.typography.labelLarge)
            val payments = due[selected].orEmpty()
            if (payments.isEmpty()) Text(stringResource(R.string.no_charges))
            payments.forEach {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(it.comment, Modifier.weight(1f))
                    Text(numberFormat(context, it.amount, currency), Modifier.weight(1f, fill = false))
                }
            }
        }
    }
}
