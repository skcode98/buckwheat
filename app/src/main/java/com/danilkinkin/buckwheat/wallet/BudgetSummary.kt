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
import com.danilkinkin.buckwheat.analytics.BudgetPausedBanner
import com.danilkinkin.buckwheat.analytics.RestAndSpentBudgetCard
import com.danilkinkin.buckwheat.analytics.WholeBudgetCard
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.budget.BudgetLevel
import com.danilkinkin.buckwheat.data.budget.budgetLevel
import com.danilkinkin.buckwheat.data.budget.isBudgetPaused
import java.math.BigDecimal
import java.util.*

@Composable
fun BudgetSummary(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    onEdit: () -> Unit = {},
    onReapply: () -> Unit = onEdit,
    onForecast: () -> Unit = {},
) {
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val wholeBudget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val spent by spendsViewModel.periodSpent.collectAsStateWithLifecycle()
    val startPeriodDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val budgetCurrency by spendsViewModel.budgetCurrency.collectAsStateWithLifecycle()
    val budgetScope by spendsViewModel.budgetScope.collectAsStateWithLifecycle()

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

        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            WholeBudgetCard(
                modifier = Modifier.weight(1f),
                bigVariant = false,
                budget = wholeBudget,
                currency = currency,
                startDate = startPeriodDate ?: Date(),
                finishDate = finishPeriodDate,
                level = level,
                paused = paused,
            )
            DaysLeftCard(
                startDate = startPeriodDate ?: Date(),
                finishDate = finishPeriodDate,
            )
        }
        val start = startPeriodDate
        val finish = finishPeriodDate
        if (!paused && start != null && finish != null) {
            forecastEndOfPeriodSpend(wholeBudget, spent, start, finish, Date())?.let { forecast ->
                Spacer(modifier = Modifier.height(16.dp))
                Surface(onClick = onForecast, shape = featureCardShape,
                    color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(R.drawable.ic_equalizer), null, tint = MaterialTheme.colorScheme.primary)
                        val date = prettyDate(finish, pattern = "dd MMM")
                        val prediction = if (NumberDisplayConfig.maskAmounts) {
                            stringResource(R.string.forecast_date, date)
                        } else {
                            stringResource(R.string.forecast_projected,
                                forecast.projectedPercent.setScale(0, java.math.RoundingMode.HALF_UP).toInt(),
                                numberFormat(LocalContext.current, forecast.projectedTotal, currency), date)
                        }
                        Text(prediction, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Icon(painterResource(R.drawable.ic_arrow_right), null)
                    }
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
