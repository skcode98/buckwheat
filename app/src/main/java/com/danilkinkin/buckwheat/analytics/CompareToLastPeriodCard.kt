package com.danilkinkin.buckwheat.analytics

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.colorBad
import com.danilkinkin.buckwheat.ui.colorGood
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.util.combineColors
import com.danilkinkin.buckwheat.util.countDays
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.roundToDay
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Date

data class PeriodComparison(
    val currentSpent: BigDecimal,
    val previousSpent: BigDecimal,
) {
    val delta: BigDecimal
        get() = currentSpent - previousSpent

    // Percentage change vs the previous period, or null when there is nothing to compare against.
    val percentChange: BigDecimal?
        get() = if (previousSpent.signum() == 0) {
            null
        } else {
            (currentSpent - previousSpent).multiply(BigDecimal(100))
                .divide(previousSpent, 2, RoundingMode.HALF_EVEN)
        }
}

// The day a period actually ended: its early-finish date when the user finished it ahead of
// schedule, otherwise the scheduled finish. The scheduled finish is stored at end-of-day, so
// comparing raw timestamps would drop a period finished early the same day the next one starts
// (its scheduled finish can even lie after the new start). Day-granularity on the effective end
// keeps such contiguous/restarted periods comparable.
fun effectiveFinishDate(period: BudgetPeriod): Date = period.actualFinishDate ?: period.finishDate

// The completed period immediately before the current one, so a comparison is never against
// all-time history or an unrelated period. When the current length (and type, if known) is
// supplied, periods of the same length/type are preferred; otherwise the nearest finished
// period wins. CSV-imported month buckets are excluded (mirrors
// SpendsTrendCard.previousPeriodBefore), so callers never compare against archive artifacts.
fun findPreviousPeriod(
    periods: List<BudgetPeriod>,
    currentStart: Date,
    currentFinish: Date? = null,
    currentType: String? = null,
): BudgetPeriod? {
    val startDay = roundToDay(currentStart).toLocalDate()
    val candidates = periods.filter {
        !it.isImported &&
            !effectiveFinishDate(it).toLocalDate().isAfter(startDay)
    }
    if (candidates.isEmpty()) return null
    val currentDays = currentFinish?.let { countDays(it, currentStart).coerceAtLeast(1) }
    val comparable = candidates.filter { period ->
        (currentType == null || period.periodType == currentType) &&
            (currentDays == null ||
                countDays(effectiveFinishDate(period), period.startDate) == currentDays)
    }
    return (comparable.ifEmpty { candidates }).maxByOrNull { effectiveFinishDate(it) }
}

// Sum of the previous period's spends that happened within the same number of elapsed days as
// the current period has progressed, so early in a period the card doesn't look like a huge
// improvement just because the full previous period hasn't been spent yet.
fun previousSpentAtSameElapsedDays(
    archivedTransactions: List<ArchivedTransaction>,
    periodId: Int,
    previousStart: Date,
    elapsedDays: Int,
    accountIds: String = "",
    defaultAccountId: Long? = null,
): BigDecimal {
    val elapsed = elapsedDays.coerceAtLeast(1)
    val first = previousStart.toLocalDate()
    val cutoff = first.plusDays((elapsed - 1).toLong())
    val scope = parseAccountIds(accountIds)

    return archivedTransactions
        .filter {
            it.periodId == periodId &&
                it.type == TransactionType.SPENT &&
                !it.isBudgetMarker && it.date.toLocalDate() in first..cutoff &&
                isAccountInBudgetScope(it.accountId, scope, defaultAccountId)
        }
        .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
}

// Previous-period spend for the card. The stored period total comes first: it is the
// same number the trend card compares against, so the two analytics cards never
// disagree (-73% next to a 0 previous period). Archive rows are only a fallback when
// the stored total was never recorded (legacy periods): first the like-for-like
// elapsed-days sum, then the whole period.
fun previousSpentForPeriod(
    archivedTransactions: List<ArchivedTransaction>,
    previousPeriod: BudgetPeriod,
    elapsedDays: Int,
    defaultAccountId: Long? = null,
): BigDecimal {
    if (previousPeriod.totalSpent.signum() > 0) return previousPeriod.totalSpent
    val fromArchive = previousSpentAtSameElapsedDays(
        archivedTransactions = archivedTransactions,
        periodId = previousPeriod.id,
        previousStart = previousPeriod.startDate,
        elapsedDays = elapsedDays,
        accountIds = previousPeriod.accountIds,
        defaultAccountId = defaultAccountId,
    )
    if (fromArchive.signum() > 0) return fromArchive
    val scope = parseAccountIds(previousPeriod.accountIds)
    return archivedTransactions
        .filter {
            it.periodId == previousPeriod.id &&
                !it.isBudgetMarker &&
                it.type == TransactionType.SPENT &&
                isAccountInBudgetScope(it.accountId, scope, defaultAccountId)
        }
        .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
}

fun formatPercent(value: BigDecimal): String {
    val scaled = value
        .setScale(1, java.math.RoundingMode.HALF_EVEN)
        .stripTrailingZeros()
    val sign = if (scaled.signum() < 0) "-" else "+"
    return "$sign${scaled.abs().toPlainString()}%"
}

@Composable
fun CompareToLastPeriodCard(
    modifier: Modifier = Modifier,
    currentSpent: BigDecimal,
    archivedTransactions: List<ArchivedTransaction>,
    previousPeriod: BudgetPeriod?,
    elapsedDays: Int,
    currency: ExtendCurrency,
    defaultAccountId: Long? = null,
) {
    if (previousPeriod == null) return

    val context = LocalContext.current

    val previousSpent = remember(previousPeriod, archivedTransactions, elapsedDays, defaultAccountId) {
        previousSpentForPeriod(
            archivedTransactions = archivedTransactions,
            previousPeriod = previousPeriod,
            elapsedDays = elapsedDays,
            defaultAccountId = defaultAccountId,
        )
    }
    val comparison = remember(currentSpent, previousSpent) {
        PeriodComparison(currentSpent, previousSpent)
    }
    val deltaColor = when {
        comparison.delta.signum() > 0 -> colorBad
        comparison.delta.signum() < 0 -> colorGood
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val deltaText = remember(comparison.delta, currency) {
        val sign = if (comparison.delta.signum() < 0) "-" else "+"
        "$sign${numberFormat(context, comparison.delta.abs(), currency)}"
    }
    val percentText = remember(comparison.percentChange) {
        comparison.percentChange?.let { formatPercent(it) }
    }

    Card(
        modifier = modifier,
        shape = featureCardShape,
        colors = CardDefaults.cardColors(
            containerColor = combineColors(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.surfaceVariant,
                angle = 0.3f,
            ),
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.compare_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.compare_this_period),
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = numberFormat(context, comparison.currentSpent, currency),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(R.string.compare_previous_period),
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = numberFormat(context, comparison.previousSpent, currency),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            val combined = comparison.currentSpent + comparison.previousSpent
            if (combined.signum() > 0 && !com.danilkinkin.buckwheat.util.NumberDisplayConfig.maskAmounts) {
                val currentShare = comparison.currentSpent.divide(combined, 6, java.math.RoundingMode.HALF_UP)
                    .toFloat().coerceIn(0f, 1f)
                val currentColor = MaterialTheme.colorScheme.primary
                val previousColor = MaterialTheme.colorScheme.secondaryContainer
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                    val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                    drawRoundRect(previousColor, cornerRadius = radius)
                    drawRoundRect(currentColor, size = size.copy(width = size.width * currentShare), cornerRadius = radius)
                }
                Spacer(Modifier.height(8.dp))
            }
            Text(
                text = if (percentText == null) deltaText else "$deltaText  ($percentText)",
                style = MaterialTheme.typography.titleMedium,
                color = deltaColor,
            )
        }
    }
}

@Preview(name = "Comparison", widthDp = 360)
@Preview(name = "Comparison (Dark mode)", widthDp = 360, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun PreviewComparison() {
    BuckwheatTheme {
        CompareToLastPeriodCard(
            modifier = Modifier.fillMaxWidth(),
            currentSpent = BigDecimal(150),
            archivedTransactions = listOf(
                ArchivedTransaction(
                    periodId = 1,
                    type = TransactionType.SPENT,
                    value = BigDecimal(100),
                    date = Date(),
                    comment = "previous spend",
                ),
            ),
            previousPeriod = BudgetPeriod(
                budget = BigDecimal(500),
                startDate = Date(),
                finishDate = Date(),
                actualFinishDate = null,
                currencyCode = "USD",
                totalSpent = BigDecimal.ZERO,
            ).also { it.id = 1 },
            elapsedDays = 3,
            currency = ExtendCurrency.getInstance("USD"),
        )
    }
}
