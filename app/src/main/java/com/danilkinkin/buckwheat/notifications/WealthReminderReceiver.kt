package com.danilkinkin.buckwheat.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.wealth.withWealth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

class WealthReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = loadReminderPrefs(context)
        val experimental = loadExperimentalEnabled(context)
        if (!prefs.enabled || !experimental) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val book = withWealth(context.applicationContext as android.app.Application) { it.current() }
                val today = LocalDate.now()
                val (paymentCount, monthClose) = wealthReminderSummary(book.rows, book.closed, today, prefs.leadDays)
                if (prefs.notifyPayments && paymentCount > 0) postNotification(context, 1001, R.string.wealth_reminder_payment_due)
                if (prefs.notifyMonthClose && monthClose) postNotification(context, 1002, R.string.wealth_reminder_month_close)
                scheduleWealthReminder(context, true, prefs.hour)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postNotification(context: Context, id: Int, textRes: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, context.getString(R.string.wealth_reminders), NotificationManager.IMPORTANCE_DEFAULT))
        }
        val tap = PendingIntent.getActivity(
            context, id,
            Intent(context, Class.forName("com.danilkinkin.buckwheat.wealth.WealthActivity")).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(context.getString(R.string.wealth_reminder_notification_title))
            .setContentText(context.getString(textRes))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        nm.notify(id, notification)
    }

    companion object {
        const val CHANNEL_ID = "wealth_reminders"
    }
}
