package com.danilkinkin.buckwheat.editor.dateTimeEdit

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.RenderAdaptivePane
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.motionDuration
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(
    initTime: LocalTime = LocalTime.now(),
    onSelect: (hour: Int, minute: Int, is24Hour: Boolean) -> Unit,
    onClose: () -> Unit,
) {
    var inputMode by remember {
        mutableStateOf(false)
    }
    val context = LocalContext.current
    val (extras, _) = com.danilkinkin.buckwheat.tools.rememberToolsExtras()
    val is24Hour = if (com.danilkinkin.buckwheat.tools.ToolsStore.hasExtras(context)) {
        extras.use24Hour
    } else {
        DateFormat.is24HourFormat(context)
    }
    val timePickerState = remember(is24Hour) {
        TimePickerState(initTime.hour, initTime.minute, is24Hour)
    }

    Dialog(
        onDismissRequest = { onClose() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        )
    ) {
        RenderAdaptivePane {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .padding(12.dp)
                    .imePadding(),
            ) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.change_time),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .padding(start = 8.dp, end = 8.dp, bottom = 16.dp)
                            .fillMaxWidth(),
                    )
                    val switchDuration = motionDuration(200)
                    AnimatedContent(
                        label = "SwitchFromClockToInput",
                        targetState = inputMode,
                        transitionSpec = {
                            if (targetState && !initialState) {
                                fadeIn(
                                    tween(durationMillis = switchDuration)
                                ) togetherWith
                                        fadeOut(
                                            tween(durationMillis = switchDuration)
                                        )
                            } else {
                                fadeIn(
                                    tween(durationMillis = switchDuration)
                                ) togetherWith
                                        fadeOut(
                                            tween(durationMillis = switchDuration)
                                        )
                            }.using(
                                SizeTransform(clip = false)
                            )
                        }
                    ) { targetMode ->
                        if (targetMode) {
                            TimeInput(
                                state = timePickerState
                            )
                        } else {
                            TimePicker(
                                state = timePickerState
                            )
                        }
                    }

                    Row {
                        IconButton(onClick = { inputMode = !inputMode }) {
                            Icon(
                                painter = painterResource(
                                    if (inputMode) R.drawable.ic_clock else R.drawable.ic_keyboard
                                ),
                                contentDescription = stringResource(R.string.edit),
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        TextButton(onClick = { onClose() }) {
                            Text(text = stringResource(R.string.cancel))
                        }

                        TextButton(
                            onClick = {
                                onSelect(
                                    timePickerState.hour,
                                    timePickerState.minute,
                                    timePickerState.is24hour,
                                )
                            }
                        ) {
                            Text(text = stringResource(R.string.apply))
                        }
                    }
                }
            }
        }
    }
}


@Preview(name = "Default", widthDp = 540)
@Composable
private fun PreviewDefault(){
    BuckwheatTheme {
        TimePickerDialog(
            initTime = LocalTime.now(),
            onSelect = { _, _, _ -> },
            onClose = {},
        )
    }
}

@Preview(name = "Night mode", widthDp = 540, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun PreviewNightMode(){
    BuckwheatTheme {
        TimePickerDialog(
            initTime = LocalTime.now(),
            onSelect = { _, _, _ -> },
            onClose = {},
        )
    }
}