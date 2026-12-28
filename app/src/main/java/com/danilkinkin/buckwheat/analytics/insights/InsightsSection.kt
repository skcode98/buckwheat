package com.danilkinkin.buckwheat.analytics.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.emptyStateIconGradient
import com.danilkinkin.buckwheat.ui.featureCardShape

// The offline insights card for the analytics sheet: rules-based findings with a
// dismiss action per row. Dismissals are remembered for the period only.
@Composable
fun InsightsSection(inputs: InsightInputs?, modifier: Modifier = Modifier) {
    val currentInputs = inputs ?: return
    val insights = remember(currentInputs) { InsightRules.evaluate(currentInputs) }
    if (insights.isEmpty()) {
        EmptyState(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            icon = painterResource(R.drawable.ic_equalizer),
            iconBackground = emptyStateIconGradient(),
            description = stringResource(R.string.insights_empty),
        )
        return
    }
    val period = currentInputs.periodStart.toString()
    val context = LocalContext.current
    val dismissals = remember(context) { InsightDismissals(context.applicationContext) }
    var revision by remember { mutableIntStateOf(0) }
    val dismissed = remember(period, revision) { dismissals.dismissed(period) }
    val visible = insights.filter { it.id !in dismissed }
    val dismissedInsights = insights.filter { it.id in dismissed }
    var showDismissed by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.insights_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            visible.forEach { insight ->
                val text = insightText(insight)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    InsightGlyph(insight)
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = text.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = insightColor(insight.severity),
                        )
                        text.detail?.let { detail ->
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            dismissals.dismiss(insight.id)
                            revision++
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.insight_dismiss),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            if (dismissedInsights.isNotEmpty()) {
                TextButton(onClick = { showDismissed = !showDismissed }) {
                    Text(
                        text = if (showDismissed) {
                            stringResource(R.string.insight_hide_dismissed)
                        } else {
                            stringResource(R.string.insight_show_dismissed, dismissedInsights.size)
                        },
                    )
                }
                if (showDismissed) {
                    dismissedInsights.forEach { insight ->
                        val text = insightText(insight)
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = text.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                text.detail?.let { detail ->
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    dismissals.restore(insight.id)
                                    revision++
                                },
                            ) {
                                Text(stringResource(R.string.insight_restore))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightGlyph(insight: Insight) {
    val color = insightColor(insight.severity)
    val track = MaterialTheme.colorScheme.outlineVariant
    val pair = when (val fact = insight.fact) {
        is InsightFact.LargeTransaction -> fact.usual to fact.amount
        is InsightFact.CategorySpike -> fact.usual to fact.spent
        is InsightFact.SubscriptionPriceChange -> fact.expected to fact.actual
        is InsightFact.SavingsRate -> fact.saved to fact.income
        is InsightFact.BudgetOver -> fact.limit to fact.spent
        is InsightFact.BudgetPace -> fact.limit to fact.projected
        else -> null
    }
    if (pair == null || pair.second.signum() <= 0 || NumberDisplayConfig.maskAmounts) {
        val icon = when (insight.fact) {
            is InsightFact.BudgetsOnTrack -> R.drawable.ic_apply
            is InsightFact.BillsDue -> R.drawable.ic_calendar
            else -> R.drawable.ic_equalizer
        }
        Icon(painterResource(icon), null, Modifier.size(32.dp), tint = color)
    } else {
        val fraction = pair.first.divide(pair.second, 4, java.math.RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
        Canvas(Modifier.size(32.dp).padding(3.dp)) {
            val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            drawArc(track, -90f, 360f, false, style = stroke)
            drawArc(color, -90f, 360f * fraction, false, style = stroke)
        }
    }
}

@Composable
private fun insightColor(severity: InsightSeverity) = when (severity) {
    InsightSeverity.ALERT -> MaterialTheme.colorScheme.error
    InsightSeverity.WARNING -> MaterialTheme.colorScheme.tertiary
    InsightSeverity.GOOD -> MaterialTheme.colorScheme.primary
}
