package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.ui.tabularFigures
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Locale

const val LEFTOVER_LOG_SHEET = "leftoverLog"

// Per-day leftover budget log for the current period: each past day (and today)
// logs max(0, daily budget - spent), so overspent days log zero, not a negative.
@Composable
fun LeftoverLogSheet(
    onClose: () -> Unit,
    viewModel: SpendsViewModel = hiltViewModel(),
) {
    val dailyBudget by viewModel.dailyBudget.collectAsStateWithLifecycle()
    // Budget-scoped: leftover is what the plan's daily allowance has left.
    val spends by viewModel.periodBudgetSpends.collectAsStateWithLifecycle()
    val startDate by viewModel.startPeriodDate.collectAsStateWithLifecycle()
    val log = remember(dailyBudget, spends, startDate) {
        buildLeftoverLog(dailyBudget, spends, startDate)
    }
    val dayFormat = remember { SimpleDateFormat("d MMM yyyy", Locale.getDefault()) }
    val monthFormat = remember { SimpleDateFormat("MMMM yyyy", Locale.getDefault()) }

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
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.bill_close))
            }
        }
        LeftoverTotalCard(log)
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        if (log.days.isEmpty()) {
            EmptyState(
                icon = painterResource(R.drawable.ic_receipt),
                description = stringResource(R.string.leftover_log_empty),
            )
        } else {
            val maxLeftover = remember(log) {
                log.days.maxOfOrNull { it.leftover } ?: BigDecimal.ZERO
            }
            var lastMonth: String? = null
            log.days.asReversed().forEach { day ->
                val month = monthFormat.format(day.date)
                if (month != lastMonth) {
                    MonthHeader(month)
                    lastMonth = month
                }
                LeftoverDayRow(
                    day = day,
                    dateText = dayFormat.format(day.date),
                    maxLeftover = maxLeftover,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun BigDecimal.money(): String = setScale(2, RoundingMode.HALF_UP).toPlainString()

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
private fun LeftoverTotalCard(log: LeftoverLog) {
    val stats = remember(log) { leftoverStats(log) }
    val contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.extraLarge,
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
                text = log.total.money(),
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
                        stringResource(R.string.leftover_log_average, stats.average.money()),
                    )
                    LeftoverStatPill(
                        stringResource(R.string.leftover_log_days_with_leftover, stats.daysWithLeftover),
                    )
                    LeftoverStatPill(
                        stringResource(R.string.leftover_log_spent, stats.spent.money()),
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

@Composable
private fun MonthHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
    )
}

@Composable
private fun LeftoverDayRow(
    day: LeftoverDay,
    dateText: String,
    maxLeftover: BigDecimal,
) {
    val hasLeftover = day.leftover > BigDecimal.ZERO
    val amountColor = if (hasLeftover) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val fraction = remember(day.leftover, maxLeftover) {
        if (maxLeftover > BigDecimal.ZERO) {
            day.leftover.divide(maxLeftover, 4, RoundingMode.HALF_UP)
                .toFloat()
                .coerceIn(0f, 1f)
        } else {
            0f
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = dateText,
                style = MaterialTheme.typography.bodyLarge,
                color = if (hasLeftover) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Text(
                text = stringResource(R.string.leftover_log_spent, day.spent.money()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(
            modifier = Modifier.width(100.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = day.leftover.money(),
                style = MaterialTheme.typography.titleMedium.tabularFigures,
                color = amountColor,
                maxLines = 1,
                textAlign = TextAlign.End,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f)),
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}
