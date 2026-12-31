package com.danilkinkin.buckwheat.wallet

import com.danilkinkin.buckwheat.ui.PrimaryAction
import androidx.compose.ui.text.font.FontWeight

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.datePicker.DatePicker
import com.danilkinkin.buckwheat.base.datePicker.model.CalendarSelectionMode
import com.danilkinkin.buckwheat.base.datePicker.model.CalendarState
import com.danilkinkin.buckwheat.base.datePicker.model.selectedDatesFormatted
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.util.countDays
import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.util.toLocalDate
import java.time.LocalDate
import java.util.*

const val FINISH_DATE_SELECTOR_SHEET = "finishDateSelector"

/**
 * Default bounds for the date picker when a caller does not constrain them.
 * Enables selecting a period start up to two months earlier and a finish up to
 * two months later than today, so short and slightly back-dated periods stay editable.
 */
internal fun defaultPickerWindow(now: LocalDate = LocalDate.now()): Pair<Date, Date> {
    return Pair(
        now.minusMonths(2).withDayOfMonth(1).toDate(),
        now.plusMonths(2).withDayOfMonth(1).minusDays(1).toDate(),
    )
}

@Composable
fun FinishDateSelector(
    selectDate: Date? = null,
    selectStartDate: Date? = null,
    disableBeforeDate: Date? = null,
    disableAfterDate: Date? = null,
    onBackPressed: () -> Unit,
    onApply: (startDate: Date, finishDate: Date) -> Unit,
) {
    val context = LocalContext.current
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current

    Surface(modifier = Modifier.fillMaxSize().padding(top = localBottomSheetScrollState.topPadding)) {
        val calendarState = remember {
            val (pickerBefore, pickerAfter) = defaultPickerWindow()
            CalendarState(
                context,
                selectionMode = CalendarSelectionMode.RANGE,
                selectDate = selectDate,
                disableBeforeDate = disableBeforeDate ?: pickerBefore,
                disableAfterDate = disableAfterDate ?: pickerAfter,
                showBeforeDate = disableBeforeDate ?: pickerBefore,
                showAfterDate = disableAfterDate ?: pickerAfter,
            )
        }

        LaunchedEffect(Unit) {
            if (selectStartDate !== null && selectDate !== null) {
                calendarState.setSelectedRange(
                    selectStartDate.toLocalDate(),
                    selectDate.toLocalDate(),
                )
            } else if (selectDate !== null) {
                calendarState.setSelectedDay(selectDate.toLocalDate())
            }
        }

        FinishDateSelectorContent(
            calendarState = calendarState,
            onDayClicked = { calendarState.setSelectedDay(it) },
            onBackPressed = onBackPressed,
            onApply = {
                val selectedStart = calendarState.calendarUiState.value.selectedStartDate
                val selectedEnd = calendarState.calendarUiState.value.selectedEndDate
                if (selectedStart != null && selectedEnd != null) {
                    onApply(selectedStart.toDate(), selectedEnd.toDate())
                }
            }
        )
    }
}

@Composable
private fun FinishDateSelectorContent(
    calendarState: CalendarState,
    onDayClicked: (LocalDate) -> Unit,
    onBackPressed: () -> Unit,
    onApply: () -> Unit,
) {
    Column {
        FinishDateSelectorTopAppBar(calendarState, onBackPressed, onApply)
        DatePicker(
            calendarState = calendarState,
            onDayClicked = onDayClicked,
        )
    }
}

@Composable
private fun FinishDateSelectorTopAppBar(
    calendarState: CalendarState,
    onBackPressed: () -> Unit,
    onApply: () -> Unit,
) {
    Surface {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
            ) {
                IconButton(
                    onClick = { onBackPressed() }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.cancel),
                    )
                }
                Spacer(Modifier.weight(1F))
                PrimaryAction(
                    modifier = Modifier.padding(end = 4.dp),
                    onClick = { onApply() },
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    enabled = calendarState.calendarUiState.value.hasSelectedDates,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_apply),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize)

                    )
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(text = stringResource(R.string.apply))
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 16.dp,
                    )
            ) {
                Column {
                    Text(
                        text = if (!calendarState.calendarUiState.value.hasSelectedDates) {
                            stringResource(R.string.select_finish_date_title)
                        } else {
                            selectedDatesFormatted(calendarState)
                        },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                    val startDate = calendarState.calendarUiState.value.selectedStartDate
                    val endDate = calendarState.calendarUiState.value.selectedEndDate
                    val days = if (calendarState.calendarUiState.value.hasSelectedDates && startDate != null && endDate != null) {
                        countDays(endDate.toDate(), startDate.toDate())
                    } else {
                        0
                    }

                    Text(
                        text = String.format(
                            pluralStringResource(
                                id = R.plurals.days_count,
                                count = days,
                            ),
                            days,
                        ),
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                                .copy(alpha = if (calendarState.calendarUiState.value.hasSelectedDates) 0.8f else 0f),
                        ),
                    )
                }
            }
        }
    }
}


@Preview(name = "Default")
@Preview(name = "Default (Night mode)", uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun PreviewDefault(){
    BuckwheatTheme {
        FinishDateSelector(onBackPressed = {}, onApply = { _, _ -> })
    }
}