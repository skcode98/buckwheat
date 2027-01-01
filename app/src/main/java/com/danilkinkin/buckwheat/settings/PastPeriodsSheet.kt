package com.danilkinkin.buckwheat.settings

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.danilkinkin.buckwheat.tools.ArchivedBudgetCopy
import com.danilkinkin.buckwheat.tools.BudgetDeleteMode
import com.danilkinkin.buckwheat.tools.ToolsStore
import com.danilkinkin.buckwheat.tools.InfoCallout
import com.danilkinkin.buckwheat.tools.StickyMetricHeader
import com.danilkinkin.buckwheat.tools.duplicateBudgetName
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.BudgetLevelBadge
import com.danilkinkin.buckwheat.analytics.BudgetStatusBadge
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.budget.budgetLevel
import com.danilkinkin.buckwheat.data.budget.daysLeftInclusive
import com.danilkinkin.buckwheat.data.budget.recommendedDailySpend
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.prettyDate
import com.danilkinkin.buckwheat.util.toLocalDate
import com.danilkinkin.buckwheat.wallet.budgetScopeLabel
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode

const val PAST_PERIODS_SHEET = "pastPeriods"
const val PERIOD_DETAIL_SHEET = "periodDetail"

@Composable
fun PastPeriodsSheet(
    appViewModel: AppViewModel = hiltViewModel(),
    archivesViewModel: ArchivesViewModel = hiltViewModel(),
) {
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val periods by archivesViewModel.periods.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var periodToDelete by remember { mutableStateOf<BudgetPeriod?>(null) }

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    periodToDelete?.let { period ->
        AlertDialog(
            onDismissRequest = { periodToDelete = null },
            title = { Text(stringResource(R.string.past_periods_delete_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(
                            R.string.past_periods_delete_message,
                            prettyDate(period.startDate, showTime = false, forceShowDate = true),
                            prettyDate(period.finishDate, showTime = false, forceShowDate = true),
                        )
                    )
                    InfoCallout(
                        text = stringResource(R.string.past_periods_delete_info),
                    )
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(
                        onClick = {
                            val deleteJob = archivesViewModel.deletePeriod(period.id)
                            periodToDelete = null
                            scope.launch {
                                deleteJob.join()
                                appViewModel.showSnackbar(context.getString(R.string.past_periods_deleted))
                            }
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(stringResource(R.string.tools_delete_budget_only))
                    }
                    TextButton(
                        onClick = {
                            val deleteJob = archivesViewModel.deletePeriodWithTransactions(period.id)
                            periodToDelete = null
                            scope.launch {
                                deleteJob.join()
                                appViewModel.showSnackbar(context.getString(R.string.past_periods_deleted))
                            }
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(stringResource(R.string.tools_delete_budget_and_transactions))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { periodToDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.past_periods_title))

            if (periods.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.past_periods_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = navigationBarHeight),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "budget_history_graph") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StickyMetricHeader(
                                title = stringResource(R.string.tools_budget_history_graph),
                                metric = "${periods.size}",
                            )
                            InfoCallout(
                                text = stringResource(R.string.tools_filters_hint) + " " +
                                    stringResource(R.string.tools_budget_history_graph),
                            )
                            if (periods.size >= 2) {
                                BudgetHistoryGraph(periods.sortedBy { it.startDate.time })
                            } else {
                                Text(stringResource(R.string.tools_budget_history_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    items(periods, key = { it.id }) { period ->
                        PastPeriodCard(
                            period = period,
                            currency = ExtendCurrency.getInstance(period.currencyCode),
                            onClick = {
                                archivesViewModel.selectPeriod(period.id)
                                appViewModel.openSheet(PathState(PERIOD_DETAIL_SHEET))
                            },
                            onDelete = { periodToDelete = period },
                            onDuplicate = {
                                val extras = ToolsStore.budgetExtras(context)
                                val name = duplicateBudgetName(
                                    period.startDate.toLocalDate().toString()
                                )
                                val copy = ArchivedBudgetCopy(
                                    name = name,
                                    amount = period.budget,
                                    startEpochDay = period.startDate.toLocalDate().toEpochDay(),
                                    finishEpochDay = period.finishDate.toLocalDate().toEpochDay(),
                                    spent = period.totalSpent,
                                )
                                ToolsStore.setBudgetExtras(context, extras.copy(
                                    archivedBudgetCopies = extras.archivedBudgetCopies + copy,
                                ))
                                appViewModel.showSnackbar(name)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PastPeriodCard(
    period: BudgetPeriod,
    currency: ExtendCurrency,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit = {},
) {
    val context = LocalContext.current

    val restBudget = period.budget - period.totalSpent
    val masked = com.danilkinkin.buckwheat.util.NumberDisplayConfig.maskAmounts
    val restPercent = if (period.budget > BigDecimal.ZERO) {
        restBudget.multiply(BigDecimal(100)).divide(period.budget, 0, RoundingMode.HALF_UP)
    } else {
        BigDecimal.ZERO
    }
    val level = budgetLevel(period.totalSpent, period.budget)
    val totalDays = daysLeftInclusive(period.startDate.toLocalDate(), period.finishDate.toLocalDate())
        .coerceAtLeast(1)
    val indicatorColor = when {
        restPercent < BigDecimal.ZERO -> MaterialTheme.colorScheme.error
        restPercent < BigDecimal(20) -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.past_periods_date_range,
                        prettyDate(period.startDate, showTime = false, forceShowDate = true),
                        prettyDate(period.finishDate, showTime = false, forceShowDate = true),
                    ),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDuplicate) {
                    Text(stringResource(R.string.tools_duplicate_budget))
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete_forever),
                        contentDescription = stringResource(R.string.history_actions_delete),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (period.paused) {
                BudgetStatusBadge(
                    text = stringResource(R.string.budget_paused_badge),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            } else if (!masked) {
                BudgetLevelBadge(level)
            }
            Spacer(Modifier.height(8.dp))
            if (period.isImported) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.past_periods_imported),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = numberFormat(context, period.totalSpent, currency = currency),
                        style = MaterialTheme.typography.titleMedium,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.whole_budget),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        )
                        Text(
                            text = numberFormat(context, period.budget, currency = currency),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = stringResource(R.string.spent_budget),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        )
                        Text(
                            text = numberFormat(context, period.totalSpent, currency = currency),
                            style = MaterialTheme.typography.bodyLarge,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false,
                        )
                    }
                }
                if (!masked && period.budget.signum() > 0) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { period.totalSpent.divide(period.budget, 4, RoundingMode.HALF_UP)
                            .toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = indicatorColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (restBudget.signum() >= 0) {
                            stringResource(R.string.past_budget_spent_percent, 100 - restPercent.toInt())
                        } else {
                            stringResource(R.string.over_budget_amount, numberFormat(context, -restBudget, currency = currency))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = indicatorColor,
                    )
                }
                if (period.budget > BigDecimal.ZERO) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(
                            R.string.recommended_daily_spend,
                            numberFormat(
                                context,
                                recommendedDailySpend(period.budget, totalDays),
                                currency = currency,
                            ),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
                budgetScopeLabel(period.periodType, period.accountIds)?.let { label ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
            }
        }
    }
}

@Composable
private fun BudgetHistoryGraph(periods: List<BudgetPeriod>) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    Surface(shape = featureCardShape, color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.past_periods_legend_spent), color = primary, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.past_periods_legend_budget), color = tertiary, style = MaterialTheme.typography.labelSmall)
            }
            Canvas(Modifier.fillMaxWidth().height(140.dp).padding(top = 8.dp)) {
                val max = periods.maxOf {
                    maxOf(it.budget.toFloat(), it.totalSpent.toFloat(), 1f)
                }
                val stepX = if (periods.size > 1) size.width / (periods.size - 1) else size.width
                fun x(i: Int) = i * stepX
                fun y(v: Float) = size.height - (v / max) * (size.height - 8f) - 4f
                val budgetPath = Path()
                val spentPath = Path()
                periods.forEachIndexed { i, p ->
                    val bx = x(i); val by = y(p.budget.toFloat())
                    val sx = x(i); val sy = y(p.totalSpent.toFloat())
                    if (i == 0) { budgetPath.moveTo(bx, by); spentPath.moveTo(sx, sy) }
                    else { budgetPath.lineTo(bx, by); spentPath.lineTo(sx, sy) }
                }
                drawPath(budgetPath, tertiary, style = Stroke(width = 3f, cap = StrokeCap.Round))
                drawPath(spentPath, primary, style = Stroke(width = 4f, cap = StrokeCap.Round))
                periods.forEachIndexed { i, p ->
                    drawCircle(tertiary, radius = 4f, center = Offset(x(i), y(p.budget.toFloat())))
                    drawCircle(primary, radius = 5f, center = Offset(x(i), y(p.totalSpent.toFloat())))
                }
            }
        }
    }
}

@Preview
@Composable
private fun PreviewPastPeriods() {
    BuckwheatTheme {
        PastPeriodsSheet()
    }
}
