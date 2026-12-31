package com.danilkinkin.buckwheat.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class WealthReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val (enabled, _) = loadReminderPrefs(context)
        val experimental = loadExperimentalEnabled(context)
        if (enabled && experimental) scheduleWealthReminder(context, true)
    }
}
