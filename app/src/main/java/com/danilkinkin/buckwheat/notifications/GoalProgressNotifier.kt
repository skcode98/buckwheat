package com.danilkinkin.buckwheat.notifications

import android.content.Context
import androidx.core.app.NotificationCompat
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.island.DynamicIslandController
import com.danilkinkin.buckwheat.island.DynamicIslandTone
import com.danilkinkin.buckwheat.settings.GOALS_SHEET
import com.danilkinkin.buckwheat.settings.GoalNudgeMessage

// Posted right when a savings goal crosses a progress milestone during allocation, so the
// user gets an immediate nudge instead of having to open the Goals sheet.
object GoalProgressNotifier {
    const val CHANNEL_ID = "goal_progress"
    const val NOTIFICATION_ID = 104

    fun notify(context: Context, message: GoalNudgeMessage) {
        val payload = NotificationRoute.payload(
            kind = NotificationRoute.Kind.GOAL_PROGRESS,
            title = message.title,
            text = message.text,
            actionSheet = GOALS_SHEET,
        )
        DynamicIslandController.publish(
            context = context,
            payload = payload,
            tone = DynamicIslandTone.SUCCESS,
        )
        val pendingIntent = NotificationRoute.pendingIntent(
            context = context,
            requestCode = NOTIFICATION_ID,
            payload = payload,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(message.title)
            .setContentText(message.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.text))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
        notificationManager.notify(NOTIFICATION_ID, notification)
    }
}
