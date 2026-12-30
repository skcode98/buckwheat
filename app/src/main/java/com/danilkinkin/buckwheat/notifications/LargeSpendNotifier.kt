package com.danilkinkin.buckwheat.notifications

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.island.DynamicIslandController
import com.danilkinkin.buckwheat.island.DynamicIslandTone
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal
import java.time.LocalDate

// A single spend that eats a large share of the period budget deserves a heads-up even
// though it is still within budget. At most one per day: importing many big rows must
// not turn into a notification storm.
object LargeSpendNotifier {
    const val NOTIFICATION_ID = 5001
    const val MIN_BUDGET_PERCENT = 25

    private const val PREFS = "large_spend_alert"
    private const val KEY_LAST_DAY = "last_day"

    fun notifyIfLargeSpend(
        context: Context,
        amount: BigDecimal,
        currency: ExtendCurrency,
        comment: String?,
        percentOfBudget: Int,
    ) {
        if (amount <= BigDecimal.ZERO || percentOfBudget < MIN_BUDGET_PERCENT) return
        if (!markToday(context)) return

        val amountText = numberFormat(context, amount, currency = currency)
        val text = context.getString(R.string.large_spend_notify_text, amountText, percentOfBudget)
        val details = buildList {
            add(context.getString(R.string.notification_detail_amount) to amountText)
            comment?.trim()?.takeIf { it.isNotEmpty() }?.let {
                add(context.getString(R.string.notification_detail_merchant) to it)
            }
            add(context.getString(R.string.notification_detail_budget) to "$percentOfBudget%")
        }
        val payload = NotificationRoute.payload(
            kind = NotificationRoute.Kind.BUDGET_ALERT,
            title = context.getString(R.string.large_spend_notify_title),
            text = text,
            details = details,
            actionSheet = ANALYTICS_SHEET,
        )
        DynamicIslandController.publish(
            context = context,
            payload = payload,
            tone = DynamicIslandTone.WARNING,
        )
        val notification = NotificationCompat.Builder(context, BudgetAlertNotifier.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(payload.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(NotificationRoute.pendingIntent(context, NOTIFICATION_ID, payload))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun markToday(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = LocalDate.now().toEpochDay()
        if (prefs.getLong(KEY_LAST_DAY, Long.MIN_VALUE) == today) return false
        prefs.edit().putLong(KEY_LAST_DAY, today).apply()
        return true
    }
}
