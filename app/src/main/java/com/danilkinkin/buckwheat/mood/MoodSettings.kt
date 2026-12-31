package com.danilkinkin.buckwheat.mood

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private const val MOOD_PREFS = "mood_tracking_settings"
private const val KEY_ENABLED = "enabled"
private const val DEFAULT_ENABLED = false

fun isMoodTrackingEnabled(context: Context): Boolean =
    context.getSharedPreferences(MOOD_PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_ENABLED, DEFAULT_ENABLED)

fun setMoodTrackingEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(MOOD_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_ENABLED, enabled)
        .apply()
}

@Composable
fun rememberMoodTrackingEnabled(): Boolean {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(MOOD_PREFS, Context.MODE_PRIVATE)
    }
    var enabled by remember { mutableStateOf(prefs.getBoolean(KEY_ENABLED, DEFAULT_ENABLED)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { shared, key ->
            if (key == null || key == KEY_ENABLED) {
                enabled = shared.getBoolean(KEY_ENABLED, DEFAULT_ENABLED)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return enabled
}

@HiltViewModel
class MoodTrackingViewModel @Inject constructor(
    val scheduler: MoodTaggingScheduler,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    fun onEnabledChanged(enabled: Boolean) {
        if (enabled) scheduler.schedule()
        MoodAiScheduler.onEnabled(context, enabled)
    }
}

@Composable
fun MoodTrackingSetting(
    viewModel: MoodTrackingViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val enabled = rememberMoodTrackingEnabled()
    Column {
        ButtonRow(
            icon = painterResource(R.drawable.ic_analytics),
            text = stringResource(R.string.mood_setting_title),
            description = stringResource(R.string.mood_setting_description),
            onClick = {
                val next = !enabled
                setMoodTrackingEnabled(context, next)
                viewModel.onEnabledChanged(next)
            },
            endContent = {
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        setMoodTrackingEnabled(context, it)
                        viewModel.onEnabledChanged(it)
                    },
                )
            },
        )
        Text(
            text = stringResource(R.string.mood_setting_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        )
    }
}
