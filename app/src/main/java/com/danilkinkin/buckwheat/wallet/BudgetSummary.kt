package com.danilkinkin.buckwheat.wallet

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.analytics.RestAndSpentBudgetCard
import com.danilkinkin.buckwheat.analytics.WholeBudgetCard
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.SpendsViewModel
import java.math.BigDecimal
import java.util.*

@Composable
fun BudgetSummary(
    spendsViewModel: SpendsViewModel = hiltViewModel(),
    onEdit: () -> Unit = {},
) {
    val currency by spendsViewModel.currency.collectAsStateWithLifecycle()
    val wholeBudget by spendsViewModel.budget.collectAsStateWithLifecycle()
    val spent by spendsViewModel.periodSpent.collectAsStateWithLifecycle()
    val startPeriodDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()

    Column(Modifier.padding(start = 16.dp, top = 0.dp, end = 16.dp, bottom = 16.dp)) {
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
