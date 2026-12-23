package com.danilkinkin.buckwheat.capture

import android.content.Context
import androidx.core.app.NotificationCompat
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.notifications.NotificationRoute
import java.math.BigDecimal

/**
 * Posts the "spend detected, review it" notification for a newly stored pending capture.
 * Tapping it opens the app with [EXTRA_OPEN_PENDING_CAPTURES] set so MainActivity can
 * route straight to the pending-captures sheet.
 */
object PendingCaptureNotifier {
    const val CHANNEL_ID = "money_capture"
    const val NOTIFICATION_ID = 210
    const val EXTRA_OPEN_PENDING_CAPTURES = "open_pending_captures"

    fun notify(context: Context, amount: BigDecimal, merchant: String) {
        val title = context.getString(R.string.pending_capture_notify_title)
        val text = context.getString(
            R.string.pending_capture_notify_text,
            amount.toPlainString(),
            merchant,
        )
        val pendingIntent = NotificationRoute.pendingIntent(
            context = context,
            requestCode = NOTIFICATION_ID,
            payload = NotificationRoute.payload(
                kind = NotificationRoute.Kind.PENDING_CAPTURE,
                title = title,
                text = text,
                details = listOf(
                    context.getString(R.string.notification_detail_amount) to amount.toPlainString(),
                    context.getString(R.string.notification_detail_merchant) to merchant,
                ),
                actionSheet = PENDING_CAPTURES_SHEET,
            ),
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            // Amount/merchant must never show on the lock screen.
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
        notificationManager.notify(NOTIFICATION_ID, notification)
    }
}
