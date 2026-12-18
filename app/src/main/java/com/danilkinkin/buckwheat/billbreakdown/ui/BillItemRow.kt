package com.danilkinkin.buckwheat.billbreakdown.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillItemDraft

@Composable
fun BillItemRow(
    item: BillItemDraft,
    categoryOptions: List<String>,
    onNameChange: (String) -> Unit,
    onQuantityChange: (String) -> Unit,
    onLineTotalChange: (String) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = item.itemName,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.bill_item_name)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRemove) { Text(stringResource(R.string.bill_remove)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = item.quantity.stripTrailingZeros().toPlainString(),
                    onValueChange = onQuantityChange,
                    label = { Text(stringResource(R.string.bill_qty)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = item.lineTotal.toPlainString(),
                    onValueChange = onLineTotalChange,
                    label = { Text(stringResource(R.string.bill_line_total)) },
                    singleLine = true,
                    modifier = Modifier.weight(2f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BillCategoryMenu(
                    category = item.suggestedCategory,
                    options = categoryOptions,
                    onSelect = onCategoryChange,
                )
                if (item.confidenceScore < 0.5) {
                    Text(
                        stringResource(R.string.bill_low_confidence),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
