package com.danilkinkin.buckwheat.billbreakdown.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.billbreakdown.util.BillReconciliation
import com.danilkinkin.buckwheat.billbreakdown.util.ReconciliationStatus
import java.math.BigDecimal

// Display-only: the parent expense amount is never adjusted from here.
@Composable
fun BillReconciliationBanner(reconciliation: BillReconciliation?, modifier: Modifier = Modifier) {
    val status = reconciliation?.status ?: ReconciliationStatus.EMPTY
    val container = when (status) {
        ReconciliationStatus.EMPTY -> MaterialTheme.colorScheme.surfaceVariant
        ReconciliationStatus.MATCHED -> MaterialTheme.colorScheme.primaryContainer
        ReconciliationStatus.MISMATCH -> MaterialTheme.colorScheme.errorContainer
    }
    val content = when (status) {
        ReconciliationStatus.EMPTY -> MaterialTheme.colorScheme.onSurfaceVariant
        ReconciliationStatus.MATCHED -> MaterialTheme.colorScheme.onPrimaryContainer
        ReconciliationStatus.MISMATCH -> MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(modifier = modifier.fillMaxWidth(), color = container, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(
                    when (status) {
                        ReconciliationStatus.EMPTY -> R.string.bill_reconciliation_empty
                        ReconciliationStatus.MATCHED -> R.string.bill_reconciliation_matched
                        ReconciliationStatus.MISMATCH -> R.string.bill_reconciliation_mismatch
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = content,
            )
            if (reconciliation != null && status == ReconciliationStatus.MISMATCH) {
                AmountLine(R.string.bill_parent, reconciliation.parentAmount, content)
                AmountLine(R.string.bill_expected, reconciliation.expectedTotal, content)
                AmountLine(R.string.bill_difference, reconciliation.difference, content)
            }
        }
    }
}

@Composable
internal fun AmountLine(label: Int, amount: BigDecimal, color: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = color)
        Text(amount.toPlainString(), style = MaterialTheme.typography.bodySmall, color = color)
    }
}
