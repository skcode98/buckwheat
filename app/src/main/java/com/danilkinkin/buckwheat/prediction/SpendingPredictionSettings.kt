package com.danilkinkin.buckwheat.prediction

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow

private const val PREDICTION_PREFS = "spending_prediction_settings"
private const val KEY_ENABLED = "enabled"
private const val DEFAULT_ENABLED = true

fun isSpendingPredictionEnabled(context: Context): Boolean =
    context.getSharedPreferences(PREDICTION_PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_ENABLED, DEFAULT_ENABLED)

fun setSpendingPredictionEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREDICTION_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_ENABLED, enabled)
        .apply()
}

@Composable
fun rememberSpendingPredictionEnabled(): Boolean {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(PREDICTION_PREFS, Context.MODE_PRIVATE)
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
fun SpendingPredictionSetting() {
    val context = LocalContext.current
    val enabled = rememberSpendingPredictionEnabled()
    Column {
        ButtonRow(
            icon = painterResource(R.drawable.ic_bill_analytics),
            text = stringResource(R.string.prediction_setting_title),
            description = stringResource(R.string.prediction_setting_description),
            onClick = { setSpendingPredictionEnabled(context, !enabled) },
            endContent = {
                Switch(
                    checked = enabled,
                    onCheckedChange = { setSpendingPredictionEnabled(context, it) },
                )
            },
        )
        Text(
            text = stringResource(
                R.string.prediction_setting_requirement,
                PREDICTION_MIN_HISTORY_MONTHS,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        )
    }
}
