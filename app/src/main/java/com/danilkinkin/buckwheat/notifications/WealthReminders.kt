package com.danilkinkin.buckwheat.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.danilkinkin.buckwheat.wealth.Entry
import com.danilkinkin.buckwheat.wealth.Group
import com.danilkinkin.buckwheat.wealth.obligations
import java.time.LocalDate
import java.time.YearMonth
import java.util.Calendar

private const val PREF_FILE = "wealth-reminders"
private const val KEY_ENABLED = "enabled"
private const val KEY_LEAD_DAYS = "leadDays"
private const val KEY_EXPERIMENTAL = "experimental_enabled"
private const val KEY_HOUR = "hour"
private const val KEY_NOTIFY_PAYMENTS = "notify_payments"
private const val KEY_NOTIFY_MONTH_CLOSE = "notify_month_close"
internal val LEAD_DAYS = listOf(1, 3, 7)
internal val REMINDER_HOURS = listOf(8, 9, 12, 18, 20)

internal data class ReminderPrefs(
    val enabled: Boolean = false,
    val leadDays: Int = LEAD_DAYS.first(),
    val hour: Int = 9,
    val notifyPayments: Boolean = true,
    val notifyMonthClose: Boolean = true,
)

internal fun reminderPrefs(context: Context) =
    context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)

internal fun loadReminderPrefs(context: Context): ReminderPrefs {
    val prefs = reminderPrefs(context)
    val leadDays = prefs.getInt(KEY_LEAD_DAYS, LEAD_DAYS.first())
    val hour = prefs.getInt(KEY_HOUR, 9)
    return ReminderPrefs(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        leadDays = if (leadDays in LEAD_DAYS) leadDays else LEAD_DAYS.first(),
        hour = if (hour in REMINDER_HOURS) hour else 9,
        notifyPayments = prefs.getBoolean(KEY_NOTIFY_PAYMENTS, true),
        notifyMonthClose = prefs.getBoolean(KEY_NOTIFY_MONTH_CLOSE, true),
    )
}

internal fun loadExperimentalEnabled(context: Context): Boolean =
    reminderPrefs(context).getBoolean(KEY_EXPERIMENTAL, false)

internal fun saveExperimentalEnabled(context: Context, enabled: Boolean) {
    reminderPrefs(context).edit().putBoolean(KEY_EXPERIMENTAL, enabled).apply()
}

internal fun saveReminderPrefs(context: Context, prefs: ReminderPrefs) {
    reminderPrefs(context).edit()
        .putBoolean(KEY_ENABLED, prefs.enabled)
        .putInt(KEY_LEAD_DAYS, prefs.leadDays.coerceIn(LEAD_DAYS.first(), LEAD_DAYS.last()))
        .putInt(KEY_HOUR, if (prefs.hour in REMINDER_HOURS) prefs.hour else 9)
        .putBoolean(KEY_NOTIFY_PAYMENTS, prefs.notifyPayments)
        .putBoolean(KEY_NOTIFY_MONTH_CLOSE, prefs.notifyMonthClose)
        .apply()
}

/**
 * Returns paymentCount (unpaid obligations due <= today + leadDays, including overdue)
 * and monthClose flag (last 3 days of month, current month not closed and has rows).
 */
internal fun wealthReminderSummary(
    rows: List<Entry>,
    closed: Set<YearMonth>,
    today: LocalDate,
    leadDays: Int
): Pair<Int, Boolean> {
    val safeLead = leadDays.coerceIn(1, 7)
    val paymentCount = obligations(rows).count { item ->
        val due = item.due ?: return@count false
        !due.isAfter(today.plusDays(safeLead.toLong()))
    }
    val month = YearMonth.from(today)
    val monthClose = today.dayOfMonth > month.lengthOfMonth() - 3 &&
        month !in closed &&
        rows.any { it.month == month }
    return paymentCount to monthClose
}

internal fun scheduleWealthReminder(context: Context, enabled: Boolean, hour: Int = 9) {
    val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(context, WealthReminderReceiver::class.java).setPackage(context.packageName)
    val pending = PendingIntent.getBroadcast(
        context, 0x7E57, intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    manager.cancel(pending)
    if (!enabled) return
    val now = System.currentTimeMillis()
    val calendar = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, if (hour in REMINDER_HOURS) hour else 9)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    var trigger = calendar.timeInMillis
    if (trigger <= now) trigger += AlarmManager.INTERVAL_DAY
    manager.setWindow(AlarmManager.RTC_WAKEUP, trigger, 10 * 60 * 1000L, pending)
}
