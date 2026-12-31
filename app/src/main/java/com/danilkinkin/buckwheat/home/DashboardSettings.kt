package com.danilkinkin.buckwheat.home

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow

internal enum class DashboardOption(val key: String, val default: Boolean, val label: Int) {
    Enabled("enabled", false, R.string.dashboard_title),
    Budget("budget", true, R.string.dashboard_budget),
    Highlights("highlights", true, R.string.dashboard_stats),
    Week("week", true, R.string.dashboard_week),
    Categories("categories", true, R.string.dashboard_categories),
    Trends("trends", true, R.string.dashboard_trends),
    Recent("recent", true, R.string.dashboard_recent),
    Tools("tools", true, R.string.dashboard_tools),
}

@Composable
private fun dashboardPreferences(): SharedPreferences {
    val context = LocalContext.current
    return remember(context) { context.getSharedPreferences("spending_home", Context.MODE_PRIVATE) }
}

@Composable
internal fun dashboardOption(option: DashboardOption): Boolean {
    val prefs = dashboardPreferences()
    fun read() = prefs.getBoolean(option.key, option.default)
    var value by remember(prefs, option) { mutableStateOf(read()) }
    DisposableEffect(prefs, option) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == option.key) value = read()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        value = read()
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return value
}

@Composable
internal fun DashboardSettings() {
    val prefs = dashboardPreferences()
    for (option in DashboardOption.entries) {
        val checked = dashboardOption(option)
        fun set(value: Boolean) = prefs.edit().putBoolean(option.key, value).apply()
        ButtonRow(
            text = stringResource(option.label),
            description = when (option) {
                DashboardOption.Enabled -> stringResource(R.string.dashboard_description)
                DashboardOption.Week -> stringResource(R.string.dashboard_week_desc)
                else -> null
            },
            onClick = { set(!checked) },
            endContent = { Switch(checked = checked, onCheckedChange = ::set) },
        )
        if (option == DashboardOption.Enabled && !checked) break
    }
}
