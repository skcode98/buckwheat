package com.danilkinkin.buckwheat.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.edit
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.analytics.report.currentReportRows
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.budget.budgetAccountIdsStoreKey
import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.autoExportEnabledStoreKey
import com.danilkinkin.buckwheat.di.budgetStoreKey
import com.danilkinkin.buckwheat.di.currencyStoreKey
import com.danilkinkin.buckwheat.di.finishPeriodActualDateStoreKey
import com.danilkinkin.buckwheat.di.finishPeriodDateStoreKey
import com.danilkinkin.buckwheat.di.lastAutoExportedPeriodStartStoreKey
import com.danilkinkin.buckwheat.di.startPeriodDateStoreKey
import com.danilkinkin.buckwheat.export.MediaStoreDownloadsWriter
import com.danilkinkin.buckwheat.export.buildAutoExportFileName
import com.danilkinkin.buckwheat.export.buildPeriodCsv
import com.danilkinkin.buckwheat.settings.buildPeriodSummary
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.statementimport.PeriodPdfReport
import com.danilkinkin.buckwheat.statementimport.XlsxWriter
import com.danilkinkin.buckwheat.statementimport.buildPeriodReportData
import com.danilkinkin.buckwheat.util.toLocalDate
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.Date
import javax.inject.Inject

// Silently saves the finished budget period's transactions as a CSV into Downloads and posts a
// success notification. One-shot: the toggle re-schedules the alarm whenever the finish date
// changes and a dedup key guards against double export for the same period.
@AndroidEntryPoint
class AutoExportReceiver : BroadcastReceiver() {
    @Inject
    lateinit var transactionDao: TransactionDao

    @Inject
    lateinit var accountDao: AccountDao

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AutoExportScheduler.ACTION_AUTO_EXPORT) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                exportPeriod(context)
            } catch (_: Exception) {
                Log.e("AutoExportReceiver", "Receiver failed")
                notifyFailure(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun exportPeriod(context: Context) {
        val settings = context.settingsDataStore.data.first()
        if (com.danilkinkin.buckwheat.di.blurRecentsAmounts(settings)) return
        if (!(settings[autoExportEnabledStoreKey] ?: false)) return

        val budget = context.budgetDataStore.data.first()
        val startMillis = budget[startPeriodDateStoreKey] ?: return
        val finishMillis = budget[finishPeriodDateStoreKey] ?: return

        if (!shouldAutoExportPeriod(
                toggleEnabled = settings[autoExportEnabledStoreKey] ?: false,
                finishPeriodActualDateMillis = budget[finishPeriodActualDateStoreKey],
                startPeriodMillis = startMillis,
                finishPeriodMillis = finishMillis,
                lastAutoExportedPeriodStart = budget[lastAutoExportedPeriodStartStoreKey],
                nowMillis = Date().time,
            )
        ) return

        val accounts = accountDao.getAllNow()
        val periodTransactions = currentReportRows(
            transactionDao.getAllNowInRange(startMillis, finishMillis),
            budget[budgetAccountIdsStoreKey].orEmpty(),
            AccountBalances.defaultAccountId(accounts),
        ).filter { it.type == TransactionType.SPENT || it.type == TransactionType.INCOME }
        val spends = periodTransactions.filter { it.type == TransactionType.SPENT }
        if (spends.isEmpty()) return

        val csv = buildPeriodCsv(spends)
        val fileName = buildAutoExportFileName(
            context.getString(R.string.export_to_csv_file_name),
            Date(startMillis).toLocalDate(),
            Date(finishMillis).toLocalDate(),
        )
        MediaStoreDownloadsWriter.writeCsv(context, fileName, csv)
            ?: run {
                notifyFailure(context)
                return
            }

        // PDF + XLSX companions, best-effort: the CSV above remains the primary export.
        try {
            val report = buildPeriodReportData(
                title = context.getString(R.string.period_report_title),
                summary = buildPeriodSummary(
                    startDate = Date(startMillis),
                    finishDate = Date(finishMillis),
                    actualFinishDate = budget[finishPeriodActualDateStoreKey]?.let { Date(it) },
                    budget = budget[budgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
                    spends = spends,
                ),
                spends = periodTransactions,
                accountNames = accounts.associate { it.id to it.name },
                currencyCode = budget[currencyStoreKey] ?: "",
            )
            MediaStoreDownloadsWriter.writeBinary(
                context,
                "$fileName.pdf",
                "application/pdf",
                PeriodPdfReport.buildPeriodPdf(report),
            )
            MediaStoreDownloadsWriter.writeBinary(
                context,
                "$fileName.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                XlsxWriter.buildPeriodXlsx(report),
            )
        } catch (_: Exception) {
            Log.e("AutoExportReceiver", "PDF/XLSX companion export failed")
        }

        context.budgetDataStore.edit {
            it[lastAutoExportedPeriodStartStoreKey] = startMillis
        }

        val pendingIntent = NotificationRoute.pendingIntent(
            context = context,
            requestCode = AutoExportScheduler.NOTIFICATION_ID,
            payload = NotificationRoute.payload(
                kind = NotificationRoute.Kind.AUTO_EXPORT,
                title = context.getString(R.string.auto_export_notify_title),
                text = context.getString(R.string.auto_export_notify_text, fileName),
                details = listOf(
                    context.getString(R.string.notification_detail_file) to "$fileName.csv",
                ),
                actionSheet = ANALYTICS_SHEET,
            ),
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(context.getString(R.string.auto_export_notify_title))
            .setContentText(context.getString(R.string.auto_export_notify_text, fileName))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
        notificationManager.notify(AutoExportScheduler.NOTIFICATION_ID, notification)
    }

    // A silent failure is worse than no feature: the user believes the month was
    // exported. Reuses the success channel/id so the failure replaces the stale
    // "exported" notification instead of stacking next to it.
    private fun notifyFailure(context: Context) {
        val title = context.getString(R.string.auto_export_failed_title)
        val text = context.getString(
            R.string.auto_export_failed_text,
            context.getString(R.string.auto_export_failed_unknown),
        )
        val pendingIntent = NotificationRoute.pendingIntent(
            context = context,
            requestCode = AutoExportScheduler.NOTIFICATION_ID,
            payload = NotificationRoute.payload(
                kind = NotificationRoute.Kind.AUTO_EXPORT,
                title = title,
                text = text,
                actionSheet = ANALYTICS_SHEET,
            ),
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
        notificationManager.notify(AutoExportScheduler.NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "auto_export"
    }
}
