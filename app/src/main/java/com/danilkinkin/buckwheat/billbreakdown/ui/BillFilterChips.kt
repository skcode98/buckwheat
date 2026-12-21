package com.danilkinkin.buckwheat.billbreakdown.ui

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

// Shared From/To filter chip: shows the picked day and lets the user clear it.
// The list and the analytics sheet use the same chip so their filters behave alike.
@Composable
internal fun DateFilterChip(
    label: String,
    value: Date?,
    context: Context,
    onPick: (Date) -> Unit,
    onClear: () -> Unit,
) {
    AssistChip(
        onClick = { showDatePicker(context, value, onPick) },
        label = {
            Text(
                if (value == null) {
                    label
                } else {
                    "$label: ${DateFormat.getDateInstance(DateFormat.SHORT).format(value)}"
                },
            )
        },
        trailingIcon = if (value == null) {
            null
        } else {
            {
                IconButton(onClick = onClear, modifier = Modifier.size(20.dp)) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }
        },
    )
}

// The dialog returns the picked day at midnight; the repository expands it to a
// whole-day range, so the chosen day is always inclusive.
internal fun showDatePicker(context: Context, initial: Date?, onPicked: (Date) -> Unit) {
    val calendar = Calendar.getInstance().apply { initial?.let { time = it } }
    DatePickerDialog(
        context,
        { _, year, month, day ->
            onPicked(
                Calendar.getInstance().apply {
                    set(year, month, day, 0, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }.time,
            )
        },
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH),
    ).show()
}
