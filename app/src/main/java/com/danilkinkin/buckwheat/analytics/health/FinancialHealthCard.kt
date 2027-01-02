package com.danilkinkin.buckwheat.analytics.health

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.countsForStats
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.ui.featureCardShape
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date
import kotlin.math.max

@Composable
fun FinancialHealthCard(
    transactions: List<Transaction>,
    archivedTransactions: List<ArchivedTransaction>,
    startDate: Date?,
    finishDate: Date,
    accounts: List<Account>,
    balances: Map<Long, java.math.BigDecimal>,
) {
    var showDetails by remember { mutableStateOf(false) }
    val result = remember(transactions, archivedTransactions, startDate, finishDate, accounts, balances) {
        computeFinancialHealth(transactions, archivedTransactions, startDate, finishDate, accounts, balances)
    }
    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            confirmButton = {
                TextButton(onClick = { showDetails = false }) { Text(stringResource(R.string.cancel)) }
            },
            title = { Text(stringResource(R.string.financial_health_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    result.pillars.forEach { pillar ->
                        val label = pillarLabel(pillar.pillar)
                        val value = pillar.score?.let { "${it.toInt()} / 100" } ?: stringResource(R.string.financial_health_paused)
                        val explain = pillarExplain(pillar)
                        Text("$label: $value", style = MaterialTheme.typography.bodyMedium)
                        Text(explain, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(stringResource(R.string.financial_health_disclaimer), style = MaterialTheme.typography.bodySmall)
                }
            }
        )
    }
    Surface(
        shape = featureCardShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().clickable { showDetails = true },
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.financial_health_title), style = MaterialTheme.typography.titleMedium)
            val score = result.score
            if (score == null) {
                Text(stringResource(R.string.financial_health_insufficient_data), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text("${score.toInt()} / 100", style = MaterialTheme.typography.headlineMedium)
                LinearProgressIndicator(progress = { (score / 100.0).toFloat() }, modifier = Modifier.fillMaxWidth())
                Text(
                    when (result.band) {
                        HealthBand.VERY_BAD -> stringResource(R.string.financial_health_band_very_bad)
                        HealthBand.BAD -> stringResource(R.string.financial_health_band_bad)
                        HealthBand.NORMAL -> stringResource(R.string.financial_health_band_normal)
                        HealthBand.GOOD -> stringResource(R.string.financial_health_band_good)
                        HealthBand.VERY_GOOD -> stringResource(R.string.financial_health_band_very_good)
                        HealthBand.INSUFFICIENT_DATA -> stringResource(R.string.financial_health_insufficient_data)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (result.lowReliability && score != null) {
                Text(stringResource(R.string.financial_health_low_reliability), style = MaterialTheme.typography.bodySmall)
            }
            result.pillars.forEach { pillar ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(pillarLabel(pillar.pillar), style = MaterialTheme.typography.bodySmall)
                    Text(
                        pillar.score?.let { "${it.toInt()}" } ?: stringResource(R.string.financial_health_paused),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun pillarLabel(pillar: HealthPillar): String = when (pillar) {
    HealthPillar.RUNWAY -> stringResource(R.string.financial_health_pillar_runway)
    HealthPillar.SAVINGS_RATE -> stringResource(R.string.financial_health_pillar_savings)
    HealthPillar.DEBT_TO_ASSET -> stringResource(R.string.financial_health_pillar_debt)
    HealthPillar.CASH_FLOW_CONSISTENCY -> stringResource(R.string.financial_health_pillar_cashflow)
    HealthPillar.INVESTMENT_RATIO -> stringResource(R.string.financial_health_pillar_investment)
}

@Composable
private fun pillarExplain(pillar: HealthPillarResult): String {
    if (pillar.isPaused) {
        return when (pillar.pillar) {
            HealthPillar.RUNWAY -> stringResource(R.string.financial_health_runway_unlock)
            HealthPillar.SAVINGS_RATE -> stringResource(R.string.financial_health_savings_unlock)
            HealthPillar.DEBT_TO_ASSET -> stringResource(R.string.financial_health_debt_unlock)
            HealthPillar.CASH_FLOW_CONSISTENCY -> stringResource(R.string.financial_health_cashflow_unlock)
            HealthPillar.INVESTMENT_RATIO -> stringResource(R.string.financial_health_investment_unlock)
        }
    }
    val raw = pillar.rawValue
    return when (pillar.pillar) {
        HealthPillar.RUNWAY -> stringResource(R.string.financial_health_runway_formula, raw ?: 0.0)
        HealthPillar.SAVINGS_RATE -> stringResource(R.string.financial_health_savings_formula, raw ?: 0.0)
        HealthPillar.DEBT_TO_ASSET -> stringResource(R.string.financial_health_debt_formula, raw ?: 0.0)
        HealthPillar.CASH_FLOW_CONSISTENCY -> stringResource(R.string.financial_health_cashflow_formula, raw ?: 0.0)
        HealthPillar.INVESTMENT_RATIO -> stringResource(R.string.financial_health_investment_formula, raw ?: 0.0)
    }
}

private fun Date.toLocal(): LocalDate = toInstant().atZone(ZoneId.systemDefault()).toLocalDate()

fun computeFinancialHealth(
    transactions: List<Transaction>,
    archivedTransactions: List<ArchivedTransaction>,
    startDate: Date?,
    finishDate: Date,
    accounts: List<Account>,
    balances: Map<Long, java.math.BigDecimal>,
): HealthResult {
    val end = finishDate.toLocal()
    val start = (startDate ?: Date(finishDate.time - 90L * 24 * 3600 * 1000)).toLocal()
    val elapsedDays = max(ChronoUnit.DAYS.between(start, end) + 1, 1)
    val live = transactions.filter { !it.isBudgetMarker && it.status?.countsForStats != false }
        .map { it.date.toLocal() to it }
    val archived = archivedTransactions.filter { !it.isBudgetMarker && it.status?.countsForStats != false }
        .map { it.date.toLocal() to it.toTransaction() }
    val all = (live + archived).map { it.second }
    val inRange = all.filter { val d = it.date.toLocal(); !d.isBefore(start) && !d.isAfter(end) }
    val income = inRange.filter { it.type == TransactionType.INCOME }.sumOf { it.value.toDouble() }
    val expense = inRange.filter { it.type == TransactionType.SPENT }.sumOf { it.value.toDouble() }
    val accountMoney = balances.values.sumOf { it.toDouble() }
    val counted = inRange.count { it.type == TransactionType.SPENT || it.type == TransactionType.INCOME }
    val runway = HealthMetricCalculator.runwayMonths(accountMoney, expense, elapsedDays, counted)
    val savings = HealthMetricCalculator.savingsRatePercent(income, expense, counted)
    val debtRatio = HealthMetricCalculator.debtToAssetRatio(null, null) // P2 data not wired yet
    val periods = buildCashflowPeriods(all, end)
    val cashflow = HealthMetricCalculator.cashFlowConsistencyPercent(periods, end)
    val investment = HealthMetricCalculator.investmentRatioPercent(0.0, income, false)
    return FinancialHealthCalculator.calculate(HealthMetrics(runway, savings, debtRatio, cashflow, investment))
}

private fun buildCashflowPeriods(transactions: List<Transaction>, end: LocalDate): List<CashFlowPeriod> {
    val months = mutableListOf<CashFlowPeriod>()
    var cursor = LocalDate.of(end.year, end.month, 1).minusMonths(5)
    val last = LocalDate.of(end.year, end.month, 1)
    while (!cursor.isAfter(last)) {
        val monthEnd = cursor.withDayOfMonth(cursor.lengthOfMonth())
        val rows = transactions.filter { val d = it.date.toLocal(); !d.isBefore(cursor) && !d.isAfter(monthEnd) }
        months += CashFlowPeriod(
            start = cursor,
            end = monthEnd,
            income = rows.filter { it.type == TransactionType.INCOME }.sumOf { it.value.toDouble() },
            expense = rows.filter { it.type == TransactionType.SPENT }.sumOf { it.value.toDouble() },
        )
        cursor = cursor.plusMonths(1)
    }
    return months
}
