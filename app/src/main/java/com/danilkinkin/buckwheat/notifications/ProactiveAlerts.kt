package com.danilkinkin.buckwheat.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.agent.settings.LOCAL_AI_SETTINGS_SHEET
import com.danilkinkin.buckwheat.capture.PENDING_CAPTURES_SHEET
import com.danilkinkin.buckwheat.settings.GOALS_SHEET
import com.danilkinkin.buckwheat.settings.RECURRING_PAYMENTS_SHEET

// "Smart" notifications that are not tied to one instant event (period start, a
// subscription due tomorrow, unreviewed captures, a goal milestone, a no-spend
// streak). ProactiveAlertsWorker decides *when* each one fires and keeps the
// anti-spam markers; this object only owns the channel and the rendering.
object ProactiveAlerts {
    const val CHANNEL_ID = "proactive_alerts"

    private const val ID_PERIOD_STARTED = NotificationIds.PROACTIVE_PERIOD_STARTED
    private const val ID_RECURRING_TOMORROW = NotificationIds.PROACTIVE_RECURRING_TOMORROW
    private const val ID_BACKUP_REMINDER = NotificationIds.PROACTIVE_BACKUP_REMINDER
    private const val ID_PENDING_CAPTURES = NotificationIds.PROACTIVE_PENDING_CAPTURES
    private const val ID_NO_SPEND_STREAK = NotificationIds.PROACTIVE_NO_SPEND_STREAK
    private const val ID_MODEL_MISSING = 1107
    private const val ID_LOW_STORAGE = 1108

    fun post(context: Context, notificationId: Int, payload: NotificationRoute.Payload) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.proactive_alerts_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
            )
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(payload.title)
            .setContentText(payload.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(payload.text))
            .setContentIntent(NotificationRoute.pendingIntent(context, notificationId, payload))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(notificationId, notification)
    }

    fun periodStarted(context: Context, budgetText: String, finishText: String) {
        post(
            context,
            ID_PERIOD_STARTED,
            NotificationRoute.payload(
                kind = NotificationRoute.Kind.BUDGET_ALERT,
                title = context.getString(R.string.proactive_period_started_title),
                text = context.getString(
                    R.string.proactive_period_started_text, budgetText, finishText
                ),
                details = listOf(
                    context.getString(R.string.notification_detail_budget) to budgetText,
                    context.getString(R.string.proactive_detail_until) to finishText,
                ),
                actionSheet = ANALYTICS_SHEET,
            ),
        )
    }

    fun recurringDueTomorrow(context: Context, count: Int) {
        post(
            context,
            ID_RECURRING_TOMORROW,
            NotificationRoute.payload(
                kind = NotificationRoute.Kind.RECURRING_DUE,
                title = context.getString(R.string.proactive_recurring_tomorrow_title),
                text = context.getString(R.string.proactive_recurring_tomorrow_text, count),
                details = listOf(
                    context.getString(R.string.notification_detail_due_payments) to
                        count.toString(),
                ),
                actionSheet = RECURRING_PAYMENTS_SHEET,
            ),
        )
    }

    fun backupReminder(context: Context, days: Int) {
        post(
            context,
            ID_BACKUP_REMINDER,
            NotificationRoute.payload(
                kind = NotificationRoute.Kind.GENERIC,
                title = context.getString(R.string.proactive_backup_title),
                text = context.getString(R.string.proactive_backup_text, days),
            ),
        )
    }

    fun pendingCaptures(context: Context, count: Int) {
        post(
            context,
            ID_PENDING_CAPTURES,
            NotificationRoute.payload(
                kind = NotificationRoute.Kind.PENDING_CAPTURE,
                title = context.getString(R.string.proactive_pending_captures_title),
                text = context.getString(R.string.proactive_pending_captures_text, count),
                actionSheet = PENDING_CAPTURES_SHEET,
            ),
        )
    }

    fun savingsMilestone(context: Context, goalId: Long, goalName: String, percent: Int) {
        val notificationId = NotificationIds.PROACTIVE_SAVINGS_MILESTONE_BASE +
            (goalId % NotificationIds.PROACTIVE_SAVINGS_MILESTONE_RANGE).toInt()
        post(
            context,
            notificationId,
            NotificationRoute.payload(
                kind = NotificationRoute.Kind.AI_INSIGHT,
                title = context.getString(R.string.proactive_savings_title),
                text = context.getString(R.string.proactive_savings_text, goalName, percent),
                actionSheet = GOALS_SHEET,
            ),
        )
    }

    fun noSpendStreak(context: Context, days: Int) {
        post(
            context,
            ID_NO_SPEND_STREAK,
            NotificationRoute.payload(
                kind = NotificationRoute.Kind.AI_INSIGHT,
                title = context.getString(R.string.proactive_streak_title),
                text = context.getString(R.string.proactive_streak_text, days),
                actionSheet = ANALYTICS_SHEET,
            ),
        )
    }

    fun modelUpdateAvailable(context: Context, modelName: String) {
        post(
            context,
            ID_MODEL_MISSING,
            NotificationRoute.payload(
                kind = NotificationRoute.Kind.MODEL_DOWNLOAD,
                title = context.getString(R.string.proactive_model_missing_title),
                text = context.getString(R.string.proactive_model_missing_text, modelName),
                actionSheet = LOCAL_AI_SETTINGS_SHEET,
            ),
        )
    }

    fun lowStorage(context: Context, neededText: String, availableText: String) {
        post(
            context,
            ID_LOW_STORAGE,
            NotificationRoute.payload(
                kind = NotificationRoute.Kind.MODEL_DOWNLOAD,
                title = context.getString(R.string.proactive_low_storage_title),
                text = context.getString(
                    R.string.proactive_low_storage_text, neededText, availableText
                ),
                details = listOf(
                    context.getString(R.string.proactive_detail_needed) to neededText,
                    context.getString(R.string.proactive_detail_available) to availableText,
                ),
                actionSheet = LOCAL_AI_SETTINGS_SHEET,
            ),
        )
    }
}
