package com.danilkinkin.buckwheat.wealth

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow

private const val WEALTH_PREFS = "wealth_settings"
private const val KEY_ENABLED = "enabled"
private const val DEFAULT_ENABLED = false

fun isWealthEnabled(context: Context): Boolean =
    context.getSharedPreferences(WEALTH_PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_ENABLED, DEFAULT_ENABLED)

fun setWealthEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(WEALTH_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_ENABLED, enabled)
        .apply()
}

@Composable
fun rememberWealthEnabled(): Boolean {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(WEALTH_PREFS, Context.MODE_PRIVATE)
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

@Composable
fun WealthSetting() {
    val context = LocalContext.current
    val enabled = rememberWealthEnabled()
    Column {
        ButtonRow(
            icon = painterResource(R.drawable.ic_balance_wallet),
            text = stringResource(R.string.wealth_setting_title),
            description = stringResource(R.string.wealth_setting_description),
            onClick = { setWealthEnabled(context, !enabled) },
            endContent = {
                Switch(
                    checked = enabled,
                    onCheckedChange = { setWealthEnabled(context, it) },
                )
            },
        )
    }
}
