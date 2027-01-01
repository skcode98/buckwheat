package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.ui.LocalHapticPreview

import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import kotlinx.coroutines.launch

/**
 * Feedback rows: global haptics/sounds, the matching keyboard switches and the keypad's
 * start mode.
 *
 * Precedence shown in the row descriptions: a global switch is a master gate, so a
 * keyboard switch only has an effect while its global switch is on.
 */
@Composable
fun FeedbackSettings(
    isVisible: (title: String, description: String) -> Boolean = { _, _ -> true },
) {
    val context = LocalContext.current
    val previewHaptic = LocalHapticPreview.current
    val repository = remember { SettingsRepository(context) }
    val scope = rememberCoroutineScope()
    val preferences by remember { repository.getFeedbackPreferences() }
        .collectAsStateWithLifecycle(initialValue = FeedbackPreferences())

    FeedbackToggleRow(
        icon = R.drawable.ic_priority_high,
        title = R.string.feedback_haptics_title,
        description = R.string.feedback_haptics_desc,
        checked = preferences.hapticsEnabled,
        isVisible = isVisible,
        onCheckedChange = { enabled ->
            if (enabled) previewHaptic()
            scope.launch { repository.switchHapticsEnabled(enabled) }
        },
    )
    FeedbackToggleRow(
        icon = R.drawable.ic_equalizer,
        title = R.string.feedback_sounds_title,
        description = R.string.feedback_sounds_desc,
        checked = preferences.soundsEnabled,
        isVisible = isVisible,
        onCheckedChange = { enabled -> scope.launch { repository.switchSoundsEnabled(enabled) } },
    )
    FeedbackToggleRow(
        icon = R.drawable.ic_keyboard,
        title = R.string.feedback_keyboard_haptics_title,
        description = R.string.feedback_keyboard_haptics_desc,
        checked = preferences.keyboardHapticsEnabled,
        isVisible = isVisible,
        onCheckedChange = { enabled ->
            if (enabled && preferences.hapticsEnabled) previewHaptic()
            scope.launch { repository.switchKeyboardHapticsEnabled(enabled) }
        },
    )
    FeedbackToggleRow(
        icon = R.drawable.ic_keyboard,
        title = R.string.feedback_keyboard_sound_title,
        description = R.string.feedback_keyboard_sound_desc,
        checked = preferences.keyboardSoundEnabled,
        isVisible = isVisible,
        onCheckedChange = { enabled -> scope.launch { repository.switchKeyboardSoundEnabled(enabled) } },
    )
    FeedbackToggleRow(
        icon = R.drawable.ic_apply,
        title = R.string.feedback_calculator_start_title,
        description = R.string.feedback_calculator_start_desc,
        checked = preferences.keyboardStartMode == KeyboardStartMode.CALCULATOR,
        isVisible = isVisible,
        onCheckedChange = { enabled ->
            scope.launch {
                repository.setKeyboardStartMode(
                    if (enabled) KeyboardStartMode.CALCULATOR else KeyboardStartMode.NUMBER,
                )
            }
        },
    )
}

@Composable
private fun FeedbackToggleRow(
    icon: Int,
    title: Int,
    description: Int,
    checked: Boolean,
    isVisible: (title: String, description: String) -> Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val titleText = stringResource(title)
    val descriptionText = stringResource(description)
    if (!isVisible(titleText, descriptionText)) return
    ButtonRow(
        icon = painterResource(icon),
        text = titleText,
        description = descriptionText,
        onClick = { onCheckedChange(!checked) },
        endContent = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
            )
        },
    )
}

@Preview
@Composable
private fun Preview() {
    BuckwheatTheme {
        FeedbackSettings()
    }
}
