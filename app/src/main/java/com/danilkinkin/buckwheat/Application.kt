package com.danilkinkin.buckwheat

import com.danilkinkin.buckwheat.di.blurRecentsAmounts
import com.danilkinkin.buckwheat.di.privateModeAtLaunch
import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.danilkinkin.buckwheat.notifications.DailyBudgetReminderReceiver
import com.danilkinkin.buckwheat.notifications.BudgetAlertNotifier
import com.danilkinkin.buckwheat.notifications.CategoryCapNotifier
import com.danilkinkin.buckwheat.notifications.GoalProgressNotifier
import com.danilkinkin.buckwheat.notifications.LocalAiNotifier
import com.danilkinkin.buckwheat.notifications.ProactiveAlerts
import com.danilkinkin.buckwheat.notifications.ProactiveAlertsWorker
import com.danilkinkin.buckwheat.notifications.OnTrackAlertReceiver
import com.danilkinkin.buckwheat.notifications.OverspendingNotifier
import com.danilkinkin.buckwheat.notifications.RecurringPaymentAlertReceiver
import com.danilkinkin.buckwheat.notifications.AutoExportReceiver
import com.danilkinkin.buckwheat.notifications.PeriodFinishReceiver
import com.danilkinkin.buckwheat.notifications.SpendDigestReceiver
import com.danilkinkin.buckwheat.util.AppFeedback
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import com.danilkinkin.buckwheat.util.parseMoneyFormatConfig
import com.danilkinkin.buckwheat.widget.extend.ExtendWidgetReceiver
import com.danilkinkin.buckwheat.widget.minimal.MinimalWidgetReceiver
import com.danilkinkin.buckwheat.widget.voice.VoiceWidgetReceiver
import com.danilkinkin.buckwheat.widget.category.CategoryWidgetReceiver
import com.danilkinkin.buckwheat.widget.WidgetRefreshScheduler
import androidx.work.Configuration
import com.danilkinkin.buckwheat.widget.voice.VoiceWidgetNotifications
import com.danilkinkin.buckwheat.di.roundValuesStoreKey
import com.danilkinkin.buckwheat.di.moneyFormatDecimalsStoreKey
import com.danilkinkin.buckwheat.di.moneyFormatGroupingStoreKey
import com.danilkinkin.buckwheat.di.moneyFormatStyleStoreKey
import com.danilkinkin.buckwheat.di.moneyFormatSymbolPositionStoreKey
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.billbreakdown.data.BillRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class Application : Application(), Configuration.Provider {
    @Inject lateinit var spendsRepository: SpendsRepository
    @Inject lateinit var billRepository: BillRepository

    private val configScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // WorkManager 2.9 (pulled in by LiteRT-LM) turned Configuration.Provider into a
    // Kotlin property; overriding the property keeps the default configuration.
    override val workManagerConfiguration: Configuration = Configuration.Builder().build()
    override fun onCreate() {
        CrashLogger.install(this)

        super.onCreate()

        // Sound + vibration feedback engine. Everything it plays is gated by the
        // Settings > Feedback switches, which it keeps in sync from DataStore itself.
        AppFeedback.init(this)

        // Keep amounts private until the saved preference is available.
        NumberDisplayConfig.maskAmounts = true
        NumberDisplayConfig.customNumberFormat =
            com.danilkinkin.buckwheat.tools.ToolsStore.extras(this).customNumberFormat.trim()
        configScope.launch {
            val prefs = settingsDataStore.data.first()
            if (privateModeAtLaunch(prefs) && !blurRecentsAmounts(prefs)) {
                settingsDataStore.edit { it[com.danilkinkin.buckwheat.di.blurRecentsAmountsStoreKey] = true }
            }
        }
        configScope.launch {
            settingsDataStore.data
                .map { blurRecentsAmounts(it) }
                .distinctUntilChanged()
                .collect { hidden ->
                    NumberDisplayConfig.maskAmounts = hidden
                    if (hidden) {
                        ExtendWidgetReceiver.requestUpdateData(applicationContext)
                        MinimalWidgetReceiver.requestUpdateData(applicationContext)
                        VoiceWidgetReceiver.requestUpdateData(applicationContext)
                        CategoryWidgetReceiver.requestUpdateData(applicationContext)
                        com.danilkinkin.buckwheat.widget.WidgetKind.refreshInsights(applicationContext)
                    }
                }
        }

        configScope.launch {
            settingsDataStore.data
                .map { it[roundValuesStoreKey] ?: false }
                .distinctUntilChanged()
                .collect { NumberDisplayConfig.roundValues = it }
        }

        // Display-only money format (style, decimals, grouping, symbol side).
        configScope.launch {
            settingsDataStore.data
                .map { prefs ->
                    parseMoneyFormatConfig(
                        style = prefs[moneyFormatStyleStoreKey],
                        decimals = prefs[moneyFormatDecimalsStoreKey],
                        grouping = prefs[moneyFormatGroupingStoreKey],
                        symbolPosition = prefs[moneyFormatSymbolPositionStoreKey],
                    )
                }
                .distinctUntilChanged()
                .collect { NumberDisplayConfig.moneyFormat = it }
        }

        createNotificationChannel()

        configScope.launch {
            // Independent steps: one failure must not skip the rest.
            runCatching { spendsRepository.reconcileCounters() }
                .onFailure { Log.e("Application", "reconcileCounters failed", it) }
            // Tombstones past the undo window go away together with their bills and
            // receipt files; the counters above already ignore them.
            runCatching { spendsRepository.purgeDeletedTransactions() }
                .onFailure { Log.e("Application", "purgeDeletedTransactions failed", it) }
        }

        // Removes receipt files whose bill rows are gone (deleted bills, crashed
        // saves). Runs before the user can create anything, so no live file races.
        configScope.launch {
            runCatching { billRepository.pruneOrphanReceipts() }
                .onFailure { Log.e("Application", "pruneOrphanReceipts failed", it) }
        }

        WidgetRefreshScheduler.schedule(this)
        // One daily smart-reminder check (period start, due tomorrow, savings milestones,
        // streaks, model missing / low storage). Each alert has its
        // own once-per-day/period gate inside the worker, so this is cheap and quiet.
        ProactiveAlertsWorker.enqueue(this)

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {

            }

            override fun onActivityStarted(activity: Activity) {

            }

            override fun onActivityResumed(activity: Activity) {

            }

            override fun onActivityPaused(activity: Activity) {
                ExtendWidgetReceiver.requestUpdateData(activity.applicationContext)
                MinimalWidgetReceiver.requestUpdateData(activity.applicationContext)
                VoiceWidgetReceiver.requestUpdateData(activity.applicationContext)
                CategoryWidgetReceiver.requestUpdateData(activity.applicationContext)
                com.danilkinkin.buckwheat.widget.WidgetKind.refreshInsights(activity.applicationContext)
            }

            override fun onActivityStopped(activity: Activity) {

            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {

            }

            override fun onActivityDestroyed(activity: Activity) {

            }
        })
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(NotificationManager::class.java)

            val channel = NotificationChannel(
                DailyBudgetReminderReceiver.CHANNEL_ID,
                getString(R.string.daily_reminder_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.daily_reminder_channel_description)
            }
            notificationManager.createNotificationChannel(channel)

            val overspendChannel = NotificationChannel(
                OverspendingNotifier.CHANNEL_ID,
                getString(R.string.overspend_notify_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.overspend_notify_channel_description)
            }
            notificationManager.createNotificationChannel(overspendChannel)

            val onTrackChannel = NotificationChannel(
                OnTrackAlertReceiver.CHANNEL_ID,
                getString(R.string.on_track_alert_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.on_track_alert_channel_description)
            }
            notificationManager.createNotificationChannel(onTrackChannel)

            val recurringChannel = NotificationChannel(
                RecurringPaymentAlertReceiver.CHANNEL_ID,
                getString(R.string.recurring_due_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.recurring_due_channel_description)
            }
            notificationManager.createNotificationChannel(recurringChannel)

            val goalProgressChannel = NotificationChannel(
                GoalProgressNotifier.CHANNEL_ID,
                getString(R.string.goal_nudge_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.goal_nudge_channel_description)
            }
            notificationManager.createNotificationChannel(goalProgressChannel)

            val categoryCapChannel = NotificationChannel(
                CategoryCapNotifier.CHANNEL_ID,
                getString(R.string.category_caps_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.category_caps_channel_description)
            }
            notificationManager.createNotificationChannel(categoryCapChannel)

            val budgetAlertChannel = NotificationChannel(
                BudgetAlertNotifier.CHANNEL_ID,
                getString(R.string.budget_alerts_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.budget_alerts_channel_description)
            }
            notificationManager.createNotificationChannel(budgetAlertChannel)

            val spendDigestChannel = NotificationChannel(
                SpendDigestReceiver.CHANNEL_ID,
                getString(R.string.spend_digest_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.spend_digest_channel_description)
            }
            notificationManager.createNotificationChannel(spendDigestChannel)

            val periodFinishChannel = NotificationChannel(
                PeriodFinishReceiver.CHANNEL_ID,
                getString(R.string.period_finish_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.period_finish_channel_description)
            }
            notificationManager.createNotificationChannel(periodFinishChannel)

            val autoExportChannel = NotificationChannel(
                AutoExportReceiver.CHANNEL_ID,
                getString(R.string.auto_export_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.auto_export_channel_description)
            }
            notificationManager.createNotificationChannel(autoExportChannel)

            val voiceWidgetChannel = NotificationChannel(
                VoiceWidgetNotifications.CHANNEL_ID,
                getString(R.string.voice_widget_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.voice_widget_channel_description)
            }
            notificationManager.createNotificationChannel(voiceWidgetChannel)

            val localAiChannel = NotificationChannel(
                LocalAiNotifier.CHANNEL_ID,
                getString(R.string.local_ai_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(R.string.local_ai_channel_description)
            }
            notificationManager.createNotificationChannel(localAiChannel)

            val proactiveChannel = NotificationChannel(
                ProactiveAlerts.CHANNEL_ID,
                getString(R.string.proactive_alerts_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            notificationManager.createNotificationChannel(proactiveChannel)

        }
    }
}
