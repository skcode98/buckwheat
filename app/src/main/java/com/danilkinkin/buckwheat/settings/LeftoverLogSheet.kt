package com.danilkinkin.buckwheat.settings
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.platform.LocalContext
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.util.numberFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.danilkinkin.buckwheat.util.toLocalDate
import com.danilkinkin.buckwheat.util.toDate
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.ui.tabularFigures
import com.danilkinkin.buckwheat.ui.featureCardShape
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

const val LEFTOVER_LOG_SHEET = "leftoverLog"

@Composable
fun LeftoverLogSheet(
    onClose: () -> Unit,
    viewModel: SpendsViewModel = hiltViewModel(),
) {
    val budget by viewModel.budget.collectAsStateWithLifecycle()
    val budgetCurrency by viewModel.budgetCurrency.collectAsStateWithLifecycle()
    val displayCurrency by viewModel.currency.collectAsStateWithLifecycle()
    val currency = if (budgetCurrency.isNullOrBlank()) displayCurrency else ExtendCurrency.getInstance(budgetCurrency)
    val finish by viewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val actualFinish by viewModel.finishPeriodActualDate.collectAsStateWithLifecycle()
    // Budget-scoped: leftover is what the plan's daily allowance has left.
    val spends by viewModel.periodBudgetSpends.collectAsStateWithLifecycle()
    val startDate by viewModel.startPeriodDate.collectAsStateWithLifecycle()
    val today by androidx.compose.runtime.produceState(java.time.LocalDate.now()) {
        while (true) {
            value = java.time.LocalDate.now()
            kotlinx.coroutines.delay(30_000)
        }
    }
    val days = finish?.let { java.time.temporal.ChronoUnit.DAYS.between(startDate.toLocalDate(), it.toLocalDate()) + 1 } ?: 0L
    val dailyBudget = if (days > 0) budget.divide(days.toBigDecimal(), 2, java.math.RoundingMode.DOWN)
        else BigDecimal.ZERO
    val end = listOfNotNull(finish, actualFinish).minOrNull()
    val log = remember(budget, spends, startDate, finish, end, today) {
        if (days <= 0) LeftoverLog(emptyList(), BigDecimal.ZERO)
        else buildLeftoverLog(
            dailyBudget, spends, startDate, today.toDate(), end,
            extraPennies = (budget - dailyBudget * days.toBigDecimal()).movePointRight(2).toLong(),
        )
    }
    val dayFormat = remember { SimpleDateFormat("d MMM yyyy", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = LocalBottomSheetScrollState.current.topPadding),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.leftover_log_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.bill_close))
            }
        }
        LeftoverTotalCard(log, currency)
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        if (log.days.isEmpty()) {
            EmptyState(
                icon = painterResource(R.drawable.ic_receipt),
                description = stringResource(R.string.no_complete_days),
            )
        } else {
            Text(stringResource(R.string.completed_only), Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodySmall)
            val maxLeftover = remember(log) {
                log.days.maxOfOrNull { it.leftover } ?: BigDecimal.ZERO
            }
            var selectedDay by remember(log) {
                mutableStateOf<LeftoverDay?>(log.days.lastOrNull())
            }
            LeftoverCalendar(
                currency = currency,
                days = log.days,
                maxLeftover = maxLeftover,
                selected = selectedDay,
                onSelect = { selectedDay = it },
            )
            selectedDay?.let { day ->
                LeftoverTankCard(
                    day = day,
                    currency = currency,
                    dateText = dayFormat.format(day.date),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BigDecimal.money(currency: ExtendCurrency): String =
    numberFormat(LocalContext.current, this, currency, exact = true).trim()

private data class LeftoverStats(
    val average: BigDecimal,
    val daysWithLeftover: Int,
    val spent: BigDecimal,
)

// Display-only aggregates over the rows the log already has; budget math stays in LeftoverLog.kt.
private fun leftoverStats(log: LeftoverLog): LeftoverStats {
    if (log.days.isEmpty()) return LeftoverStats(BigDecimal.ZERO, 0, BigDecimal.ZERO)
    return LeftoverStats(
        average = log.total.divide(BigDecimal(log.days.size), 2, RoundingMode.HALF_UP),
        daysWithLeftover = log.days.count { it.leftover > BigDecimal.ZERO },
        spent = log.days.fold(BigDecimal.ZERO) { acc, day -> acc + day.spent },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LeftoverTotalCard(log: LeftoverLog, currency: ExtendCurrency) {
    val stats = remember(log) { leftoverStats(log) }
    val contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = featureCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = contentColor,
        ),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                text = stringResource(R.string.leftover_log_total),
                style = MaterialTheme.typography.labelMedium,
                color = contentColor.copy(alpha = 0.72f),
            )
            Text(
                text = log.total.money(currency),
                style = MaterialTheme.typography.headlineMedium.tabularFigures,
            )
            Text(
                text = stringResource(R.string.leftover_log_days, log.days.size),
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.72f),
            )
            if (log.days.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LeftoverStatPill(
                        stringResource(R.string.leftover_log_average, stats.average.money(currency)),
                    )
                    LeftoverStatPill(
                        stringResource(R.string.leftover_log_days_with_leftover, stats.daysWithLeftover),
                    )
                    LeftoverStatPill(
                        stringResource(R.string.leftover_log_spent, stats.spent.money(currency)),
                    )
                }
            }
        }
    }
}

@Composable
private fun LeftoverStatPill(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.08f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

// Month heatmap: one dot per logged day, stronger color = more leftover. Tapping a
// day feeds the tank card below.
@Composable
private fun LeftoverCalendar(
    currency: ExtendCurrency,
    days: List<LeftoverDay>,
    maxLeftover: BigDecimal,
    selected: LeftoverDay?,
    onSelect: (LeftoverDay) -> Unit,
) {
    val monthFormat = remember { SimpleDateFormat("MMMM yyyy", Locale.getDefault()) }
    val dayOfMonthFormat = remember { SimpleDateFormat("d", Locale.getDefault()) }
    val fullDateFormat = remember { SimpleDateFormat("d MMM yyyy", Locale.getDefault()) }
    val months = remember(days) {
        days.groupBy { day ->
            Calendar.getInstance().apply { time = day.date }.let {
                it.get(Calendar.YEAR) * 100 + it.get(Calendar.MONTH)
            }
        }.toList().sortedByDescending { (key, _) -> key }
    }
    val weekdayLabels = rememberWeekdayLabels()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = featureCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            months.forEach { (_, monthDays) ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = monthFormat.format(monthDays.first().date),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.fillMaxWidth()) {
                        weekdayLabels.forEach { label ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    monthCells(monthDays).chunked(7).forEach { week ->
                        Row(Modifier.fillMaxWidth()) {
                            week.forEach { day ->
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .aspectRatio(1f),
                                ) {
                                    if (day != null) {
                                        LeftoverDayCell(
                                            day = day,
                                            dayText = dayOfMonthFormat.format(day.date),
                                            description = stringResource(
                                                R.string.leftover_log_day_description,
                                                fullDateFormat.format(day.date),
                                                day.leftover.money(currency),
                                            ),
                                            maxLeftover = maxLeftover,
                                            selected = selected?.date == day.date,
                                            onSelect = { onSelect(day) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            LeftoverLegend()
        }
    }
}

// Calendar cells for one month: leading blanks for the locale's first weekday,
// then the logged days (unlogged days stay empty).
private fun monthCells(days: List<LeftoverDay>): List<LeftoverDay?> {
    val first = Calendar.getInstance().apply {
        time = days.first().date
        set(Calendar.DAY_OF_MONTH, 1)
    }
    val leading = (first.get(Calendar.DAY_OF_WEEK) - first.firstDayOfWeek + 7) % 7
    val byDayOfMonth = days.associateBy {
        Calendar.getInstance().apply { time = it.date }.get(Calendar.DAY_OF_MONTH)
    }
    val cells = MutableList<LeftoverDay?>(leading) { null }
    for (day in 1..first.getActualMaximum(Calendar.DAY_OF_MONTH)) {
        cells += byDayOfMonth[day]
    }
    while (cells.size % 7 != 0) cells += null
    return cells
}

@Composable
private fun rememberWeekdayLabels(): List<String> = remember {
    val format = SimpleDateFormat("EEEEE", Locale.getDefault())
    val calendar = Calendar.getInstance()
    calendar.set(Calendar.DAY_OF_WEEK, calendar.firstDayOfWeek)
    List(7) {
        val label = format.format(calendar.time)
        calendar.add(Calendar.DAY_OF_MONTH, 1)
        label
    }
}

@Composable
private fun LeftoverDayCell(
    day: LeftoverDay,
    dayText: String,
    description: String,
    maxLeftover: BigDecimal,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val hasLeftover = day.leftover > BigDecimal.ZERO
    val fraction = remember(day.leftover, maxLeftover) {
        if (maxLeftover > BigDecimal.ZERO) {
            day.leftover.divide(maxLeftover, 4, RoundingMode.HALF_UP)
                .toFloat()
                .coerceIn(0f, 1f)
        } else {
            0f
        }
    }
    val background = if (hasLeftover) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f + 0.67f * fraction)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.10f)
    }

    Box(
        modifier = Modifier
            .padding(2.dp)
            .fillMaxSize()
            .clip(CircleShape)
            .background(background)
            .then(
                if (selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onSelect)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = dayText,
            style = MaterialTheme.typography.labelSmall,
            color = if (fraction > 0.55f) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun LeftoverLegend() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.leftover_log_legend_less),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        listOf(0.18f, 0.40f, 0.62f, 0.85f).forEach { alpha ->
            Box(
                Modifier
                    .height(8.dp)
                    .width(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha)),
            )
        }
        Text(
            text = stringResource(R.string.leftover_log_legend_more),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LeftoverTankCard(
    day: LeftoverDay,
    currency: ExtendCurrency,
    dateText: String,
) {
    val dailyBudget = day.allowance
    val fraction = remember(day.leftover, dailyBudget) {
        if (dailyBudget > BigDecimal.ZERO) {
            day.leftover.divide(dailyBudget, 4, RoundingMode.HALF_UP)
                .toFloat()
                .coerceIn(0f, 1f)
        } else {
            0f
        }
    }
    val contentColor = MaterialTheme.colorScheme.onPrimaryContainer

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = featureCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = contentColor,
        ),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LeftoverTank(
                fraction = fraction,
                modifier = Modifier
                    .width(66.dp)
                    .height(100.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                    text = stringResource(R.string.leftover_log_leftover_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor.copy(alpha = 0.72f),
                )
                Text(
                    text = day.leftover.money(currency),
                    style = MaterialTheme.typography.headlineSmall.tabularFigures,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.leftover_log_daily_budget, dailyBudget.money(currency)),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(R.string.leftover_log_spent, day.spent.money(currency)),
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.72f),
                )
                if (day.debtIn.signum() > 0) {
                    Text(stringResource(R.string.leftover_debt_in, day.debtIn.money(currency)),
                        style = MaterialTheme.typography.bodySmall)
                }
                if (day.debtOut.signum() > 0) {
                    Text(stringResource(R.string.leftover_debt_out, day.debtOut.money(currency)),
                        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun LeftoverTank(
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(
        topStart = 12.dp,
        topEnd = 12.dp,
        bottomStart = 26.dp,
        bottomEnd = 26.dp,
    )
    val borderColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.35f)
    val tickColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.20f)
    val fill = Brush.verticalGradient(
        listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
        ),
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.06f))
            .border(2.dp, borderColor, shape),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(fraction)
                .background(fill),
        )
        Canvas(Modifier.fillMaxSize()) {
            for (tick in 1..3) {
                val y = size.height * tick / 4f
                drawLine(tickColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
        }
        Text(
            text = stringResource(
                R.string.leftover_log_tank_percent,
                (fraction * 100).roundToInt(),
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp),
        )
    }
}
