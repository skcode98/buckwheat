package com.danilkinkin.buckwheat.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import java.time.LocalDate

/**
 * Shared period cycle picker. Callers keep one persisted key per feature and pass a
 * [PeriodCycleConfig] + onChange; the selection is never shared across unrelated cards.
 */
@Composable
fun PeriodCyclePicker(
    value: PeriodCycleConfig,
    onChange: (PeriodCycleConfig) -> Unit,
    today: LocalDate = LocalDate.now(),
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.tools_period_kind), style = MaterialTheme.typography.labelLarge)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (kind in CycleKind.entries) {
                FilterChip(
                    selected = value.kind == kind,
                    onClick = { onChange(value.copy(kind = kind)) },
                    label = {
                        Text(stringResource(when (kind) {
                            CycleKind.ALL_TIME -> R.string.tools_period_all_time
                            CycleKind.DATE_RANGE -> R.string.tools_period_date_range
                            CycleKind.PAST_DAYS -> R.string.tools_period_days
                            CycleKind.CYCLE -> R.string.tools_period_picker
                        }))
                    },
                )
            }
        }
        when (value.kind) {
            CycleKind.CYCLE -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = value.every.toString(),
                        onValueChange = { text ->
                            text.filter(Char::isDigit).toIntOrNull()?.takeIf { it > 0 }
                                ?.let { onChange(value.copy(every = it)) }
                        },
                        label = { Text(stringResource(R.string.tools_period_every)) },
                        singleLine = true, modifier = Modifier.weight(1f),
                    )
                    Column(Modifier.weight(2f)) {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (unit in CycleUnit.entries) {
                                FilterChip(
                                    selected = value.unit == unit,
                                    onClick = { onChange(value.copy(unit = unit)) },
                                    label = { Text(stringResource(when (unit) {
                                        CycleUnit.DAY -> R.string.tools_period_unit_day
                                        CycleUnit.WEEK -> R.string.tools_period_unit_week
                                        CycleUnit.MONTH -> R.string.tools_period_unit_month
                                        CycleUnit.YEAR -> R.string.tools_period_unit_year
                                    })) },
                                )
                            }
                        }
                    }
                }
                DateField(
                    label = stringResource(R.string.tools_period_start),
                    value = value.start,
                    onChange = { onChange(value.copy(start = it)) },
                )
            }
            CycleKind.PAST_DAYS -> OutlinedTextField(
                value = value.pastDays.toString(),
                onValueChange = { text ->
                    text.filter(Char::isDigit).toIntOrNull()?.takeIf { it > 0 }
                        ?.let { onChange(value.copy(pastDays = it)) }
                },
                label = { Text(stringResource(R.string.tools_period_days)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            CycleKind.DATE_RANGE -> {
                DateField(
                    label = stringResource(R.string.tools_period_from),
                    value = value.rangeFrom,
                    onChange = { onChange(value.copy(rangeFrom = it)) },
                )
                DateField(
                    label = stringResource(R.string.tools_period_to),
                    value = value.rangeTo,
                    onChange = { onChange(value.copy(rangeTo = it)) },
                )
            }
            CycleKind.ALL_TIME -> Unit
        }
        val (from, to) = value.resolve(today)
        val allTimeLabel = stringResource(R.string.tools_period_all_time)
        val label = when {
            from == null && to == null -> allTimeLabel
            from == null -> "… – $to"
            to == null -> "$from – …"
            else -> "$from – $to"
        }
        Text(
            text = stringResource(R.string.tools_period_resolved) + ": " + label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun DateField(label: String, value: LocalDate?, onChange: (LocalDate?) -> Unit) {
    OutlinedTextField(
        value = value?.toString().orEmpty(),
        onValueChange = { text ->
            val clean = text.trim()
            if (clean.isEmpty()) onChange(null)
            else runCatching { LocalDate.parse(clean) }.getOrNull()?.let(onChange)
        },
        label = { Text(stringResource(R.string.tools_period_date_hint, label)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}
