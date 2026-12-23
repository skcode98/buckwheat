package com.danilkinkin.buckwheat.agent.insights

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.danilkinkin.buckwheat.MainActivity
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.tools.toLocalDate
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.notifications.NotificationRoute
import com.danilkinkin.buckwheat.patterns.PATTERN_INSIGHTS_SHEET
import com.danilkinkin.buckwheat.di.DatabaseModule
import com.danilkinkin.buckwheat.di.budgetStoreKey
import com.danilkinkin.buckwheat.di.finishPeriodDateStoreKey
import com.danilkinkin.buckwheat.di.startPeriodDateStoreKey
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException 
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.concurrent.TimeUnit

// Weekly on-device digest (roadmap: proactive insights). Runs the same deterministic
// InsightsEngine as the in-chat insights card; no model inference happens here.
@EntryPoint
@InstallIn(SingletonComponent::class)
interface InsightsDbEntryPoint {
    fun database(): DatabaseModule
}

class InsightsWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val appContext = applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                appContext, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }
        return try {
            // Hilt singleton DB via EntryPoint — calling AppModule.provideYourDatabase
            // directly opened a SECOND Room instance on the same file (locking risk).
            val db = EntryPointAccessors.fromApplication(
                appContext,
                InsightsDbEntryPoint::class.java,
            ).database()
            run {
                val transactions = db.transactionDao().getAllNow()
                val period = db.budgetPeriodDao().getAllNow().firstOrNull()
                // Active period dates/budget live in DataStore prefs; the periods table
                // only holds archived periods, so prefer prefs and fall back to it.
                val prefs = appContext.budgetDataStore.data.first()
                val budget = prefs[budgetStoreKey]?.toBigDecimalOrNull() ?: period?.budget
                val periodStart = prefs[startPeriodDateStoreKey]
                    ?.let { java.util.Date(it).toLocalDate() }
                    ?: period?.startDate?.toLocalDate()
                val periodFinish = prefs[finishPeriodDateStoreKey]
                    ?.let { java.util.Date(it).toLocalDate() }
                    ?: period?.finishDate?.toLocalDate()
                val insights = InsightsEngine.buildAll(
                    transactions,
                    budget,
                    periodStart,
                    LocalDate.now(),
                    periodFinish,
                )
                val first = insights.firstOrNull()
                if (first != null) {
                    notifyInsight(appContext, first, insights.size)
                }
                Result.success()
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Log.w("InsightsWorker", "Insight run failed", e)
            Result.retry()
        }
    }

    private fun notifyInsight(context: Context, first: Insight, count: Int) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.insights_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
            )
        }
        val body = if (count > 1) {
            context.getString(R.string.insights_more_in_app, first.body, count - 1)
        } else {
            first.body
        }
        val pendingIntent = NotificationRoute.pendingIntent(
            context = context,
            requestCode = NOTIFICATION_ID,
            payload = NotificationRoute.payload(
                kind = NotificationRoute.Kind.AI_INSIGHT,
                title = first.title,
                text = body,
                actionSheet = PATTERN_INSIGHTS_SHEET,
            ),
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(first.title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val CHANNEL_ID = "local_ai_insights"
        private const val NOTIFICATION_ID = 1007
        private const val UNIQUE_WORK_NAME = "weekly-insights"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<InsightsWorker>(7, TimeUnit.DAYS)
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
