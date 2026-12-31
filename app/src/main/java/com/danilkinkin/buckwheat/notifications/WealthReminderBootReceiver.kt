package com.danilkinkin.buckwheat.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class WealthReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = loadReminderPrefs(context)
        val experimental = loadExperimentalEnabled(context)
        if (prefs.enabled && experimental) scheduleWealthReminder(context, true, prefs.hour)
    }
}
