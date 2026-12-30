package com.danilkinkin.buckwheat.notifications

import android.content.Context
import androidx.core.app.NotificationCompat
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.island.DynamicIslandController
import com.danilkinkin.buckwheat.island.DynamicIslandTone
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal
import java.math.RoundingMode

// Instant notification posted the moment a new spend pushes today's spending over the daily
// budget. Unlike the scheduled daily reminder this fires immediately, so the user learns of
// the overspend while it happens instead of at the configured reminder time.
object OverspendingNotifier {
    const val CHANNEL_ID = "overspending"
    const val NOTIFICATION_ID = 200

    fun notify(
        context: Context,
        dailyBudget: BigDecimal,
        spentFromDailyBudget: BigDecimal,
        currency: ExtendCurrency,
    ) {
        val amountOver = (spentFromDailyBudget - dailyBudget)
            .setScale(2, RoundingMode.HALF_EVEN)
            .stripTrailingZeros()

        val title = context.getString(R.string.overspend_notify_title)
        val text = context.getString(
            R.string.overspend_notify_text,
            numberFormat(context, amountOver, currency),
            numberFormat(context, dailyBudget, currency),
        )
        val payload = NotificationRoute.payload(
            kind = NotificationRoute.Kind.OVERSPENDING,
            title = title,
            text = text,
            details = listOf(
                context.getString(R.string.notification_detail_amount_over) to
                    numberFormat(context, amountOver, currency),
                context.getString(R.string.notification_detail_daily_budget) to
                    numberFormat(context, dailyBudget, currency),
            ),
            actionSheet = ANALYTICS_SHEET,
        )
        DynamicIslandController.publish(
            context = context,
            payload = payload,
            tone = DynamicIslandTone.WARNING,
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
