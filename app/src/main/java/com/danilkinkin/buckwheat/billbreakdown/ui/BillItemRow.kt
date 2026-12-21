package com.danilkinkin.buckwheat.billbreakdown.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillItemDraft
import com.danilkinkin.buckwheat.parser.StatementParser
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
fun BillItemRow(
    item: BillItemDraft,
    categoryOptions: List<String>,
    onNameChange: (String) -> Unit,
    onLineTotalChange: (BigDecimal) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var amountText by rememberSaveable(item.tempId) {
        mutableStateOf(
            item.lineTotal.takeIf { it != BigDecimal.ZERO }?.toPlainString().orEmpty(),
        )
    }
    var amountWasFocused by remember { mutableStateOf(false) }
    val parsedAmount = StatementParser.parseStatementAmount(amountText)
    val amountInvalid = amountText.isNotBlank() &&
        (parsedAmount == null || parsedAmount < BigDecimal.ZERO)

    fun submitAmount(raw: String) {
        amountText = raw
        if (raw.isBlank()) {
            onLineTotalChange(BigDecimal.ZERO)
        } else {
            StatementParser.parseStatementAmount(raw)
                ?.takeIf { it >= BigDecimal.ZERO }
                ?.let(onLineTotalChange)
        }
    }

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
            OutlinedTextField(
                value = amountText,
                onValueChange = ::submitAmount,
                label = { Text(stringResource(R.string.bill_item_amount)) },
                singleLine = true,
                isError = amountInvalid,
                supportingText = if (amountInvalid) {
                    { Text(stringResource(R.string.bill_invalid_amount)) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focus ->
                        if (focus.isFocused) {
                            amountWasFocused = true
                            return@onFocusChanged
                        }
                        if (!amountWasFocused || amountText.isBlank()) return@onFocusChanged
                        val parsed = StatementParser.parseStatementAmount(amountText)
                            ?.takeIf { it >= BigDecimal.ZERO } ?: return@onFocusChanged
                        val normalized = parsed.setScale(2, RoundingMode.HALF_UP)
                        amountText = normalized.toPlainString()
                        onLineTotalChange(normalized)
                    },
            )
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
