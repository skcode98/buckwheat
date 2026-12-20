package com.danilkinkin.buckwheat.notifications

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.danilkinkin.buckwheat.MainActivity
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.budget.BUDGET_ALERT_REACHED_ID
import com.danilkinkin.buckwheat.data.categories.categoryCapPercent
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal

// Instant notification when overall period spending crosses 80% or 100% of the budget.
// Once-per-threshold bookkeeping lives in BudgetAlertTracker; this only renders the alert.
object BudgetAlertNotifier {
    const val CHANNEL_ID = "budget_alerts"
    const val NOTIFICATION_ID = 400

    fun notify(
        context: Context,
        alertId: Int,
        progress: BigDecimal,
        budget: BigDecimal,
        currency: ExtendCurrency,
    ) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        val notification = if (alertId >= BUDGET_ALERT_REACHED_ID) {
            builder
                .setContentTitle(context.getString(R.string.budget_alert_reached_title))
                .setContentText(
                    context.getString(
                        R.string.budget_alert_reached_text,
                        numberFormat(context, progress, currency),
                        numberFormat(context, budget, currency),
                    )
                )
                .build()
        } else {
            builder
                .setContentTitle(context.getString(R.string.budget_alert_near_title))
                .setContentText(
                    context.getString(
                        R.string.budget_alert_near_text,
                        categoryCapPercent(progress, budget)
                            .coerceAtMost(BUDGET_ALERT_REACHED_ID - 1),
                        numberFormat(context, budget, currency),
                    )
                )
                .build()
        }

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
        notificationManager.notify(NOTIFICATION_ID, notification)
    }
}
