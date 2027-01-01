package com.danilkinkin.buckwheat.billbreakdown.ui

import com.danilkinkin.buckwheat.ui.PrimaryAction
import androidx.compose.ui.text.font.FontWeight

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.billbreakdown.BillUiState
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillScanSource
import com.danilkinkin.buckwheat.editor.dateTimeEdit.DatePickerDialog
import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun BillReviewScreen(
    state: BillUiState,
    onMerchantChange: (String) -> Unit,
    onDateChange: (Date) -> Unit,
    onItemName: (String, String) -> Unit,
    onItemAmount: (String, BigDecimal) -> Unit,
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
    val categoryOptions = (
        state.knownCategories +
            listOfNotNull(state.parent?.category) +
            draft.items.mapNotNull { it.suggestedCategory }
        ).distinct()
    var datePickerVisible by remember { mutableStateOf(false) }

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
                    shape = MaterialTheme.shapes.small,
                    label = { Text(stringResource(R.string.bill_preview_receipt)) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_receipt),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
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
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        )

        AssistChip(
            onClick = { datePickerVisible = true },
            shape = MaterialTheme.shapes.small,
            label = {
                Text(
                    text = "${stringResource(R.string.bill_date)}: " +
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(draft.billDate),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_calendar),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                leadingIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        )

        if (datePickerVisible) {
            DatePickerDialog(
                initDate = draft.billDate.toLocalDate(),
                onSelect = { picked ->
                    datePickerVisible = false
                    // Keep the midday anchor the platform picker used, so the saved
                    // date never shifts a day across time zones.
                    val calendar = Calendar.getInstance().apply {
                        time = picked.toDate()
                        set(Calendar.HOUR_OF_DAY, 12)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    onDateChange(calendar.time)
                },
                onClose = { datePickerVisible = false },
            )
        }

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
                onLineTotalChange = { onItemAmount(item.tempId, it) },
                onCategoryChange = { onItemCategory(item.tempId, it) },
                onRemove = { onRemoveItem(item.tempId) },
            )
        }
        TextButton(onClick = onAddItem) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.bill_add_item))
        }

        // Show the figures read from the receipt separately from the editable items.
        if (draft.subtotal != null || draft.discountTotal != null || draft.taxTotal != null) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val ink = MaterialTheme.colorScheme.onSurface
                draft.subtotal?.let { AmountLine(R.string.bill_subtotal, it, ink) }
                draft.discountTotal?.let { AmountLine(R.string.bill_discount, it.abs().negate(), ink) }
                draft.taxTotal?.let { AmountLine(R.string.bill_tax, it, ink) }
                draft.extractedTotal?.let { AmountLine(R.string.bill_total, it, ink) }
            }
        }

        // Item totals vs the parent expense: warning only, the expense is never adjusted here.
        state.reconciliation?.let { BillReconciliationBanner(reconciliation = it) }

        (state.errorRes?.let { stringResource(it) } ?: state.error)?.let { error ->
            BillInlineMessage(text = error)
        }

        if (state.pendingMode) {
            PrimaryAction(onClick = onAttach, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.bill_attach))
            }
            TextButton(
                onClick = onDiscard,
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.bill_discard))
            }
        } else {
            PrimaryAction(
                onClick = onSave,
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.bill_save)) }
            OutlinedButton(
                onClick = onSaveVerify,
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.bill_save_verify)) }
            TextButton(
                onClick = onDiscard,
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.bill_discard))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// Inline, theme-aware error surface for vision/provider failures. It replaces the
// floating red text so the message reads as part of the sheet, not an overlay.
@Composable
private fun BillInlineMessage(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_info),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

fun sourceLabel(source: BillScanSource): Int = when (source) {
    BillScanSource.RULES -> R.string.bill_scan_source_rules
    BillScanSource.LOCAL_AI -> R.string.bill_scan_source_local_ai
    BillScanSource.CLOUD_AI -> R.string.bill_scan_source_cloud_ai
    BillScanSource.MIXED -> R.string.bill_scan_source_mixed
    BillScanSource.FAILED -> R.string.bill_scan_source_failed
}
