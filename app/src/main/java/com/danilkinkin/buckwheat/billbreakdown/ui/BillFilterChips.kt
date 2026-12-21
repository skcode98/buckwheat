package com.danilkinkin.buckwheat.billbreakdown.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.danilkinkin.buckwheat.editor.dateTimeEdit.DatePickerDialog
import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.util.toLocalDate
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

// Shared filter row: one horizontally scrollable line of tonal chips used by both
// the bills list and the analytics sheet so their filters look and space alike.
@Composable
internal fun BillFilterRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

// Shared From/To filter chip: tonal container, calendar icon, the picked day and a
// trailing clear action. Tapping opens the app's own calendar dialog instead of the
// platform date picker, so light/dark themes and typography stay consistent.
@Composable
internal fun DateFilterChip(
    label: String,
    value: Date?,
    onPick: (Date) -> Unit,
    onClear: () -> Unit,
) {
    var pickerVisible by remember { mutableStateOf(false) }
    val selected = value != null
    val container = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    }
    val content = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    AssistChip(
        onClick = { pickerVisible = true },
        shape = MaterialTheme.shapes.small,
        label = {
            Text(
                text = if (value == null) {
                    label
                } else {
                    "$label: ${DateFormat.getDateInstance(DateFormat.SHORT).format(value)}"
                },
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
        trailingIcon = if (value == null) {
            null
        } else {
            {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.bill_clear_date),
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onClear),
                )
            }
        },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = container,
            labelColor = content,
            leadingIconContentColor = content,
            trailingIconContentColor = content,
        ),
    )

    if (pickerVisible) {
        DatePickerDialog(
            initDate = value?.toLocalDate() ?: LocalDate.now(),
            onSelect = { picked ->
                pickerVisible = false
                onPick(picked.toDate())
            },
            onClose = { pickerVisible = false },
        )
    }
}

// Verified-only toggle shared by both bill sheets: same tonal chip in each place.
@Composable
internal fun BillVerifiedFilterChip(selected: Boolean, onToggle: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onToggle,
        shape = MaterialTheme.shapes.small,
        label = {
            Text(
                text = stringResource(R.string.bill_items_verified_only),
                style = MaterialTheme.typography.labelLarge,
            )
        },
        leadingIcon = if (selected) {
            {
                Icon(
                    painter = painterResource(R.drawable.ic_apply),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            null
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    )
}
