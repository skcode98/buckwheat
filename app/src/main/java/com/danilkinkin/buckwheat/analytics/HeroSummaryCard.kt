package com.danilkinkin.buckwheat.analytics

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.AnimatedNumber
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.colorExpense
import com.danilkinkin.buckwheat.ui.colorIncome
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.ui.tabularFigures
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Date

/** One day of the hero strip: the total spent on [date]. */
data class DailySpendBar(
    val date: LocalDate,
    val amount: BigDecimal,
)

/**
 * Groups spends into one bar per day of [start]..[end] (inclusive), oldest first.
 * Days without spending stay as zero bars so the strip keeps the period's shape, and a range
 * longer than [maxDays] keeps only its most recent days. Pure so it is unit-testable.
 */
fun dailySpendBars(
    spends: List<Transaction>,
    start: LocalDate,
    end: LocalDate,
    maxDays: Int = 31,
): List<DailySpendBar> {
    if (maxDays <= 0 || end.isBefore(start)) return emptyList()

    val totals = spends
        .filter { it.type == TransactionType.SPENT }
        .groupBy { it.date.toLocalDate() }
        .mapValues { (_, rows) ->
            rows.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
        }

    val span = ChronoUnit.DAYS.between(start, end).toInt() + 1
    val firstDay = if (span > maxDays) end.minusDays((maxDays - 1).toLong()) else start

    return (0 until minOf(span, maxDays)).map { offset ->
        val day = firstDay.plusDays(offset.toLong())
        DailySpendBar(date = day, amount = totals[day] ?: BigDecimal.ZERO)
    }
}

/**
 * Gradient summary card at the top of Analytics: animated spent total, income / per-day /
 * count pills and a mini daily bar strip built from the period's spends.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroSummaryCard(
    modifier: Modifier = Modifier,
    spent: BigDecimal,
    income: BigDecimal,
    perDay: BigDecimal,
    count: Int,
    currency: ExtendCurrency,
    dailyBars: List<DailySpendBar>,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val contentColor = scheme.onPrimaryContainer
    val gradient = Brush.linearGradient(
        colors = listOf(scheme.primaryContainer, scheme.tertiaryContainer),
    )
    val maxBar = dailyBars.maxOfOrNull { it.amount } ?: BigDecimal.ZERO

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(featureCardShape)
            .background(gradient)
            .padding(20.dp),
    ) {
        Text(
            text = stringResource(R.string.spent_budget),
            style = MaterialTheme.typography.labelLarge,
            color = contentColor.copy(alpha = 0.72f),
        )
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            AnimatedNumber(
                value = numberFormat(context, spent, currency = currency),
                style = MaterialTheme.typography.headlineLarge.tabularFigures,
            )
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HeroPill(
                text = stringResource(
                    R.string.hero_income,
                    numberFormat(context, income, currency = currency),
                ),
                contentColor = colorIncome,
            )
            HeroPill(
                text = stringResource(
                    R.string.per_day,
                    numberFormat(context, perDay, currency = currency),
                ),
                contentColor = colorExpense,
            )
            HeroPill(
                text = pluralStringResource(R.plurals.hero_spends_count, count, count),
                contentColor = contentColor,
            )
        }
        if (dailyBars.isNotEmpty() && maxBar > BigDecimal.ZERO) {
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                dailyBars.forEach { bar ->
                    val fraction = bar.amount
                        .divide(maxBar, 4, RoundingMode.HALF_UP)
                        .toFloat()
                        .coerceIn(0.06f, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(fraction)
                            .background(
                                color = contentColor.copy(alpha = 0.25f + 0.5f * fraction),
                                shape = RoundedCornerShape(2.dp),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroPill(
    text: String,
    contentColor: Color,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Preview
@Composable
private fun PreviewHeroSummaryCard() {
    BuckwheatTheme {
        HeroSummaryCard(
            spent = BigDecimal("1234.50"),
            income = BigDecimal("3000"),
            perDay = BigDecimal("61.73"),
            count = 20,
            currency = ExtendCurrency.none(),
            dailyBars = dailySpendBars(
                spends = listOf(
                    Transaction(TransactionType.SPENT, BigDecimal("120"), Date()),
                    Transaction(TransactionType.SPENT, BigDecimal("80"), Date()),
                ),
                start = LocalDate.now().minusDays(20),
                end = LocalDate.now(),
            ),
        )
    }
}
