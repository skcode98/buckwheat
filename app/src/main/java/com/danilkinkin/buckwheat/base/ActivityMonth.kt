package com.danilkinkin.buckwheat.base

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

@Composable
internal fun ActivityMonth(
    month: YearMonth,
    first: LocalDate,
    last: LocalDate,
    selected: LocalDate?,
    intensity: (LocalDate) -> Float,
    onMonth: (YearMonth) -> Unit,
    onDay: (LocalDate) -> Unit,
) {
    val locale = Locale.getDefault()
    val weekStart = WeekFields.of(locale).firstDayOfWeek
    val offset = (month.atDay(1).dayOfWeek.value - weekStart.value + 7) % 7
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { onMonth(month.minusMonths(1)) }, enabled = month.atDay(1) > first) {
            Text(stringResource(R.string.month_back))
        }
        Text(month.format(DateTimeFormatter.ofPattern("MMM yyyy", locale)),
            Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            style = MaterialTheme.typography.titleSmall)
        TextButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month.atEndOfMonth() < last) {
            Text(stringResource(R.string.month_forward))
        }
    }
    Row {
        repeat(7) { index ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(weekStart.plus(index.toLong()).getDisplayName(TextStyle.NARROW, locale),
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
        Row {
            repeat(7) { column ->
                val day = week * 7 + column + 1 - offset
                if (day !in 1..month.lengthOfMonth()) {
                    Spacer(Modifier.weight(1f))
                } else {
                    val date = month.atDay(day)
                    val enabled = date in first..last
                    val level = intensity(date).coerceIn(0f, 1f)
                    val active = date == selected
                    val label = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
                    val description = if (level > 0f) stringResource(R.string.activity_on_date, label) else label
                    Surface(
                        modifier = Modifier.weight(1f).heightIn(min = 40.dp)
                            .semantics { contentDescription = description }
                            .clickable(enabled = enabled) { onDay(date) }.padding(2.dp),
                        shape = MaterialTheme.shapes.small,
                        color = when {
                            active -> colors.primary
                            level > 0 -> colors.primary.copy(alpha = 0.09f + level * 0.26f)
                            else -> colors.surfaceContainerLow
                        },
                    ) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            val ink = when {
                                active -> colors.onPrimary
                                enabled -> colors.onSurface
                                else -> colors.onSurface.copy(alpha = 0.35f)
                            }
                            Text(day.toString(), style = MaterialTheme.typography.labelMedium, color = ink)
                            if (level > 0f) Surface(Modifier.height(3.dp).fillMaxWidth(0.2f + level * 0.6f),
                                color = ink, shape = MaterialTheme.shapes.small) {}
                        }
                    }
                }
            }
        }
    }
}
