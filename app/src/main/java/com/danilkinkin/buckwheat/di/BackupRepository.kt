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
import com.danilkinkin.buckwheat.BuildConfig
import com.danilkinkin.buckwheat.agent.model.ModelStore
import com.danilkinkin.buckwheat.analytics.insights.InsightDismissals
import com.danilkinkin.buckwheat.backup.BACKUP_VERSION
import com.danilkinkin.buckwheat.backup.BackupData
import com.danilkinkin.buckwheat.backup.BackupMode
import com.danilkinkin.buckwheat.backup.BackupParseResult
import com.danilkinkin.buckwheat.backup.BackupSanitizer
import com.danilkinkin.buckwheat.backup.BackupTable
import com.danilkinkin.buckwheat.backup.BackupValue
import com.danilkinkin.buckwheat.backup.ExistingBackupRows
import com.danilkinkin.buckwheat.backup.MergePlan
import com.danilkinkin.buckwheat.backup.RestoreFailureReason
import com.danilkinkin.buckwheat.backup.RestoreMode
import com.danilkinkin.buckwheat.backup.RestoreResult
import com.danilkinkin.buckwheat.backup.buildMergePlan
import com.danilkinkin.buckwheat.backup.parseBackupData
import com.danilkinkin.buckwheat.backup.remapAccountIds
import com.danilkinkin.buckwheat.backup.select
import com.danilkinkin.buckwheat.data.budget.budgetAccountIdsStoreKey
import com.danilkinkin.buckwheat.data.budget.normalizeAccountIds
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.backup.toJsonString
import com.danilkinkin.buckwheat.backup.toRestoreFailure
import com.danilkinkin.buckwheat.backup.withDependencies
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.billbreakdown.data.BillDetailDao
import com.danilkinkin.buckwheat.billbreakdown.data.BillItemDao
import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.dao.BudgetPeriodDao
import com.danilkinkin.buckwheat.data.dao.CategoryKeywordRuleDao
import com.danilkinkin.buckwheat.data.dao.MerchantRuleDao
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
import com.danilkinkin.buckwheat.data.appLockFailedAttemptsStoreKey
import com.danilkinkin.buckwheat.data.appLockLockoutUntilStoreKey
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
    private val merchantRuleDao: MerchantRuleDao,
    private val categoryKeywordRuleDao: CategoryKeywordRuleDao,
    private val debtDao: com.danilkinkin.buckwheat.data.dao.DebtDao,
    private val assetDao: com.danilkinkin.buckwheat.data.dao.AssetDao,
    private val savedTransactionFilterDao: com.danilkinkin.buckwheat.data.dao.SavedTransactionFilterDao,
    private val spendsRepository: SpendsRepository,
) {
    suspend fun exportBackup(mode: BackupMode = BackupMode.FULL): String {
        // Bills of soft-deleted expenses are kept until purge, but they must not leak into
        // a backup without their parent (a restore would reject the dangling bill).
        val transactions = transactionDao.getAllNowIncludingHidden()
        val archivedTransactions = budgetPeriodDao.getAllArchivedNow()
        val deletedUids = transactionDao.getAllDeletedNow().mapTo(HashSet()) { it.uid }
        val archivedUids = archivedTransactions.mapTo(HashSet()) { it.uid }
        val billDetails = billDetailDao.getAll().filter {
            // Archived rows live in a separate uid space, so a matching archived uid wins.
            it.parentTransactionId !in deletedUids || it.parentTransactionId in archivedUids
        }
        val billIds = billDetails.map { it.id }.toSet()
        val billItems = billItemDao.getAll().filter { it.billDetailId in billIds }

        val backup = BackupData(
            version = BACKUP_VERSION,
            exportedAt = System.currentTimeMillis(),
            transactions = transactions,
            budgetPeriods = budgetPeriodDao.getAllNow(),
            archivedTransactions = archivedTransactions,
            savedTags = savedTagDao.getAllNow(),
            savedCategories = savedCategoryDao.getAllNow(),
            recurringTemplates = recurringDao.getAllNow(),
            savingsGoals = savingsGoalDao.getAllNow(),
            budgetPreferences = context.budgetDataStore.data.first().asBackupMap(),
            settingsPreferences = context.settingsDataStore.data.first().asBackupMap() +
                (DISMISSED_INSIGHTS to BackupValue.StrSet(InsightDismissals(context).snapshot())),
            accounts = accountDao.getAllNow(),
            billDetails = billDetails,
            billItems = billItems,
            rules = database.ruleDao().getAllNow(),
            ruleApplications = database.ruleDao().getRecentApplicationsNow(Int.MAX_VALUE),
            merchantRules = merchantRuleDao.getAllNow(),
            categoryKeywordRules = categoryKeywordRuleDao.getAllNow(),
            balanceSnapshots = database.balanceSnapshotDao().getAllNow(),
            agentConversations = database.agentConversationDao().getAllNow(),
            agentMessages = database.agentMessageDao().getAllNow(),
            agentArtifacts = database.agentArtifactDao().getAllNow(),
            billImages = if (mode == BackupMode.FULL) exportBillImages(billDetails) else emptyMap(),
            widgetLayouts = exportWidgetLayouts(),
            debts = debtDao.getAllNow(),
            assets = assetDao.getAllNow(),
            assetValuations = assetDao.getValuationsNow(),
            savedTransactionFilters = savedTransactionFilterDao.getAllNow(),
        )
        val json = BackupSanitizer.sanitize(backup, mode).toJsonString(
            schemaVersion = DB_VERSION,
            mode = mode,
            appVersion = BuildConfig.VERSION_NAME,
        )
        // Nudge source for the smart "back up your data" reminder: any export counts.
        context.settingsDataStore.edit { it[lastBackupAtStoreKey] = System.currentTimeMillis() }
        return json
    }

    // Receipt bytes ride along (path -> base64) so restored bills keep their images.
    // Bounded per file; oversized or unreadable images are skipped, never fatal.
    private fun exportBillImages(
        billDetails: List<com.danilkinkin.buckwheat.billbreakdown.data.BillDetail>,
    ): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        val seen = HashSet<String>()
        billDetails.forEach { bill ->
            val path = bill.receiptImagePath ?: return@forEach
            if (!RECEIPT_IMAGE_PATH.matches(path) || !seen.add(path)) return@forEach
            try {
                val file = java.io.File(context.filesDir, path)
                if (file.isFile && file.length() in 1..MAX_BILL_IMAGE_BYTES) {
                    result[path] = android.util.Base64.encodeToString(
                        file.readBytes(),
                        android.util.Base64.NO_WRAP,
                    )
                }
            } catch (e: Exception) {
                Log.e("BackupRepository", "Bill image export skipped for $path", e)
            }
        }
        return result
    }

    private fun exportWidgetLayouts(): Map<String, String> = try {
        context.getSharedPreferences(WIDGET_LAYOUTS_PREFS, Context.MODE_PRIVATE).all
            .entries
            .mapNotNull { (key, value) -> (value as? String)?.let { key to it } }
            .toMap()
    } catch (e: Exception) {
        Log.e("BackupRepository", "Widget layout export failed", e)
        emptyMap()
    }

    // Parses + validates only; nothing is written. The UI shows the summary and asks
    // for a restore mode before restoreBackup runs.
    fun previewBackup(json: String): BackupParseResult = parseBackupData(json, DB_VERSION)

    suspend fun restoreBackup(
        json: String,
        mode: RestoreMode = RestoreMode.REPLACE,
        tables: Set<BackupTable> = BackupTable.entries.toSet(),
        dateRange: LongRange? = null,
    ): RestoreResult {
        val parsed = parseBackupData(json, DB_VERSION)
        if (parsed is BackupParseResult.Failure) return parsed.toRestoreFailure()
        val backup = (parsed as BackupParseResult.Success).data

        val selected = if (mode == RestoreMode.SELECTIVE) {
            tables.withDependencies()
        } else {
            BackupTable.entries.toSet()
        }
        val payload = if (mode == RestoreMode.SELECTIVE) {
            backup.select(selected, dateRange)
        } else {
            backup
        }

        // Preference policy, made explicit: REPLACE restores them wholesale (the file is
        // the new state). MERGE/SELECTIVE only overwrite keys present in the file, and only
        // for a selected preference table - the selective checklist is the opt-out for
        // values that only make sense with the old database (period dates, last account).

        // Snapshot current prefs first: preferences are applied BEFORE the DB wipe,
        // and rolled back from this snapshot if either step fails, so a failed
        // restore never leaves new prefs over old data (or vice versa).
        val oldBudgetPrefs = context.budgetDataStore.data.first()
        val oldSettingsPrefs = context.settingsDataStore.data.first()

        // For MERGE/SELECTIVE the merge plan is built before preferences are applied,
        // so account-referencing prefs (budgetAccountIds, lastUsedAccountId) can be
        // remapped through the plan's account map instead of being copied verbatim.
        val plan: MergePlan? = if (mode != RestoreMode.REPLACE) {
            val existing = ExistingBackupRows(
                accounts = accountDao.getAllNow(),
                periods = budgetPeriodDao.getAllNow(),
                archived = budgetPeriodDao.getAllArchivedNow(),
                transactions = transactionDao.getAllNowIncludingHidden(),
                deletedTransactions = transactionDao.getAllDeletedNow(),
                savedTags = savedTagDao.getAllNow(),
                savedCategories = savedCategoryDao.getAllNow(),
                recurringTemplates = recurringDao.getAllNow(),
                savingsGoals = savingsGoalDao.getAllNow(),
                billDetails = billDetailDao.getAll(),
                billItems = billItemDao.getAll(),
                rules = database.ruleDao().getAllNow(),
                ruleApplications = database.ruleDao().getRecentApplicationsNow(Int.MAX_VALUE),
                merchantRules = merchantRuleDao.getAllNow(),
                categoryKeywordRules = categoryKeywordRuleDao.getAllNow(),
                balanceSnapshots = database.balanceSnapshotDao().getAllNow(),
                agentConversations = database.agentConversationDao().getAllNow(),
                agentMessages = database.agentMessageDao().getAllNow(),
                agentArtifacts = database.agentArtifactDao().getAllNow(),
                debts = debtDao.getAllNow(),
                assets = assetDao.getAllNow(),
                assetValuations = assetDao.getValuationsNow(),
                savedTransactionFilters = savedTransactionFilterDao.getAllNow(),
            )
            buildMergePlan(payload, existing)
        } else null

        try {
            context.budgetDataStore.edit { prefs ->
                if (mode == RestoreMode.REPLACE) prefs.clear()
                prefs.applyBackupMap(
                    if (mode == RestoreMode.REPLACE) payload.budgetPreferences
                    else remapPrefs(payload.budgetPreferences, plan!!.idMaps.accounts)
                )
            }
            context.settingsDataStore.edit { prefs ->
                if (mode == RestoreMode.REPLACE) {
                    // Locks and provider credentials are device-local. Keep their
                    // own values across the clear so a restore neither disables the lock
                    // nor re-enables it from a (possibly crafted) backup.
                    val deviceSettings = prefs.asMap().filterKeys { it.name.isSensitiveBackupKey() }
                    prefs.clear()
                    deviceSettings.forEach { (key, value) ->
                        @Suppress("UNCHECKED_CAST")
                        prefs[key as Preferences.Key<Any>] = value
                    }
                }
                prefs.applyBackupMap(
                    if (mode == RestoreMode.REPLACE) payload.settingsPreferences - DISMISSED_INSIGHTS
                    else remapPrefs(payload.settingsPreferences - DISMISSED_INSIGHTS, plan!!.idMaps.accounts)
                )
            }
        } catch (e: Exception) {
            Log.e("BackupRepository", "Preference restore failed, rolling back", e)
            rollbackPrefs(oldBudgetPrefs, oldSettingsPrefs)
            return RestoreResult.Failure(RestoreFailureReason.PREFERENCES_FAILED, e.message)
        }

        val restored = LinkedHashMap<BackupTable, Int>()
        var skipped: Map<BackupTable, Int> = emptyMap()

        // The whole wipe + reinsert (or merge) runs in one Room transaction so a
        // mid-restore failure rolls back cleanly instead of leaving a half database.
        // defer_foreign_keys lets inserts run in any order and validates FKs at commit.
        try {
            database.withTransaction {
                database.openHelper.writableDatabase.execSQL("PRAGMA defer_foreign_keys = ON")

                if (mode == RestoreMode.REPLACE) {
                    // Bill children first: bill_items has a CASCADE FK on bill_details.
                    billItemDao.deleteAll()
                    billDetailDao.deleteAll()
                    transactionDao.deleteAll()
                    savedTagDao.deleteAll()
                    savedCategoryDao.deleteAll()
                    recurringDao.deleteAll()
                    savingsGoalDao.deleteAll()
                    // Device-local tables the backup does not carry: after a REPLACE they
                    // would point at accounts/transactions that no longer exist.
                    database.balanceSnapshotDao().deleteAll()
                    // Agent chats cascade to messages/artifacts, so one wipe clears all.
                    database.agentConversationDao().deleteAll()
                    accountDao.deleteAll()
                    budgetPeriodDao.deleteAll()
                    database.ruleDao().deleteAllApplications()
                    database.ruleDao().deleteAll()
                    merchantRuleDao.deleteAll()
                    categoryKeywordRuleDao.deleteAll()
                    assetDao.deleteAllValuations()
                    assetDao.deleteAllAssets()
                    debtDao.deleteAll()
                    savedTransactionFilterDao.deleteAll()

                    // Insert preserving ids so archived_transactions keep their period link.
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
                    database.ruleDao().insertAll(backup.rules)
                    database.ruleDao().insertApplications(backup.ruleApplications)
                    merchantRuleDao.insertAll(backup.merchantRules)
                    categoryKeywordRuleDao.insertAll(backup.categoryKeywordRules)
                    database.balanceSnapshotDao().insertAll(backup.balanceSnapshots)
                    database.agentConversationDao().insertAll(backup.agentConversations)
                    database.agentMessageDao().insertAll(backup.agentMessages)
                    database.agentArtifactDao().insertAll(backup.agentArtifacts)
                    debtDao.insertAll(backup.debts)
                    assetDao.insertAll(backup.assets)
                    assetDao.insertValuations(backup.assetValuations)
                    savedTransactionFilterDao.insertAll(backup.savedTransactionFilters)

                    restored[BackupTable.ACCOUNTS] =
                        if (backup.accounts.isEmpty()) 1 else backup.accounts.size
                    restored[BackupTable.BUDGET_PERIODS] = backup.budgetPeriods.size
                    restored[BackupTable.ARCHIVED_TRANSACTIONS] = backup.archivedTransactions.size
                    restored[BackupTable.TRANSACTIONS] = backup.transactions.size
                    restored[BackupTable.BILL_DETAILS] = backup.billDetails.size
                    restored[BackupTable.BILL_ITEMS] = backup.billItems.size
                    restored[BackupTable.SAVED_TAGS] = backup.savedTags.size
                    restored[BackupTable.SAVED_CATEGORIES] = backup.savedCategories.size
                    restored[BackupTable.RECURRING_TEMPLATES] = backup.recurringTemplates.size
                    restored[BackupTable.SAVINGS_GOALS] = backup.savingsGoals.size
                    restored[BackupTable.RULES] = backup.rules.size
                    restored[BackupTable.RULE_APPLICATIONS] = backup.ruleApplications.size
                    restored[BackupTable.MERCHANT_RULES] = backup.merchantRules.size
                    restored[BackupTable.CATEGORY_KEYWORD_RULES] = backup.categoryKeywordRules.size
                    restored[BackupTable.BALANCE_SNAPSHOTS] = backup.balanceSnapshots.size
                    restored[BackupTable.AGENT_CONVERSATIONS] = backup.agentConversations.size
                    restored[BackupTable.AGENT_MESSAGES] = backup.agentMessages.size
                    restored[BackupTable.AGENT_ARTIFACTS] = backup.agentArtifacts.size
                    restored[BackupTable.BILL_IMAGES] = payload.billImages.size
                    restored[BackupTable.WIDGET_LAYOUTS] = payload.widgetLayouts.size
                    restored[BackupTable.DEBTS] = backup.debts.size
                    restored[BackupTable.ASSETS] = backup.assets.size
                    restored[BackupTable.ASSET_VALUATIONS] = backup.assetValuations.size
                    restored[BackupTable.SAVED_TRANSACTION_FILTERS] = backup.savedTransactionFilters.size
                } else {
                    val plan = plan!!

                    if (plan.accounts.isNotEmpty()) accountDao.insertAll(plan.accounts)
                    if (plan.periods.isNotEmpty()) budgetPeriodDao.insertAll(plan.periods)
                    if (plan.archivedTransactions.isNotEmpty()) {
                        budgetPeriodDao.insertArchivedTransactions(plan.archivedTransactions)
                    }
                    if (plan.transactions.isNotEmpty()) transactionDao.insertAll(plan.transactions)
                    if (plan.billDetails.isNotEmpty()) billDetailDao.insertAll(plan.billDetails)
                    if (plan.billItems.isNotEmpty()) billItemDao.insertAll(plan.billItems)
                    if (plan.savedTags.isNotEmpty()) savedTagDao.insertAll(plan.savedTags)
                    if (plan.savedCategories.isNotEmpty()) {
                        savedCategoryDao.insertAll(plan.savedCategories)
                    }
                    if (plan.recurringTemplates.isNotEmpty()) {
                        recurringDao.insertAll(plan.recurringTemplates)
                    }
                    if (plan.savingsGoals.isNotEmpty()) savingsGoalDao.insertAll(plan.savingsGoals)
                    if (plan.rules.isNotEmpty()) database.ruleDao().insertAll(plan.rules)
                    database.ruleDao().insertApplications(plan.ruleApplications)
                    if (plan.merchantRules.isNotEmpty()) merchantRuleDao.insertAll(plan.merchantRules)
                    if (plan.categoryKeywordRules.isNotEmpty()) {
                        categoryKeywordRuleDao.insertAll(plan.categoryKeywordRules)
                    }
                    if (plan.balanceSnapshots.isNotEmpty()) {
                        database.balanceSnapshotDao().insertAll(plan.balanceSnapshots)
                    }
                    if (plan.agentConversations.isNotEmpty()) {
                        database.agentConversationDao().insertAll(plan.agentConversations)
                    }
                    if (plan.agentMessages.isNotEmpty()) {
                        database.agentMessageDao().insertAll(plan.agentMessages)
                    }
                    if (plan.agentArtifacts.isNotEmpty()) {
                        database.agentArtifactDao().insertAll(plan.agentArtifacts)
                    }
                    if (plan.debts.isNotEmpty()) debtDao.insertAll(plan.debts)
                    if (plan.assets.isNotEmpty()) assetDao.insertAll(plan.assets)
                    if (plan.assetValuations.isNotEmpty()) assetDao.insertValuations(plan.assetValuations)
                    if (plan.savedTransactionFilters.isNotEmpty()) {
                        savedTransactionFilterDao.insertAll(plan.savedTransactionFilters)
                    }

                    restored[BackupTable.ACCOUNTS] = plan.accounts.size
                    restored[BackupTable.BUDGET_PERIODS] = plan.periods.size
                    restored[BackupTable.ARCHIVED_TRANSACTIONS] = plan.archivedTransactions.size
                    restored[BackupTable.TRANSACTIONS] = plan.transactions.size
                    restored[BackupTable.BILL_DETAILS] = plan.billDetails.size
                    restored[BackupTable.BILL_ITEMS] = plan.billItems.size
                    restored[BackupTable.SAVED_TAGS] = plan.savedTags.size
                    restored[BackupTable.SAVED_CATEGORIES] = plan.savedCategories.size
                    restored[BackupTable.RECURRING_TEMPLATES] = plan.recurringTemplates.size
                    restored[BackupTable.SAVINGS_GOALS] = plan.savingsGoals.size
                    restored[BackupTable.RULES] = plan.rules.size
                    restored[BackupTable.RULE_APPLICATIONS] = plan.ruleApplications.size
                    restored[BackupTable.MERCHANT_RULES] = plan.merchantRules.size
                    restored[BackupTable.CATEGORY_KEYWORD_RULES] = plan.categoryKeywordRules.size
                    restored[BackupTable.BALANCE_SNAPSHOTS] = plan.balanceSnapshots.size
                    restored[BackupTable.AGENT_CONVERSATIONS] = plan.agentConversations.size
                    restored[BackupTable.AGENT_MESSAGES] = plan.agentMessages.size
                    restored[BackupTable.AGENT_ARTIFACTS] = plan.agentArtifacts.size
                    restored[BackupTable.DEBTS] = plan.debts.size
                    restored[BackupTable.ASSETS] = plan.assets.size
                    restored[BackupTable.ASSET_VALUATIONS] = plan.assetValuations.size
                    restored[BackupTable.SAVED_TRANSACTION_FILTERS] = plan.savedTransactionFilters.size
                    restored[BackupTable.BILL_IMAGES] = payload.billImages.size
                    restored[BackupTable.WIDGET_LAYOUTS] = payload.widgetLayouts.size
                    skipped = plan.skipped
                }
            }
        } catch (e: Exception) {
            Log.e("BackupRepository", "Database restore failed, keeping previous data", e)
            rollbackPrefs(oldBudgetPrefs, oldSettingsPrefs)
            return RestoreResult.Failure(RestoreFailureReason.DATABASE_FAILED, e.message)
        }

        // After a MERGE/SELECTIVE restore, recompute counters from the restored rows so
        // budget totals reflect the merged data rather than stale preference values.
        if (mode != RestoreMode.REPLACE) {
            try {
                spendsRepository.reconcileCounters()
            } catch (e: Exception) {
                Log.e("BackupRepository", "Counter reconcile after merge failed", e)
                // Never fail a successful restore because of counter recalculation.
            }
        }

        if (BackupTable.BUDGET_PREFERENCES in selected) {
            restored[BackupTable.BUDGET_PREFERENCES] =
                payload.budgetPreferences.applicablePreferenceCount()
        }
        if (BackupTable.SETTINGS_PREFERENCES in selected) {
            val dismissed = payload.settingsPreferences[DISMISSED_INSIGHTS] as? BackupValue.StrSet
            if (dismissed != null) {
                InsightDismissals(context).restoreSnapshot(dismissed.value, mode == RestoreMode.REPLACE)
            }
            ModelStore(context).keepModelAfterUninstall =
                context.settingsDataStore.data.first()[localAiKeepModelStoreKey] ?: false
            restored[BackupTable.SETTINGS_PREFERENCES] =
                payload.settingsPreferences.applicablePreferenceCount()
        }

        // Receipt files and widget layouts live outside Room/DataStore; write them
        // best-effort after the transaction commits so a file failure never rolls
        // back an otherwise successful database restore.
        if (BackupTable.BILL_IMAGES in selected) {
            restoreBillImages(payload.billImages, replace = mode == RestoreMode.REPLACE)
        }
        if (BackupTable.WIDGET_LAYOUTS in selected) {
            restoreWidgetLayouts(
                payload.widgetLayouts,
                replace = mode == RestoreMode.REPLACE,
            )
        }

        // Alarms survive neither DataStore changes nor the DB wipe, so re-arm them from
        // the restored settings (the alarm manager is not covered by the backup itself).
        rearmSchedulers()

        return if (skipped.isEmpty()) {
            RestoreResult.Success(mode, restored)
        } else {
            RestoreResult.Partial(mode, restored, skipped)
        }
    }

    private fun restoreBillImages(images: Map<String, String>, replace: Boolean) {
        if (images.isEmpty()) return
        try {
            val billsDir = java.io.File(context.filesDir, "bills")
            if (replace) {
                billsDir.listFiles()?.forEach { file -> if (file.isFile) file.delete() }
            }
            images.forEach { (path, base64) ->
                if (!RECEIPT_IMAGE_PATH.matches(path)) return@forEach
                try {
                    val bytes = android.util.Base64.decode(base64, android.util.Base64.NO_WRAP)
                    if (bytes.isEmpty() || bytes.size > MAX_BILL_IMAGE_BYTES) return@forEach
                    val target = java.io.File(context.filesDir, path)
                    target.parentFile?.mkdirs()
                    target.writeBytes(bytes)
                } catch (e: Exception) {
                    Log.e("BackupRepository", "Bill image restore skipped for $path", e)
                }
            }
        } catch (e: Exception) {
            Log.e("BackupRepository", "Bill image restore failed", e)
        }
    }

    private fun restoreWidgetLayouts(layouts: Map<String, String>, replace: Boolean) {
        if (layouts.isEmpty()) return
        val prefs = context.getSharedPreferences(WIDGET_LAYOUTS_PREFS, Context.MODE_PRIVATE)
        val old = prefs.all.entries.mapNotNull { (key, value) ->
            (value as? String)?.let { key to it }
        }.toMap()
        try {
            prefs.edit().apply {
                if (replace) {
                    val valid = layouts.entries.filter { (key, value) ->
                        WIDGET_LAYOUT_KEY.matches(key) && value.length <= 4096
                    }
                    clear()
                    valid.forEach { (key, value) -> putString(key, value) }
                } else {
                    layouts.forEach { (key, value) ->
                        if (WIDGET_LAYOUT_KEY.matches(key) && value.length <= 4096) {
                            putString(key, value)
                        }
                    }
                }
            }.apply()
        } catch (e: Exception) {
            Log.e("BackupRepository", "Widget layout restore failed, rolling back", e)
            try {
                prefs.edit().apply {
                    clear()
                    old.forEach { (key, value) -> putString(key, value) }
                }.apply()
            } catch (rollbackError: Exception) {
                Log.e("BackupRepository", "Widget layout rollback failed", rollbackError)
            }
        }
    }

    private suspend fun rearmSchedulers() {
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

        // A restored period that already ended must not notify (finish moment in the past).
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

        val recurringAlertEnabled = restoredSettings[recurringAlertEnabledStoreKey] ?: false
        if (recurringAlertEnabled) {
            val hour = restoredSettings[recurringAlertHourStoreKey] ?: RECURRING_ALERT_DEFAULT_HOUR
            val minute =
                restoredSettings[recurringAlertMinuteStoreKey] ?: RECURRING_ALERT_DEFAULT_MINUTE
            RecurringPaymentAlertScheduler.schedule(context, hour, minute)
        } else {
            RecurringPaymentAlertScheduler.cancel(context)
        }

        val onTrackEnabled = restoredSettings[onTrackAlertEnabledStoreKey] ?: false
        if (onTrackEnabled) {
            val hour = restoredSettings[onTrackAlertHourStoreKey] ?: DAILY_REMINDER_DEFAULT_HOUR
            val minute =
                restoredSettings[onTrackAlertMinuteStoreKey] ?: DAILY_REMINDER_DEFAULT_MINUTE
            OnTrackAlertScheduler.schedule(context, hour, minute)
        } else {
            OnTrackAlertScheduler.cancel(context)
        }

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

        val insightsEnabled = restoredSettings[localAiInsightsEnabledStoreKey] ?: false
        if (insightsEnabled) {
            InsightsWorker.enqueue(context)
        } else {
            InsightsWorker.cancel(context)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun rollbackPrefs(oldBudgetPrefs: Preferences, oldSettingsPrefs: Preferences) {
        // Best effort, but never silent: a failed rollback leaves the restored
        // preferences over the old database, which must at least be traceable.
        try {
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
        } catch (e: Exception) {
            Log.e("BackupRepository", "rollbackPrefs failed: preferences may not match the database", e)
        }
    }
}

private fun String.isAppLockBackupKey(): Boolean =
    this == appLockPinHashStoreKey.name ||
        this == appLockEnabledStoreKey.name ||
        this == appLockFailedAttemptsStoreKey.name ||
        this == appLockLockoutUntilStoreKey.name ||
        this == appLockSmartTimeoutEnabledStoreKey.name ||
        this == appLockSmartTimeoutSecondsStoreKey.name ||
        this == appLockLastBackgroundTimeStoreKey.name ||
        // Legacy biometric keys: never export or accept from a backup, and preserve
        // across REPLACE so old device-local entries are not wiped into an inconsistent state.
        this == "appLockBiometricEnabled" ||
        this == "appLockBiometricIv" ||
        this == "appLockBiometricSecret" ||
        this == "appLockBiometricKeyLost"

// Keys that must never be written to a backup file NOR accepted from one: AI/provider
// secrets and the endpoint they talk to (a crafted backup could otherwise point the AI
// at an attacker server), the HF token, and every app-lock key (PIN hash secret; lock
// flags without a hash would lock the user out).
private fun String.isSensitiveBackupKey(): Boolean =
    this == voiceAiApiKeyStoreKey.name ||
        this == geminiApiKeyStoreKey.name ||
        endsWith(".apiKey") ||
        this == voiceAiProviderUrlStoreKey.name ||
        isAppLockBackupKey()

// Budget counters are stored as strings and parsed with toBigDecimal() in flows
// collected at startup: a crafted backup with a non-numeric or wrongly-typed value
// would crash-loop the app. Restore accepts them only as parseable decimal strings.
private val RECEIPT_IMAGE_PATH = Regex("""bills/[A-Za-z0-9._-]+""")
private const val MAX_BILL_IMAGE_BYTES = 4_000_000L
private const val WIDGET_LAYOUTS_PREFS = "widget_layouts"
private const val DISMISSED_INSIGHTS = "backup.insights.dismissed"
private val WIDGET_LAYOUT_KEY = Regex("""[A-Z_]+:\d+""")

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

// Remaps account-referencing preference values through the merge account map so a
// merged backup never points a budget scope or last-used account at an unrelated
// local account. Keys without a local counterpart are dropped (local value kept).
private fun remapPrefs(map: Map<String, BackupValue>, accountMap: Map<Long, Long>): Map<String, BackupValue> {
    val result = LinkedHashMap<String, BackupValue>()
    map.forEach { (name, value) ->
        val remapped = when (name) {
            budgetAccountIdsStoreKey.name -> when (value) {
                is BackupValue.Str -> {
                    val rawIds = parseAccountIds(value.value)
                    if (rawIds.isEmpty()) {
                        // Empty scope means "all accounts": keep that meaning instead of
                        // dropping the key and leaving an old local account restriction.
                        BackupValue.Str("")
                    } else {
                        val mapped = rawIds.mapNotNull { accountMap[it] }
                        if (mapped.isEmpty()) null else
                            BackupValue.Str(normalizeAccountIds(mapped.joinToString(",")))
                    }
                }
                else -> value
            }
            lastUsedAccountIdStoreKey.name -> when (value) {
                is BackupValue.LongValue ->
                    accountMap[value.value]?.let { BackupValue.LongValue(it) }
                else -> value
            }
            else -> value
        }
        remapped?.let { result[name] = it }
    }
    return result
}

// Counts what applyBackupMap will actually write (sensitive / wrongly-typed entries are
// dropped there), so the restore result reports real numbers.
private fun Map<String, BackupValue>.applicablePreferenceCount(): Int = entries.count { (name, value) ->
    !name.isSensitiveBackupKey() &&
        !(name in moneyStringBackupKeys &&
            (value !is BackupValue.Str || value.value.toBigDecimalOrNull() == null))
}
