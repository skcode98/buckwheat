package com.danilkinkin.buckwheat.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import android.util.Log
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.dao.RecurringDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.isDueForReminder
import com.danilkinkin.buckwheat.data.entities.resolvedNextPaymentDate
import com.danilkinkin.buckwheat.di.currencyStoreKey
import com.danilkinkin.buckwheat.di.recurringAlertHourStoreKey
import com.danilkinkin.buckwheat.di.recurringAlertMinuteStoreKey
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.settings.RECURRING_PAYMENTS_SHEET
import com.danilkinkin.buckwheat.util.roundToDay
import com.danilkinkin.buckwheat.util.toLocalDate
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

// Daily alert listing recurring payments that are due or overdue. Uses the same
// one-shot setWindow + re-arm pattern as the daily budget reminder, and reads the
// recurring templates from Room.
@AndroidEntryPoint
class RecurringPaymentAlertReceiver : BroadcastReceiver() {
    @Inject
    lateinit var recurringDao: RecurringDao

    @Inject
    lateinit var transactionDao: TransactionDao

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != RecurringPaymentAlertScheduler.ACTION_RECURRING_ALERT) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                postDuePaymentAlert(context)
                rearmNextDay(context)
            } catch (e: Exception) {
                Log.e("RecurringAlertReceiver", "Receiver failed", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun rearmNextDay(context: Context) {
        val prefs = context.settingsDataStore.data.first()
        val hour = prefs[recurringAlertHourStoreKey] ?: com.danilkinkin.buckwheat.di.RECURRING_ALERT_DEFAULT_HOUR
        val minute = prefs[recurringAlertMinuteStoreKey] ?: com.danilkinkin.buckwheat.di.RECURRING_ALERT_DEFAULT_MINUTE
        RecurringPaymentAlertScheduler.schedule(context, hour, minute)
    }

    private suspend fun postDuePaymentAlert(context: Context) {
        val today = roundToDay(Calendar.getInstance().time)
        val todayDate = today.toLocalDate()
        // Due AND overdue: a missed cycle must keep reminding until it is recorded or
        // the template is hidden. Legacy rows without a stored date keep the exact
        // day-of-month behaviour.
        val dueTemplates = recurringDao.getAllNow()
            .filter { it.isEffectivelyActive }
            .filter { it.isDueForReminder(todayDate) }
            .sortedBy { it.resolvedNextPaymentDate(todayDate) }
            .let { filterAlreadyRecorded(it, transactionDao.getAllNow(), today) }
        if (dueTemplates.isEmpty()) return

        val anyOverdue = dueTemplates.any {
            it.nextPaymentDate?.toLocalDate()?.isBefore(todayDate) == true
        }

        val currency = context.budgetDataStore.data.first()[currencyStoreKey]
            ?.let { ExtendCurrency.getInstance(it) }
            ?: ExtendCurrency.none()

        val title = context.getString(
            if (anyOverdue) R.string.recurring_due_notification_title_overdue
            else R.string.recurring_due_notification_title
        )
        val body = buildRecurringDueText(context, dueTemplates, currency, todayDate)
        val pendingIntent = NotificationRoute.pendingIntent(
            context = context,
            requestCode = RecurringPaymentAlertScheduler.NOTIFICATION_ID,
            payload = NotificationRoute.payload(
                kind = NotificationRoute.Kind.RECURRING_DUE,
                title = title,
                text = body,
                details = listOf(
                    context.getString(R.string.notification_detail_due_payments) to
                        dueTemplates.size.toString(),
                ),
                actionSheet = RECURRING_PAYMENTS_SHEET,
            ),
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
        notificationManager.notify(RecurringPaymentAlertScheduler.NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "recurring_due"
    }
}
