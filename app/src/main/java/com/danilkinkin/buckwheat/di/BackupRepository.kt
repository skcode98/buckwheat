package com.danilkinkin.buckwheat.di

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.room.withTransaction
import com.danilkinkin.buckwheat.backup.BACKUP_VERSION
import com.danilkinkin.buckwheat.backup.BackupData
import com.danilkinkin.buckwheat.backup.BackupValue
import com.danilkinkin.buckwheat.backup.parseBackupData
import com.danilkinkin.buckwheat.backup.toJsonString
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.billbreakdown.data.BillDetailDao
import com.danilkinkin.buckwheat.billbreakdown.data.BillItemDao
import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.dao.BudgetPeriodDao
import com.danilkinkin.buckwheat.data.dao.RecurringDao
import com.danilkinkin.buckwheat.data.dao.SavedCategoryDao
import com.danilkinkin.buckwheat.data.dao.SavedTagDao
import com.danilkinkin.buckwheat.data.dao.SavingsGoalDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.notifications.DAILY_REMINDER_DEFAULT_HOUR
import com.danilkinkin.buckwheat.notifications.DAILY_REMINDER_DEFAULT_MINUTE
import com.danilkinkin.buckwheat.agent.insights.InsightsWorker
import com.danilkinkin.buckwheat.notifications.AutoExportScheduler
import com.danilkinkin.buckwheat.notifications.DailyBudgetReminderScheduler
import com.danilkinkin.buckwheat.notifications.OnTrackAlertScheduler
import com.danilkinkin.buckwheat.notifications.PeriodFinishScheduler
import com.danilkinkin.buckwheat.notifications.RecurringPaymentAlertScheduler
import com.danilkinkin.buckwheat.notifications.SpendDigestFrequency
import com.danilkinkin.buckwheat.notifications.SpendDigestScheduler
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.data.appLockEnabledStoreKey
import com.danilkinkin.buckwheat.data.appLockPinHashStoreKey
import com.danilkinkin.buckwheat.data.appLockBiometricEnabledStoreKey
import com.danilkinkin.buckwheat.data.appLockFailedAttemptsStoreKey
import com.danilkinkin.buckwheat.data.appLockLockoutUntilStoreKey
import com.danilkinkin.buckwheat.data.appLockBiometricIvStoreKey
import com.danilkinkin.buckwheat.data.appLockBiometricSecretStoreKey
import com.danilkinkin.buckwheat.data.appLockSmartTimeoutEnabledStoreKey
import com.danilkinkin.buckwheat.data.appLockSmartTimeoutSecondsStoreKey
import com.danilkinkin.buckwheat.data.appLockLastBackgroundTimeStoreKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import com.danilkinkin.buckwheat.util.toLocalDate
import java.time.LocalDate
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: DatabaseModule,
    private val transactionDao: TransactionDao,
    private val savedTagDao: SavedTagDao,
    private val savedCategoryDao: SavedCategoryDao,
    private val budgetPeriodDao: BudgetPeriodDao,
    private val recurringDao: RecurringDao,
    private val savingsGoalDao: SavingsGoalDao,
    private val accountDao: AccountDao,
    private val billDetailDao: BillDetailDao,
    private val billItemDao: BillItemDao,
) {
    suspend fun exportBackup(): String {
        val backup = BackupData(
            version = BACKUP_VERSION,
            exportedAt = System.currentTimeMillis(),
            transactions = transactionDao.getAllNow(),
            budgetPeriods = budgetPeriodDao.getAllNow(),
            archivedTransactions = budgetPeriodDao.getAllArchivedNow(),
            savedTags = savedTagDao.getAllNow(),
            savedCategories = savedCategoryDao.getAllNow(),
            recurringTemplates = recurringDao.getAllNow(),
            savingsGoals = savingsGoalDao.getAllNow(),
            budgetPreferences = context.budgetDataStore.data.first().asBackupMap(),
            settingsPreferences = context.settingsDataStore.data.first().asBackupMap(),
            accounts = accountDao.getAllNow(),
            billDetails = billDetailDao.getAll(),
            billItems = billItemDao.getAll(),
        )
        return backup.toJsonString()
    }

    suspend fun restoreBackup(json: String): Boolean {
        val backup = parseBackupData(json) ?: return false

        // Bill rows are validated before anything is touched: an item pointing at a
        // detail that is not in the backup, or a bill whose parent expense is gone,
        // would either abort the DB transaction mid-restore or leave dangling rows.
        // Parents may be current or archived transactions (bills survive archiving).
        val restoredTransactionUids = buildSet {
            backup.transactions.forEach { add(it.uid) }
            backup.archivedTransactions.forEach { add(it.uid) }
        }
        if (backup.billDetails.any { it.parentTransactionId !in restoredTransactionUids }) {
            return false
        }
        val restoredBillIds = backup.billDetails.mapTo(HashSet()) { it.id }
        if (backup.billItems.any { it.billDetailId !in restoredBillIds }) return false

        // Snapshot current prefs first: preferences are applied BEFORE the DB wipe,
        // and rolled back from this snapshot if either step fails, so a failed
        // restore never leaves new prefs over old data (or vice versa).
        val oldBudgetPrefs = context.budgetDataStore.data.first()
        val oldSettingsPrefs = context.settingsDataStore.data.first()

        try {
            context.budgetDataStore.edit { prefs ->
                prefs.clear()
                prefs.applyBackupMap(backup.budgetPreferences)
            }
            context.settingsDataStore.edit { prefs ->
                prefs.clear()
                prefs.applyBackupMap(backup.settingsPreferences)
                // Never let a (possibly crafted) backup re-enable the app lock: the PIN hash is
                // stripped on export, so restoring the flags could lock the user out.
                prefs.remove(appLockEnabledStoreKey)
                prefs.remove(appLockPinHashStoreKey)
                prefs.remove(appLockBiometricEnabledStoreKey)
                prefs.remove(appLockFailedAttemptsStoreKey)
                prefs.remove(appLockLockoutUntilStoreKey)
                prefs.remove(appLockBiometricIvStoreKey)
                prefs.remove(appLockBiometricSecretStoreKey)
                prefs.remove(appLockSmartTimeoutEnabledStoreKey)
                prefs.remove(appLockSmartTimeoutSecondsStoreKey)
                prefs.remove(appLockLastBackgroundTimeStoreKey)
            }
        } catch (e: Exception) {
            Log.e("BackupRepository", "Preference restore failed, rolling back", e)
            rollbackPrefs(oldBudgetPrefs, oldSettingsPrefs)
            return false
        }

        // Wipe current data first. Deleting budget_periods cascades to archived_transactions
        // via the FK, so no explicit archived delete is needed. The whole wipe + reinsert
        // runs in a single Room transaction so a mid-restore failure rolls back cleanly
        // instead of leaving a partially-destroyed database.
        try {
            database.withTransaction {
                // Bill children first: bill_items has a CASCADE FK on bill_details.
                billItemDao.deleteAll()
                billDetailDao.deleteAll()
                transactionDao.deleteAll()
                savedTagDao.deleteAll()
                savedCategoryDao.deleteAll()
                recurringDao.deleteAll()
                savingsGoalDao.deleteAll()
                accountDao.deleteAll()
                budgetPeriodDao.deleteAll()

                // Insert in FK-safe order, preserving ids so archived_transactions keep their period link.
                // Accounts go first (no FK) so transactions referencing them restore cleanly;
                // pre-account backups seed the default Cash account like migration 19→20.
                if (backup.accounts.isEmpty()) {
                    accountDao.insert(
                        com.danilkinkin.buckwheat.data.entities.Account(
                            name = "Cash",
                            type = com.danilkinkin.buckwheat.data.entities.AccountType.CASH,
                        )
                    )
                } else {
                    accountDao.insertAll(backup.accounts)
                }
                budgetPeriodDao.insertAll(backup.budgetPeriods)
                budgetPeriodDao.insertArchivedTransactions(backup.archivedTransactions)
                transactionDao.insertAll(backup.transactions)
                billDetailDao.insertAll(backup.billDetails)
                billItemDao.insertAll(backup.billItems)
                savedTagDao.insertAll(backup.savedTags)
                savedCategoryDao.insertAll(backup.savedCategories)
                recurringDao.insertAll(backup.recurringTemplates)
                savingsGoalDao.insertAll(backup.savingsGoals)
            }
        } catch (e: Exception) {
            Log.e("BackupRepository", "Database restore failed, keeping previous data", e)
            rollbackPrefs(oldBudgetPrefs, oldSettingsPrefs)
            return false
        }

        // The reminder alarm survives neither DataStore changes nor the DB wipe, so re-arm it
        // from the restored settings (the alarm manager is not covered by the backup itself).
        val restoredSettings = context.settingsDataStore.data.first()
        val reminderEnabled = restoredSettings[reminderEnabledStoreKey] ?: false
        val reminderHour = restoredSettings[reminderHourStoreKey] ?: DAILY_REMINDER_DEFAULT_HOUR
        val reminderMinute =
            restoredSettings[reminderMinuteStoreKey] ?: DAILY_REMINDER_DEFAULT_MINUTE
        if (reminderEnabled) {
            DailyBudgetReminderScheduler.schedule(context, reminderHour, reminderMinute)
        } else {
            DailyBudgetReminderScheduler.cancel(context)
        }

        // Same for the period-finish alarm: re-arm it from the restored finish date. A restored
        // period that already ended must not notify (the finish moment is in the past).
        val periodFinishEnabled = restoredSettings[periodFinishEnabledStoreKey] ?: false
        if (periodFinishEnabled) {
            val finishDateMillis = context.budgetDataStore.data.first()[finishPeriodDateStoreKey]
            if (finishDateMillis != null) {
                val finishDate = Date(finishDateMillis).toLocalDate()
                val today = LocalDate.now()
                if (!finishDate.isBefore(today)) {
                    PeriodFinishScheduler.schedule(context, Date(finishDateMillis))
                }
            }
        } else {
            PeriodFinishScheduler.cancel(context)
        }

        // Re-arm the recurring-payment alert from restored settings.
        val recurringAlertEnabled = restoredSettings[recurringAlertEnabledStoreKey] ?: false
        if (recurringAlertEnabled) {
            val hour = restoredSettings[recurringAlertHourStoreKey] ?: RECURRING_ALERT_DEFAULT_HOUR
            val minute = restoredSettings[recurringAlertMinuteStoreKey] ?: RECURRING_ALERT_DEFAULT_MINUTE
            RecurringPaymentAlertScheduler.schedule(context, hour, minute)
        } else {
            RecurringPaymentAlertScheduler.cancel(context)
        }

        // Re-arm the on-track alert from restored settings.
        val onTrackEnabled = restoredSettings[onTrackAlertEnabledStoreKey] ?: false
        if (onTrackEnabled) {
            val hour = restoredSettings[onTrackAlertHourStoreKey] ?: DAILY_REMINDER_DEFAULT_HOUR
            val minute = restoredSettings[onTrackAlertMinuteStoreKey] ?: DAILY_REMINDER_DEFAULT_MINUTE
            OnTrackAlertScheduler.schedule(context, hour, minute)
        } else {
            OnTrackAlertScheduler.cancel(context)
        }

        // Re-arm the spend-digest alert from restored settings.
        val digestEnabled = restoredSettings[spendDigestEnabledStoreKey] ?: false
        if (digestEnabled) {
            val hour = restoredSettings[spendDigestHourStoreKey] ?: SPEND_DIGEST_DEFAULT_HOUR
            val minute = restoredSettings[spendDigestMinuteStoreKey] ?: SPEND_DIGEST_DEFAULT_MINUTE
            val frequency = runCatching {
                SpendDigestFrequency.valueOf(restoredSettings[spendDigestFrequencyStoreKey] ?: "")
            }.getOrDefault(SpendDigestFrequency.WEEKLY)
            SpendDigestScheduler.schedule(context, hour, minute, frequency)
        } else {
            SpendDigestScheduler.cancel(context)
        }

        // Re-arm period-end auto-export (mirrors ReminderBootReceiver).
        val autoExportEnabled = restoredSettings[autoExportEnabledStoreKey] ?: false
        if (autoExportEnabled) {
            val finishDateMillis = context.budgetDataStore.data.first()[finishPeriodDateStoreKey]
            if (finishDateMillis != null && finishDateMillis > Date().time) {
                AutoExportScheduler.schedule(context, Date(finishDateMillis))
            }
        }

        // Re-arm the weekly insights worker from restored settings.
        val insightsEnabled = restoredSettings[localAiInsightsEnabledStoreKey] ?: false
        if (insightsEnabled) {
            InsightsWorker.enqueue(context)
        } else {
            InsightsWorker.cancel(context)
        }

        return true
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun rollbackPrefs(oldBudgetPrefs: Preferences, oldSettingsPrefs: Preferences) {
        runCatching {
            context.budgetDataStore.edit { prefs ->
                prefs.clear()
                oldBudgetPrefs.asMap().forEach { (key, value) ->
                    prefs[key as Preferences.Key<Any?>] = value
                }
            }
            context.settingsDataStore.edit { prefs ->
                prefs.clear()
                oldSettingsPrefs.asMap().forEach { (key, value) ->
                    prefs[key as Preferences.Key<Any?>] = value
                }
            }
        }
    }
}

// Keys that must never be written to a backup file NOR accepted from one: AI/provider
// secrets and the endpoint they talk to (a crafted backup could otherwise point the AI
// at an attacker server), the HF token, and every app-lock key (PIN hash secret; lock
// flags without a hash would lock the user out).
private fun String.isSensitiveBackupKey(): Boolean =
    this == voiceAiApiKeyStoreKey.name ||
        endsWith(".apiKey") ||
        this == voiceAiProviderUrlStoreKey.name ||
        this == hfTokenStoreKey.name ||
        this == appLockPinHashStoreKey.name ||
        this == appLockEnabledStoreKey.name ||
        this == appLockBiometricEnabledStoreKey.name ||
        this == appLockFailedAttemptsStoreKey.name ||
        this == appLockLockoutUntilStoreKey.name ||
        this == appLockBiometricIvStoreKey.name ||
        this == appLockBiometricSecretStoreKey.name ||
        this == appLockSmartTimeoutEnabledStoreKey.name ||
        this == appLockSmartTimeoutSecondsStoreKey.name ||
        this == appLockLastBackgroundTimeStoreKey.name

// Budget counters are stored as strings and parsed with toBigDecimal() in flows
// collected at startup: a crafted backup with a non-numeric or wrongly-typed value
// would crash-loop the app. Restore accepts them only as parseable decimal strings.
private val moneyStringBackupKeys = setOf(
    budgetStoreKey.name,
    spentStoreKey.name,
    dailyBudgetStoreKey.name,
    spentFromDailyBudgetStoreKey.name,
)

private fun Preferences.asBackupMap(): Map<String, BackupValue> {
    val result = LinkedHashMap<String, BackupValue>()
    asMap().forEach { (key, value) ->
        if (key.name.isSensitiveBackupKey()) return@forEach
        when (value) {
            is Boolean -> result[key.name] = BackupValue.Bool(value)
            is Int -> result[key.name] = BackupValue.IntValue(value)
            is Long -> result[key.name] = BackupValue.LongValue(value)
            is Float -> result[key.name] = BackupValue.FloatValue(value)
            is String -> result[key.name] = BackupValue.Str(value)
            is Set<*> -> result[key.name] = BackupValue.StrSet(value.filterIsInstance<String>().toSet())
            else -> {}
        }
    }
    return result
}

private fun MutablePreferences.applyBackupMap(map: Map<String, BackupValue>) {
    map.forEach { (name, value) ->
        if (name.isSensitiveBackupKey()) return@forEach
        if (name in moneyStringBackupKeys &&
            (value !is BackupValue.Str || value.value.toBigDecimalOrNull() == null)
        ) return@forEach
        when (value) {
            is BackupValue.Bool -> this[booleanPreferencesKey(name)] = value.value
            is BackupValue.IntValue -> this[intPreferencesKey(name)] = value.value
            is BackupValue.LongValue -> this[longPreferencesKey(name)] = value.value
            is BackupValue.FloatValue -> this[floatPreferencesKey(name)] = value.value
            is BackupValue.Str -> this[stringPreferencesKey(name)] = value.value
            is BackupValue.StrSet -> this[stringSetPreferencesKey(name)] = value.value
        }
    }
}
