package com.danilkinkin.buckwheat.editor.dateTimeEdit

import com.danilkinkin.buckwheat.ui.LocalHomeLayout
import com.danilkinkin.buckwheat.settings.HomeCard
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.editor.EditorViewModel
import com.danilkinkin.buckwheat.util.prettyDate
import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.util.toLocalDate
import com.danilkinkin.buckwheat.util.toLocalDateTime
import java.time.LocalDate
import java.util.Calendar

@Composable
fun DateTimeEditPill(
    appViewModel: AppViewModel = hiltViewModel(),
    editorViewModel: EditorViewModel = hiltViewModel(),
    spendsViewModel: SpendsViewModel = hiltViewModel(),
) {
    // Resync when a transaction edit starts (stage flips to EDIT_SPENT) or a fresh
    // spend begins — otherwise the pill keeps showing the previously cached date
    // and picking a time would overwrite the edited row's date with today.
    val stage by editorViewModel.stage.collectAsStateWithLifecycle()
    var cachedDate by remember(stage, editorViewModel.editedTransaction?.uid) {
        mutableStateOf(editorViewModel.currentDate)
    }
    var isPickTime by remember { mutableStateOf(false) }
    var isPickDate by remember { mutableStateOf(false) }

    val startPeriodDate by spendsViewModel.startPeriodDate.collectAsStateWithLifecycle()
    val finishPeriodDate by spendsViewModel.finishPeriodDate.collectAsStateWithLifecycle()

    // Hide custom keyboard when opening date/time pickers
    val hideKeyboard = { appViewModel.showSystemKeyboard.value = false }

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        val showSafeToday = LocalHomeLayout.current.isVisible(HomeCard.SAFE_TODAY)
        val compact = maxWidth < 400.dp
        Column {
            if (compact && showSafeToday) {
                Box(Modifier.padding(start = 8.dp, bottom = 4.dp)) {
                    com.danilkinkin.buckwheat.editor.SafeTodayText()
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                // Keep the summary beside the pickers when there is room.
                // On narrow screens it sits above them.
                if (!compact && showSafeToday) {
                    Box(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                        com.danilkinkin.buckwheat.editor.SafeTodayText()
                    }
                }
                AssistChip(
                    onClick = {
                        hideKeyboard()
                        isPickDate = true
                    },
                    label = {
                        Text(
                            text = prettyDate(cachedDate, forceShowDate = true, showTime = false, shortMonth = compact),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(com.danilkinkin.buckwheat.R.drawable.ic_calendar),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                        labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        leadingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    shape = CircleShape,
                    modifier = Modifier.widthIn(max = 156.dp),
                )
                Spacer(Modifier.width(6.dp))
                AssistChip(
                    onClick = {
                        hideKeyboard()
                        isPickTime = true
                    },
                    label = { Text(prettyDate(cachedDate, forceHideDate = true)) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(com.danilkinkin.buckwheat.R.drawable.ic_clock),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                        labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        leadingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    shape = CircleShape,
                )
            }
        }
    }

    if (isPickTime) {
        TimePickerDialog(
            initTime = cachedDate.toLocalDateTime().toLocalTime(),
            onSelect = { hour, minute, _ ->
                val calendar = Calendar.getInstance()
                calendar.time = cachedDate
                calendar.set(
                    calendar.get(Calendar.YEAR),
                    calendar.get(Calendar.MONTH),
                    calendar.get(Calendar.DAY_OF_MONTH),
                    hour,
                    minute,
                )

                cachedDate = calendar.time
                editorViewModel.currentDate = cachedDate
                isPickTime = false
            },
            onClose = {
                isPickTime = false
            }
        )
    }

    if (isPickDate) {
        val window = pickerWindow(
            periodStart = startPeriodDate?.toLocalDate(),
            periodFinish = finishPeriodDate?.toLocalDate(),
            today = LocalDate.now(),
        )
        DatePickerDialog(
            initDate = cachedDate.toLocalDate(),
            disableBeforeDate = window.disableBeforeDate,
            disableAfterDate = window.disableAfterDate,
            showBeforeDate = window.showBeforeDate,
            showAfterDate = window.showAfterDate,
            onSelect = { newDate ->
                val calendarNew = Calendar.getInstance()
                calendarNew.time = newDate.toDate()

                val calendar: Calendar = Calendar.getInstance()
                calendar.time = cachedDate
                calendar.set(
                    calendarNew.get(Calendar.YEAR),
                    calendarNew.get(Calendar.MONTH),
                    calendarNew.get(Calendar.DAY_OF_MONTH),
                    calendar.get(Calendar.HOUR_OF_DAY),
                    calendar.get(Calendar.MINUTE),
                )

                cachedDate = calendar.time
                editorViewModel.currentDate = cachedDate
                isPickDate = false
            },
            onClose = {
                isPickDate = false
            },
        )
    }

}
