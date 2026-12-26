package com.danilkinkin.buckwheat.billbreakdown.ui

import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.billbreakdown.BillAnalyticsData
import com.danilkinkin.buckwheat.billbreakdown.BillAnalyticsViewModel
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SectionTitle
import java.math.BigDecimal
import java.math.RoundingMode

const val BILL_ANALYTICS_SHEET = "billItemAnalytics"

// Read-only analytics over saved bill items. It aggregates bill_items rows only
// and never reads or writes expense totals.
@Composable
fun BillAnalyticsSheet(
    onClose: () -> Unit,
    viewModel: BillAnalyticsViewModel = hiltViewModel(),
) {
    val data by viewModel.data.collectAsState()
    val range by viewModel.range.collectAsState()
    val verifiedOnly by viewModel.verifiedOnly.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = LocalBottomSheetScrollState.current.topPadding),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.bill_analytics_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.bill_close),
                )
            }
        }

        BillFilterRow {
            DateFilterChip(
                label = stringResource(R.string.bill_items_from),
                value = range.start,
                onPick = { picked -> viewModel.setRange(picked, range.end) },
                onClear = { viewModel.setRange(null, range.end) },
            )
            DateFilterChip(
                label = stringResource(R.string.bill_items_to),
                value = range.end,
                onPick = { picked -> viewModel.setRange(range.start, picked) },
                onClear = { viewModel.setRange(range.start, null) },
            )
            BillVerifiedFilterChip(
                selected = verifiedOnly,
                onToggle = { viewModel.setVerifiedOnly(!verifiedOnly) },
            )
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        val analytics = data
        if (analytics == null) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Column
        }
        if (analytics.isEmpty) {
            EmptyState(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                icon = painterResource(R.drawable.ic_receipt),
                description = stringResource(R.string.bill_analytics_empty),
                actionLabel = stringResource(R.string.bill_items_clear_filters),
                onAction = viewModel::clearFilters,
            )
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SummaryCard(analytics)

            if (analytics.categories.isNotEmpty()) {
                SectionTitle(
                    stringResource(R.string.bill_analytics_categories),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                val max = analytics.categories.firstOrNull()?.total ?: BigDecimal.ZERO
                analytics.categories.forEach { row ->
                    LabeledAmountRow(
                        label = row.category.ifEmpty { stringResource(R.string.bill_analytics_uncategorized) },
                        caption = stringResource(R.string.bill_analytics_count, row.itemCount),
                        amount = row.total,
                    )
                    ShareBar(fractionOf(row.total, max))
                }
            }

            if (analytics.frequent.isNotEmpty()) {
                SectionTitle(
                    stringResource(R.string.bill_analytics_frequent),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                analytics.frequent.forEach { row ->
                    LabeledAmountRow(
                        label = row.name,
                        caption = stringResource(R.string.bill_analytics_count, row.count),
                        amount = row.total,
                    )
                }
            }

            if (analytics.merchants.isNotEmpty()) {
                SectionTitle(
                    stringResource(R.string.bill_analytics_merchants),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                analytics.merchants.forEach { row ->
                    LabeledAmountRow(
                        label = row.merchant.ifEmpty { stringResource(R.string.bill_analytics_no_merchant) },
                        caption = stringResource(R.string.bill_analytics_count, row.itemCount),
                        amount = row.total,
                    )
                }
            }

            if (analytics.months.isNotEmpty()) {
                SectionTitle(
                    stringResource(R.string.bill_analytics_months),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                analytics.months.forEach { row ->
                    LabeledAmountRow(
                        label = row.yearMonth,
                        caption = stringResource(R.string.bill_analytics_count, row.itemCount),
                        amount = row.total,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SummaryCard(data: BillAnalyticsData) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(R.string.bill_analytics_total),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = data.summary.total.money(),
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Caption(
                    label = stringResource(R.string.bill_analytics_items),
                    value = data.summary.itemCount.toString(),
                    modifier = Modifier.weight(1f),
                )
                Caption(
                    label = stringResource(R.string.bill_analytics_receipts),
                    value = data.summary.receiptCount.toString(),
                    modifier = Modifier.weight(1f),
                )
                Caption(
                    label = stringResource(R.string.bill_analytics_verified),
                    value = data.summary.verifiedCount.toString(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun Caption(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LabeledAmountRow(label: String, caption: String, amount: BigDecimal) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(
                caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(amount.money(), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun ShareBar(fraction: Float) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(6.dp)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)),
        )
    }
}

private fun fractionOf(value: BigDecimal, max: BigDecimal): Float {
    if (max <= BigDecimal.ZERO) return 0f
    return value.divide(max, 4, RoundingMode.HALF_UP).toFloat()
}

private fun BigDecimal.money(): String =
    NumberDisplayConfig.displayAmount(setScale(2, RoundingMode.HALF_UP).toPlainString())
