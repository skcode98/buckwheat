package com.danilkinkin.buckwheat.billbreakdown.ui

import android.app.DatePickerDialog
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.billbreakdown.BillAnalyticsData
import com.danilkinkin.buckwheat.billbreakdown.BillAnalyticsViewModel
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.Date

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
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.bill_analytics_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = null)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RangeChip(
                label = stringResource(R.string.bill_items_from),
                date = range.start,
                onPick = { picked -> viewModel.setRange(picked, range.end) },
            )
            RangeChip(
                label = stringResource(R.string.bill_items_to),
                date = range.end,
                onPick = { picked -> viewModel.setRange(range.start, picked) },
            )
            FilterChip(
                selected = verifiedOnly,
                onClick = { viewModel.setVerifiedOnly(!verifiedOnly) },
                label = { Text(stringResource(R.string.bill_items_verified_only)) },
            )
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider()

        if (data.isEmpty) {
            EmptyState(
                icon = painterResource(R.drawable.ic_receipt),
                description = stringResource(R.string.bill_analytics_empty),
                actionLabel = stringResource(R.string.bill_items_clear_filters),
                onAction = {
                    viewModel.setRange(Date(0), Date())
                    viewModel.setVerifiedOnly(false)
                },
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
            SummaryCard(data)

            if (data.categories.isNotEmpty()) {
                SectionTitle(stringResource(R.string.bill_analytics_categories))
                val max = data.categories.firstOrNull()?.total ?: BigDecimal.ZERO
                data.categories.forEach { row ->
                    LabeledAmountRow(
                        label = row.category.ifEmpty { stringResource(R.string.bill_analytics_uncategorized) },
                        caption = stringResource(R.string.bill_analytics_count, row.itemCount),
                        amount = row.total,
                    )
                    ShareBar(fractionOf(row.total, max))
                }
            }

            if (data.frequent.isNotEmpty()) {
                SectionTitle(stringResource(R.string.bill_analytics_frequent))
                data.frequent.forEach { row ->
                    LabeledAmountRow(
                        label = row.name,
                        caption = stringResource(R.string.bill_analytics_count, row.count),
                        amount = row.total,
                    )
                }
            }

            if (data.merchants.isNotEmpty()) {
                SectionTitle(stringResource(R.string.bill_analytics_merchants))
                data.merchants.forEach { row ->
                    LabeledAmountRow(
                        label = row.merchant.ifEmpty { stringResource(R.string.bill_analytics_no_merchant) },
                        caption = stringResource(R.string.bill_analytics_count, row.itemCount),
                        amount = row.total,
                    )
                }
            }

            if (data.months.isNotEmpty()) {
                SectionTitle(stringResource(R.string.bill_analytics_months))
                data.months.forEach { row ->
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
    Card(shape = RoundedCornerShape(20.dp)) {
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
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Caption(
                    label = stringResource(R.string.bill_analytics_items),
                    value = data.summary.itemCount.toString(),
                )
                Caption(
                    label = stringResource(R.string.bill_analytics_receipts),
                    value = data.summary.receiptCount.toString(),
                )
                Caption(
                    label = stringResource(R.string.bill_analytics_verified),
                    value = data.summary.verifiedCount.toString(),
                )
            }
        }
    }
}

@Composable
private fun Caption(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 4.dp),
    )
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
        Text(amount.money(), style = MaterialTheme.typography.bodyMedium)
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

@Composable
private fun RangeChip(label: String, date: Date, onPick: (Date) -> Unit) {
    val context = LocalContext.current
    TextButton(
        onClick = {
            val calendar = Calendar.getInstance().apply { time = date }
            DatePickerDialog(
                context,
                { _, year, month, day ->
                    val picked = Calendar.getInstance().apply {
                        clear()
                        set(year, month, day)
                    }
                    onPick(picked.time)
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH),
            ).show()
        },
    ) {
        Text(label)
    }
}

private fun fractionOf(value: BigDecimal, max: BigDecimal): Float {
    if (max <= BigDecimal.ZERO) return 0f
    return value.divide(max, 4, RoundingMode.HALF_UP).toFloat()
}

private fun BigDecimal.money(): String = setScale(2, RoundingMode.HALF_UP).toPlainString()
