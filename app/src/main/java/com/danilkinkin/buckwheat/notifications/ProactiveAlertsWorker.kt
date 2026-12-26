package com.danilkinkin.buckwheat.notifications

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.danilkinkin.buckwheat.agent.model.ModelCatalog
import com.danilkinkin.buckwheat.agent.model.ModelStore
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.di.blurRecentsAmounts
import com.danilkinkin.buckwheat.settings.ACCOUNTS_SHEET
import com.danilkinkin.buckwheat.settings.cardReminderDue
import com.danilkinkin.buckwheat.util.AMOUNT_MASK
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.resolvedNextPaymentDate
import com.danilkinkin.buckwheat.di.DatabaseModule
import com.danilkinkin.buckwheat.di.budgetStoreKey
import com.danilkinkin.buckwheat.di.currencyStoreKey
import com.danilkinkin.buckwheat.di.finishPeriodDateStoreKey
import com.danilkinkin.buckwheat.di.localAiModelIdStoreKey
import com.danilkinkin.buckwheat.di.lastBackupAtStoreKey
import com.danilkinkin.buckwheat.di.startPeriodDateStoreKey
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.util.effectiveMoneyGrouping
import com.danilkinkin.buckwheat.util.formatMoneyNumber
import com.danilkinkin.buckwheat.util.toLocalDate
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

// Daily sweep for the "smart" reminders that do not map to one instant event. Each
// condition is independent and best effort: one failing check never stops the others,
// and the worker always reports success so a transient problem does not turn into a
// retry storm - the next daily run checks again. Anti-spam markers live in a plain
// SharedPreferences file, not DataStore, because they are internal bookkeeping.
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ProactiveAlertsDbEntryPoint {
    fun database(): DatabaseModule
}

class ProactiveAlertsWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        val markers = context.getSharedPreferences(MARKERS_PREFS, Context.MODE_PRIVATE)
        val db = runCatching {
            EntryPointAccessors.fromApplication(
                context,
                ProactiveAlertsDbEntryPoint::class.java,
            ).database()
        }.onFailure { Log.w(TAG, "Database unavailable", it) }.getOrNull()

        runCatching { checkPeriodStarted(context, markers) }
            .onFailure { Log.w(TAG, "Period check failed", it) }

        if (db != null) {
            runCatching { checkCardDates(context, db, markers) }
                .onFailure { Log.w(TAG, "Card date check failed", it) }
            runCatching { checkRecurringTomorrow(context, db, markers) }
                .onFailure { Log.w(TAG, "Recurring check failed", it) }
            runCatching { checkSavingsMilestones(context, db, markers) }
                .onFailure { Log.w(TAG, "Savings check failed", it) }
            runCatching { checkNoSpendStreak(context, db, markers) }
                .onFailure { Log.w(TAG, "Streak check failed", it) }
        }

        runCatching { checkModelHints(context, markers) }
            .onFailure { Log.w(TAG, "Model check failed", it) }

        runCatching { checkBackupReminder(context, markers) }
            .onFailure { Log.w(TAG, "Backup check failed", it) }

        return Result.success()
    }

    // New budget period: notify once per distinct start date. The first observed
    // period is only recorded, never announced - it is not "new" to the user.
    private suspend fun checkPeriodStarted(context: Context, markers: SharedPreferences) {
        val prefs = context.budgetDataStore.data.first()
        val start = prefs[startPeriodDateStoreKey] ?: return
        val finish = prefs[finishPeriodDateStoreKey] ?: return
        val budget = prefs[budgetStoreKey]?.toBigDecimalOrNull() ?: return
        if (budget <= BigDecimal.ZERO) return
        // A pre-scheduled period is not "started" yet; leave the marker alone so the
        // real start day still announces it.
        if (start > System.currentTimeMillis()) return

        val last = markers.getLong(KEY_PERIOD_START, 0L)
        if (last == start) return
        markers.edit().putLong(KEY_PERIOD_START, start).apply()
        if (last == 0L) return

        ProactiveAlerts.periodStarted(
            context = context,
            budgetText = if (blurRecentsAmounts(context.settingsDataStore.data.first())) AMOUNT_MASK
                else moneyText(budget, prefs[currencyStoreKey]),
            finishText = dateText(finish),
        )
    }

    private suspend fun checkCardDates(context: Context, db: DatabaseModule, markers: SharedPreferences) {
        val tomorrow = LocalDate.now().plusDays(1)
        val marker = "card_due_date"
        if (markers.getString(marker, null) == tomorrow.toString()) return
        val prefs = context.settingsDataStore.data.first()
        val due = db.accountDao().getAllNow().any {
            !it.archived && it.type == AccountType.CARD && cardReminderDue(it, prefs, tomorrow)
        }
        if (!due) return
        ProactiveAlerts.post(context, NotificationIds.PROACTIVE_CARD_DUE, NotificationRoute.payload(
            kind = NotificationRoute.Kind.GENERIC,
            title = context.getString(R.string.card_due_title),
            text = context.getString(R.string.card_due_text),
            actionSheet = ACCOUNTS_SHEET,
        ))
        markers.edit().putString(marker, tomorrow.toString()).apply()
    }

    // Recurring payments due tomorrow (same Room templates the due-alert receiver
    // reads). One notification per calendar day, however many templates match.
    private suspend fun checkRecurringTomorrow(
        context: Context,
        db: DatabaseModule,
        markers: SharedPreferences,
    ) {
        val today = LocalDate.now()
        if (context.settingsDataStore.data.first()[com.danilkinkin.buckwheat.di.nextDayReminderKey] == false) return
        val tomorrow = today.plusDays(1)
        val count = db.recurringDao().getAllNow()
            .filter { it.isEffectivelyActive }
            .count { it.resolvedNextPaymentDate(today) == tomorrow }
        if (count == 0) return

        val day = today.toString()
        if (markers.getString(KEY_RECURRING_DAY, null) == day) return
        ProactiveAlerts.recurringDueTomorrow(context, count)
        markers.edit().putString(KEY_RECURRING_DAY, day).apply()
    }

    // Savings milestones (25/50/75/100). Per goal we remember the highest milestone
    // already handled; a goal seen for the first time is recorded silently, so an old
    // goal does not fire a burst of notifications on the first run.
    private suspend fun checkSavingsMilestones(
        context: Context,
        db: DatabaseModule,
        markers: SharedPreferences,
    ) {
        db.savingsGoalDao().getAllNow().forEach { goal ->
            if (goal.targetAmount <= BigDecimal.ZERO) return@forEach
            val percent = goal.currentAmount
                .multiply(BigDecimal(100))
                .divide(goal.targetAmount, 0, RoundingMode.DOWN)
                .toInt()
            val milestone = SAVINGS_MILESTONES.lastOrNull { it <= percent } ?: return@forEach

            val key = "goal_milestone_${goal.id}"
            val last = markers.getInt(key, 0)
            if (milestone == last) return@forEach
            markers.edit().putInt(key, milestone).apply()
            // First sighting (last == 0) and a drop after a withdrawal are recorded
            // silently; only a real upward crossing is announced.
            if (last == 0 || milestone < last) return@forEach
            ProactiveAlerts.savingsMilestone(context, goal.id, goal.name, milestone)
        }
    }

    // No-spend streak: full days since the newest SPENT row, announced only at the
    // documented milestones. Archived periods are a lower bound: when the newest
    // archived period ends after the newest live spend, its finish date is the last
    // moment a spend can be proven, so the streak starts there (never overcounts).
    private suspend fun checkNoSpendStreak(
        context: Context,
        db: DatabaseModule,
        markers: SharedPreferences,
    ) {
        val lastSpent = db.transactionDao().getAllNow()
            .asSequence()
            .filter { it.type == TransactionType.SPENT }
            .map { it.date.toLocalDate() }
            .maxOrNull()
        val archivedBoundary = db.budgetPeriodDao().getAllNow()
            .mapNotNull { it.actualFinishDate ?: it.finishDate }
            .maxOrNull()?.toLocalDate()
        val streakStart = listOfNotNull(lastSpent, archivedBoundary).maxOrNull() ?: return
        val days = ChronoUnit.DAYS.between(streakStart, LocalDate.now()).toInt()
        if (days < STREAK_MILESTONES.first()) {
            if (markers.getInt(KEY_STREAK, 0) != 0) {
                markers.edit().putInt(KEY_STREAK, 0).apply()
            }
            return
        }

        val milestone = STREAK_MILESTONES.lastOrNull { it <= days } ?: return
        if (markers.getInt(KEY_STREAK, 0) >= milestone) return
        ProactiveAlerts.noSpendStreak(context, days)
        markers.edit().putInt(KEY_STREAK, milestone).apply()
    }

    // Local AI hints, at most one per day: the selected model file is gone while
    // another model is installed, or free storage cannot fit 1.5x the smallest
    // remaining catalog model. Both stay silent when no model is installed at all.
    private suspend fun checkModelHints(context: Context, markers: SharedPreferences) {
        val today = LocalDate.now().toString()
        if (markers.getString(KEY_MODEL_DAY, null) == today) return

        val modelStore = ModelStore(context)
        val installed = modelStore.installedModels()
        if (installed.isEmpty()) return

        val selectedId = context.settingsDataStore.data.first()[localAiModelIdStoreKey]
            .orEmpty()
        val selected = selectedId.takeIf { it.isNotBlank() }?.let { ModelCatalog.byId(it) }
        if (selected != null && !modelStore.isInstalled(selected)) {
            ProactiveAlerts.modelUpdateAvailable(context, selected.displayName)
            markers.edit().putString(KEY_MODEL_DAY, today).apply()
            return
        }

        val free = StatFs(context.filesDir.absolutePath).availableBytes
        val nextModel = ModelCatalog.all
            .filterNot { candidate -> installed.any { it.id == candidate.id } }
            .minByOrNull { it.sizeBytes } ?: return
        val needed = nextModel.sizeBytes + nextModel.sizeBytes / 2
        if (free >= needed) return

        ProactiveAlerts.lowStorage(context, humanSize(needed), humanSize(free))
        markers.edit().putString(KEY_MODEL_DAY, today).apply()
    }

    // Backup nudge: only after a backup exists. Reminds at most once a week while the
    // newest backup is older than the window; a fresh backup naturally silences it.
    private suspend fun checkBackupReminder(context: Context, markers: SharedPreferences) {
        val lastBackup = context.settingsDataStore.data.first()[lastBackupAtStoreKey] ?: return
        val backupDate = java.time.Instant.ofEpochMilli(lastBackup)
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalDate()
        val days = ChronoUnit.DAYS.between(backupDate, LocalDate.now()).toInt()
        if (days < BACKUP_REMINDER_DAYS) return

        val now = System.currentTimeMillis()
        if (now - markers.getLong(KEY_BACKUP_AT, 0L) < BACKUP_REMINDER_INTERVAL_MS) return
        ProactiveAlerts.backupReminder(context, days)
        markers.edit().putLong(KEY_BACKUP_AT, now).apply()
    }

    private fun moneyText(value: BigDecimal, currencyCode: String?): String {
        val number = formatMoneyNumber(value, effectiveMoneyGrouping(null))
        val symbol = currencyCode?.let { code ->
            runCatching { Currency.getInstance(code).getSymbol(Locale.getDefault()) }.getOrNull()
        }.orEmpty()
        return if (symbol.isBlank()) number else "$symbol$number"
    }

    private fun dateText(millis: Long): String =
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))

    private fun humanSize(bytes: Long): String {
        val units = arrayOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return String.format(Locale.getDefault(), "%.1f %s", value, units[unit])
    }

    companion object {
        private const val TAG = "ProactiveAlertsWorker"
        private const val UNIQUE_WORK_NAME = "proactive-alerts"
        private const val MARKERS_PREFS = "proactive_alerts_alerts"
        private const val KEY_PERIOD_START = "period_start"
        private const val KEY_RECURRING_DAY = "recurring_day"
        private const val KEY_STREAK = "no_spend_streak"
        private const val KEY_MODEL_DAY = "model_hint_day"
        private const val KEY_BACKUP_AT = "backup_at"
        private const val BACKUP_REMINDER_DAYS = 14
        private const val BACKUP_REMINDER_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000
        private val SAVINGS_MILESTONES = listOf(25, 50, 75, 100)
        private val STREAK_MILESTONES = listOf(3, 7, 14, 30, 50, 100)

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<ProactiveAlertsWorker>(1, TimeUnit.DAYS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
