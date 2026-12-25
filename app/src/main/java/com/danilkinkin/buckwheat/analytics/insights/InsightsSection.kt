package com.danilkinkin.buckwheat.analytics.insights

import androidx.compose.foundation.layout.Arrangement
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
                Row(verticalAlignment = Alignment.Top) {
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
                        modifier = Modifier.size(24.dp),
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
private fun insightColor(severity: InsightSeverity) = when (severity) {
    InsightSeverity.ALERT -> MaterialTheme.colorScheme.error
    InsightSeverity.WARNING -> MaterialTheme.colorScheme.tertiary
    InsightSeverity.GOOD -> MaterialTheme.colorScheme.primary
}
