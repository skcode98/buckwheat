package com.danilkinkin.buckwheat.analytics.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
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
    val result = remember(transactions, archivedTransactions, startDate, finishDate, accounts, balances) {
        computeFinancialHealth(transactions, archivedTransactions, startDate, finishDate, accounts, balances)
    }
    Surface(shape = featureCardShape, color = MaterialTheme.colorScheme.surfaceContainer) {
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
                    Text(
                        when (pillar.pillar) {
                            HealthPillar.RUNWAY -> stringResource(R.string.financial_health_pillar_runway)
                            HealthPillar.SAVINGS_RATE -> stringResource(R.string.financial_health_pillar_savings)
                            HealthPillar.DEBT_TO_ASSET -> stringResource(R.string.financial_health_pillar_debt)
                            HealthPillar.CASH_FLOW_CONSISTENCY -> stringResource(R.string.financial_health_pillar_cashflow)
                            HealthPillar.INVESTMENT_RATIO -> stringResource(R.string.financial_health_pillar_investment)
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        pillar.score?.let { "${it.toInt()}" } ?: stringResource(R.string.financial_health_paused),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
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
    val start = (startDate ?: Date(finishDate.time - 30L * 24 * 3600 * 1000)).toLocal()
    val end = finishDate.toLocal()
    val elapsedDays = max(ChronoUnit.DAYS.between(start, end) + 1, 1)
    val inRange = transactions.filter {
            !it.isBudgetMarker && it.status != com.danilkinkin.buckwheat.data.entities.TransactionStatus.PENDING && it.status != com.danilkinkin.buckwheat.data.entities.TransactionStatus.VOIDED
        }.filter { val d = it.date.toLocal(); !d.isBefore(start) && !d.isAfter(end) }
    val income = inRange.filter { it.type == TransactionType.INCOME }.sumOf { it.value.toDouble() }
    val expense = inRange.filter { it.type == TransactionType.SPENT }.sumOf { it.value.toDouble() }
    val accountMoney = balances.values.sumOf { it.toDouble() }
    val runway = HealthMetricCalculator.runwayMonths(accountMoney, expense, elapsedDays, inRange.count { it.type == TransactionType.SPENT || it.type == TransactionType.INCOME })
    val savings = HealthMetricCalculator.savingsRatePercent(income, expense, inRange.count { it.type == TransactionType.SPENT || it.type == TransactionType.INCOME })
    val debtRatio = HealthMetricCalculator.debtToAssetRatio(null, null) // P2 data not wired yet
    val periods = buildCashflowPeriods(inRange, start, end)
    val cashflow = HealthMetricCalculator.cashFlowConsistencyPercent(periods, end)
    val hasInvestment = false
    val invested = inRange.filter { it.type == TransactionType.TRANSFER }.sumOf { it.value.toDouble() } // placeholder unused when no investment account
    val investment = HealthMetricCalculator.investmentRatioPercent(invested, income, hasInvestment)
    return FinancialHealthCalculator.calculate(
        HealthMetrics(runway, savings, debtRatio, cashflow, investment)
    )
}

private fun buildCashflowPeriods(transactions: List<Transaction>, start: LocalDate, end: LocalDate): List<CashFlowPeriod> {
    val months = mutableListOf<CashFlowPeriod>()
    var cursor = LocalDate.of(start.year, start.month, 1)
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
