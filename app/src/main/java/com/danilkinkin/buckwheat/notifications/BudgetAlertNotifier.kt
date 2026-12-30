package com.danilkinkin.buckwheat.notifications

import android.content.Context
import androidx.core.app.NotificationCompat
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.budget.BUDGET_ALERT_REACHED_ID
import com.danilkinkin.buckwheat.data.categories.categoryCapPercent
import com.danilkinkin.buckwheat.island.DynamicIslandController
import com.danilkinkin.buckwheat.island.DynamicIslandTone
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.wallet.WALLET_SHEET
import java.math.BigDecimal

// Instant notification when overall period spending crosses 80% or 100% of the budget.
// Once-per-threshold bookkeeping lives in BudgetAlertTracker; this only renders the alert.
object BudgetAlertNotifier {
    const val CHANNEL_ID = "budget_alerts"
    const val NOTIFICATION_ID = NotificationIds.BUDGET_ALERT

    fun notify(
        context: Context,
        alertId: Int,
        progress: BigDecimal,
        budget: BigDecimal,
        currency: ExtendCurrency,
    ) {
        val title: String
        val text: String
        if (alertId >= BUDGET_ALERT_REACHED_ID) {
            title = context.getString(R.string.budget_alert_reached_title)
            text = context.getString(
                R.string.budget_alert_reached_text,
                numberFormat(context, progress, currency),
                numberFormat(context, budget, currency),
            )
        } else {
            title = context.getString(R.string.budget_alert_near_title)
            text = context.getString(
                R.string.budget_alert_near_text,
                categoryCapPercent(progress, budget).coerceAtMost(BUDGET_ALERT_REACHED_ID),
                numberFormat(context, budget, currency),
            )
        }

        val payload = NotificationRoute.payload(
            kind = NotificationRoute.Kind.BUDGET_ALERT,
            title = title,
            text = text,
            details = listOf(
                context.getString(R.string.notification_detail_budget_used) to
                    numberFormat(context, progress, currency),
                context.getString(R.string.notification_detail_budget) to
                    numberFormat(context, budget, currency),
            ),
            actionSheet = WALLET_SHEET,
        )
        DynamicIslandController.publish(
            context = context,
            payload = payload,
            tone = if (alertId >= BUDGET_ALERT_REACHED_ID) DynamicIslandTone.ERROR else DynamicIslandTone.WARNING,
        )
        val pendingIntent = NotificationRoute.pendingIntent(
            context = context,
            requestCode = NOTIFICATION_ID,
            payload = payload,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
        notificationManager.notify(NOTIFICATION_ID, notification)
    }
}
