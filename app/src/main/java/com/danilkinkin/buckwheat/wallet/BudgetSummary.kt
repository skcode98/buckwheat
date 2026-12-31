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
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.BudgetLevel
import com.danilkinkin.buckwheat.data.budget.budgetLevel
import com.danilkinkin.buckwheat.data.budget.isBudgetPaused
import com.danilkinkin.buckwheat.prediction.rememberSpendingPredictionEnabled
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
        if (!paused && wholeBudget.signum() > 0 && spent.signum() > 0 && finishPeriodDate != null) {
            rememberBudgetPrediction(spendsViewModel)?.let { forecast ->
                Spacer(modifier = Modifier.height(16.dp))
                Surface(onClick = onForecast, shape = featureCardShape,
                    color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(R.drawable.ic_equalizer), null, tint = MaterialTheme.colorScheme.primary)
                        val date = prettyDate(forecast.cutoff.toDate(), pattern = "dd MMM")
                        val prediction = if (NumberDisplayConfig.maskAmounts) {
                            stringResource(R.string.forecast_date, date)
                        } else {
                            stringResource(R.string.forecast_projected,
                                forecast.total.movePointRight(2).divide(wholeBudget, 0, java.math.RoundingMode.HALF_UP).toInt(),
                                numberFormat(LocalContext.current, forecast.total, currency, exact = true), date)
                        }
                        Text(prediction, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Icon(painterResource(R.drawable.ic_arrow_right), null)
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
