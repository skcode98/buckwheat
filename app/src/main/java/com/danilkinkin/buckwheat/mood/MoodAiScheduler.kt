package com.danilkinkin.buckwheat.mood

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Schedules optional local-AI mood refinement. The work only runs when experimental mood
 * tracking is on, Local AI is enabled and a model is already downloaded; it never downloads
 * anything, uses no network, and never overwrites manual moods.
 */
object MoodAiScheduler {
    private const val PREFS = "mood_ai_refinement_settings"
    private const val KEY_LAST_ATTEMPT = "last_attempt_ms"
    private const val NIGHTLY_WORK = "mood-ai-nightly"
    private const val CATCH_UP_WORK = "mood-ai-catch-up"

    private const val NIGHT_START_HOUR = 2
    private const val NIGHT_START_MINUTE = 30
    private const val MIN_INTERVAL_MS = 12L * 60L * 60L * 1000L

    fun onEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        if (!enabled) {
            cancel(appContext)
            return
        }
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_ATTEMPT, 0L)
            .apply()
        enqueueNightly(appContext)
        enqueueCatchUp(appContext)
    }

    fun onAppOpened(context: Context) {
        val appContext = context.applicationContext
        if (!isMoodTrackingEnabled(appContext)) return
        val lastAttempt = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_ATTEMPT, 0L)
        if (lastAttempt > 0L && System.currentTimeMillis() - lastAttempt < MIN_INTERVAL_MS) return
        enqueueCatchUp(appContext)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).apply {
            cancelUniqueWork(NIGHTLY_WORK)
            cancelUniqueWork(CATCH_UP_WORK)
        }
    }

    private fun enqueueNightly(context: Context) {
        val delayMs = millisUntilNextNightWindow()
        val request = PeriodicWorkRequestBuilder<MoodAiRefinementWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            NIGHTLY_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    private fun enqueueCatchUp(context: Context) {
        val request = OneTimeWorkRequestBuilder<MoodAiRefinementWorker>()
            .setInitialDelay(10, TimeUnit.SECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            CATCH_UP_WORK,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    private fun millisUntilNextNightWindow(): Long {
        val zone = java.time.ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        var target = now.toLocalDate().atTime(NIGHT_START_HOUR, NIGHT_START_MINUTE).atZone(zone)
        if (!target.isAfter(now)) target = target.plusDays(1)
        return Duration.between(now, target).toMillis().coerceAtLeast(60_000L)
    }

    internal fun lastAttempt(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_ATTEMPT, 0L)

    internal fun markAttempt(context: Context, at: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_ATTEMPT, at)
            .apply()
    }

    internal const val MIN_ATTEMPT_INTERVAL_MS = MIN_INTERVAL_MS
}
