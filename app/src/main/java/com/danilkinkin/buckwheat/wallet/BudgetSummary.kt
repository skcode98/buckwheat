package com.danilkinkin.buckwheat.wallet

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.R
import androidx.compose.ui.Alignment
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.util.prettyDate
import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.analytics.BudgetPausedBanner
import com.danilkinkin.buckwheat.analytics.RestAndSpentBudgetCard
import com.danilkinkin.buckwheat.analytics.WholeBudgetCard
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.BudgetLevel
import com.danilkinkin.buckwheat.data.budget.budgetLevel
import com.danilkinkin.buckwheat.data.budget.isBudgetPaused
import com.danilkinkin.buckwheat.editor.category.categoryDisplayName
import com.danilkinkin.buckwheat.prediction.rememberSpendingPredictionEnabled
import com.danilkinkin.buckwheat.settings.CATEGORY_CAPS_SHEET
import com.danilkinkin.buckwheat.settings.CategoryCapsViewModel
import com.danilkinkin.buckwheat.tools.LimitStatus
import com.danilkinkin.buckwheat.tools.budgetCategoryTotals
import com.danilkinkin.buckwheat.tools.priorityBudgetLimitRows
import com.danilkinkin.buckwheat.tools.resolveBudgetCategoryRows
import java.math.BigDecimal
import java.util.*

@Composable
fun BudgetSummary(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    onEdit: () -> Unit = {},
    onReapply: () -> Unit = onEdit,
    onForecast: () -> Unit = {},
    onPrediction: () -> Unit = {},
) {
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val wholeBudget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val spent by spendsViewModel.periodSpent.collectAsStateWithLifecycle()
    val startPeriodDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val budgetCurrency by spendsViewModel.budgetCurrency.collectAsStateWithLifecycle()
    val budgetScope by spendsViewModel.budgetScope.collectAsStateWithLifecycle()
    val predictionEnabled = rememberSpendingPredictionEnabled()
    val context = LocalContext.current
    val appViewModel: AppViewModel = hiltViewModel()
    val capsViewModel: CategoryCapsViewModel = hiltViewModel()
    val periodLimits by capsViewModel.periodLimits.collectAsStateWithLifecycle()
    val categorySpends by capsViewModel.categorySpends.collectAsStateWithLifecycle()
    val limitRows = remember(periodLimits, wholeBudget, categorySpends) {
        resolveBudgetCategoryRows(periodLimits, wholeBudget, categorySpends)
    }
    val limitTotals = remember(limitRows) { budgetCategoryTotals(limitRows) }
    val topLimitRows = remember(limitRows) { priorityBudgetLimitRows(limitRows, 3) }

    val paused = isBudgetPaused(budgetCurrency, currency.value)
    val level = if (wholeBudget > BigDecimal.ZERO) budgetLevel(spent, wholeBudget) else BudgetLevel.OK

    Column(Modifier.padding(start = 16.dp, top = 0.dp, end = 16.dp, bottom = 16.dp)) {
        if (paused) {
            BudgetPausedBanner(
                budgetCurrency = budgetCurrency,
                currentCurrency = currency.value.orEmpty(),
                onReapply = onReapply,
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
        RestAndSpentBudgetCard(
            modifier = Modifier,
            bigVariant = true
        )
        Spacer(modifier = Modifier.height(16.dp))

        val configuration = androidx.compose.ui.platform.LocalConfiguration.current
        val stacked = configuration.screenWidthDp < 360 * configuration.fontScale
        val budgetCard: @Composable (Modifier) -> Unit = { modifier ->
            WholeBudgetCard(
                modifier = modifier,
                bigVariant = false,
                budget = wholeBudget,
                currency = currency,
                startDate = startPeriodDate ?: Date(),
                finishDate = finishPeriodDate,
                level = level,
                paused = paused,
            )
        }
        if (stacked) {
            budgetCard(Modifier.fillMaxWidth())
            if (finishPeriodDate != null) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(120.dp), contentAlignment = Alignment.Center) {
                    DaysLeftCard(startDate = startPeriodDate ?: Date(), finishDate = finishPeriodDate)
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                budgetCard(Modifier.weight(1f))
                DaysLeftCard(startDate = startPeriodDate ?: Date(), finishDate = finishPeriodDate)
            }
        }
        if (limitRows.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                onClick = { appViewModel.openSheet(PathState(CATEGORY_CAPS_SHEET)) },
                shape = featureCardShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.tools_budget_limits_card_title),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                R.string.tools_budget_limits_summary_value,
                                numberFormat(context, limitTotals.second, currency, exact = true).trim(),
                                numberFormat(context, limitTotals.first, currency, exact = true).trim(),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    topLimitRows.forEach { row ->
                        val tone = when (row.status) {
                            LimitStatus.OVER -> MaterialTheme.colorScheme.error
                            LimitStatus.NEAR -> MaterialTheme.colorScheme.tertiary
                            LimitStatus.OK -> MaterialTheme.colorScheme.primary
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = categoryDisplayName(row.category),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.tools_budget_limits_summary_value,
                                        numberFormat(context, row.spent, currency, exact = true).trim(),
                                        numberFormat(context, row.limit, currency, exact = true).trim(),
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tone,
                                    maxLines = 1,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (row.percent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(5.dp),
                                color = tone,
                                trackColor = tone.copy(alpha = 0.16f),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (limitRows.size > topLimitRows.size) {
                                stringResource(R.string.tools_budget_limits_manage_all, limitRows.size)
                            } else {
                                stringResource(R.string.tools_budget_limits_manage)
                            },
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_right),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        if (!paused && wholeBudget.signum() > 0 && spent.signum() > 0 && finishPeriodDate != null) {
            rememberBudgetPrediction(spendsViewModel)?.let { forecast ->
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    onClick = onForecast,
                    shape = featureCardShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_equalizer),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        val date = prettyDate(forecast.cutoff.toDate(), pattern = "dd MMM")
                        val percent = forecast.total
                            .movePointRight(2)
                            .divide(wholeBudget, 0, java.math.RoundingMode.HALF_UP)
                            .toInt()
                        val overPace = forecast.total > wholeBudget
                        val prediction = if (NumberDisplayConfig.maskAmounts) {
                            stringResource(R.string.forecast_date, date)
                        } else {
                            stringResource(
                                R.string.forecast_projected,
                                percent,
                                numberFormat(LocalContext.current, forecast.total, currency, exact = true),
                                date,
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.forecast_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(prediction, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = stringResource(
                                    if (overPace) R.string.budget_over_pace else R.string.budget_on_track,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (overPace) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                        Icon(painterResource(R.drawable.ic_arrow_right), contentDescription = null)
                    }
                }
            }
        }
        if (predictionEnabled) {
            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                onClick = onPrediction,
                shape = featureCardShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(36.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_bill_analytics),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.prediction_entry_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(R.string.prediction_entry_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(painterResource(R.drawable.ic_arrow_right), null)
                }
            }
        }
        budgetScopeLabel(budgetScope.periodType, budgetScope.accountIds)?.let { label ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        EditButton(onClick = { onEdit() })
    }
}
