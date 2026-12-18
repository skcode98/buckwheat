package com.danilkinkin.buckwheat.billbreakdown.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.billbreakdown.BillUiState
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillScanSource
import com.danilkinkin.buckwheat.screenshotimport.parseScreenshotAmount
import java.math.BigDecimal
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun BillReviewScreen(
    state: BillUiState,
    onMerchantChange: (String) -> Unit,
    onDateChange: (Date) -> Unit,
    onTotalChange: (BigDecimal?) -> Unit,
    onTaxChange: (BigDecimal?) -> Unit,
    onDiscountChange: (BigDecimal?) -> Unit,
    onItemName: (String, String) -> Unit,
    onItemQuantity: (String, String) -> Unit,
    onItemTotal: (String, String) -> Unit,
    onItemCategory: (String, String?) -> Unit,
    onRemoveItem: (String) -> Unit,
    onAddItem: () -> Unit,
    onPreviewImage: () -> Unit,
    onSave: () -> Unit,
    onSaveVerify: () -> Unit,
    onDiscard: () -> Unit,
    onAttach: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val draft = state.draft ?: return
    val context = LocalContext.current
    val categoryOptions = (listOfNotNull(state.parent?.category) + draft.items.mapNotNull { it.suggestedCategory }).distinct()

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = state.parent?.comment?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.bill_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                state.parent?.let {
                    Text(
                        text = it.value.toPlainString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (state.pendingMode) {
                    Text(
                        text = stringResource(R.string.bill_attach_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.stagedImage != null) {
                AssistChip(
                    onClick = onPreviewImage,
                    label = { Text(stringResource(R.string.bill_preview_receipt)) },
                )
            }
        }

        state.scanSource?.let { source ->
            Text(
                text = stringResource(sourceLabel(source)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        OutlinedTextField(
            value = draft.merchantName.orEmpty(),
            onValueChange = onMerchantChange,
            label = { Text(stringResource(R.string.bill_merchant)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            text = DateFormat.getDateInstance(DateFormat.MEDIUM).format(draft.billDate),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.clickable {
                val calendar = Calendar.getInstance().apply { time = draft.billDate }
                DatePickerDialog(
                    context,
                    { _, year, month, day ->
                        onDateChange(
                            Calendar.getInstance().apply {
                                set(year, month, day, 12, 0, 0)
                                clear(Calendar.MILLISECOND)
                            }.time,
                        )
                    },
                    calendar.get(Calendar.YEAR),
                    calendar.get(Calendar.MONTH),
                    calendar.get(Calendar.DAY_OF_MONTH),
                ).show()
            }.padding(vertical = 4.dp),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AmountField(
                value = draft.extractedTotal,
                label = R.string.bill_total,
                onChange = onTotalChange,
                modifier = Modifier.weight(1f),
            )
            AmountField(
                value = draft.taxTotal,
                label = R.string.bill_tax,
                onChange = onTaxChange,
                modifier = Modifier.weight(1f),
            )
            AmountField(
                value = draft.discountTotal,
                label = R.string.bill_discount,
                onChange = onDiscountChange,
                modifier = Modifier.weight(1f),
            )
        }

        BillReconciliationBanner(state.reconciliation)

        if (draft.items.isEmpty()) {
            Text(
                stringResource(R.string.bill_no_items),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        draft.items.forEach { item ->
            BillItemRow(
                item = item,
                categoryOptions = categoryOptions,
                onNameChange = { onItemName(item.tempId, it) },
                onQuantityChange = { onItemQuantity(item.tempId, it) },
                onLineTotalChange = { onItemTotal(item.tempId, it) },
                onCategoryChange = { onItemCategory(item.tempId, it) },
                onRemove = { onRemoveItem(item.tempId) },
            )
        }
        TextButton(onClick = onAddItem) { Text(stringResource(R.string.bill_add_item)) }

        if (state.error != null) {
            Text(
                state.error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (state.pendingMode) {
            Button(onClick = onAttach, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.bill_attach))
            }
            TextButton(onClick = onDiscard, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.bill_discard))
            }
        } else {
            Button(
                onClick = onSave,
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.bill_save)) }
            OutlinedButton(
                onClick = onSaveVerify,
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.bill_save_verify)) }
            TextButton(onClick = onDiscard, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.bill_discard))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AmountField(
    value: BigDecimal?,
    label: Int,
    onChange: (BigDecimal?) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value?.toPlainString().orEmpty(),
        onValueChange = { raw -> onChange(parseScreenshotAmount(raw)) },
        label = { Text(stringResource(label)) },
        singleLine = true,
        modifier = modifier,
    )
}

fun sourceLabel(source: BillScanSource): Int = when (source) {
    BillScanSource.RULES -> R.string.bill_scan_source_rules
    BillScanSource.LOCAL_AI -> R.string.bill_scan_source_local_ai
    BillScanSource.CLOUD_AI -> R.string.bill_scan_source_cloud_ai
    BillScanSource.MIXED -> R.string.bill_scan_source_mixed
    BillScanSource.FAILED -> R.string.bill_scan_source_failed
}
