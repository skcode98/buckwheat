package com.danilkinkin.buckwheat.capture

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.danilkinkin.buckwheat.MainActivity
import com.danilkinkin.buckwheat.R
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
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_PENDING_CAPTURES, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(context.getString(R.string.pending_capture_notify_title))
            .setContentText(
                context.getString(
                    R.string.pending_capture_notify_text,
                    amount.toPlainString(),
                    merchant,
                ),
            )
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
