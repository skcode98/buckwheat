package com.danilkinkin.buckwheat.wallet

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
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
) {
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val wholeBudget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val spent by spendsViewModel.periodSpent.collectAsStateWithLifecycle()
    val startPeriodDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()
    val budgetCurrency by spendsViewModel.budgetCurrency.collectAsStateWithLifecycle()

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
        forecastEndOfPeriodSpend(
            budget = wholeBudget,
            spent = spent,
            startDate = startPeriodDate ?: Date(),
            finishDate = finishPeriodDate ?: Date(),
            today = Date(),
        )?.let { forecast ->
            Spacer(modifier = Modifier.height(16.dp))
            SpendForecastCard(
                forecast = forecast,
                currency = currency,
                finishDate = finishPeriodDate ?: Date(),
            )
        }
        EditButton(onClick = { onEdit() })
    }
}

@Composable
private fun BudgetPausedBanner(
    budgetCurrency: String,
    currentCurrency: String,
    onReapply: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.budget_paused_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.budget_paused_description,
                    budgetCurrency,
                    currentCurrency.ifBlank { "-" },
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = onReapply) {
                Text(stringResource(R.string.budget_reapply, budgetCurrency))
            }
        }
    }
}
