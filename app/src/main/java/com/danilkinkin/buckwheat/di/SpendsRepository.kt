package com.danilkinkin.buckwheat.di

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.billbreakdown.data.BillDetailDao
import com.danilkinkin.buckwheat.data.RestedBudgetDistributionMethod
import com.danilkinkin.buckwheat.data.budget.BUDGET_TYPE_EXPENSE
import com.danilkinkin.buckwheat.data.budget.BudgetAlertTracker
import com.danilkinkin.buckwheat.data.budget.BudgetScope
import com.danilkinkin.buckwheat.data.budget.PERIOD_TYPE_CUSTOM
import com.danilkinkin.buckwheat.data.budget.TRACK_TYPE_ALL
import com.danilkinkin.buckwheat.data.budget.budgetAccountIdsStoreKey
import com.danilkinkin.buckwheat.data.budget.budgetCurrencyStoreKey
import com.danilkinkin.buckwheat.data.budget.budgetPeriodTypeStoreKey
import com.danilkinkin.buckwheat.data.budget.budgetTrackTypeStoreKey
import com.danilkinkin.buckwheat.data.budget.budgetTypeStoreKey
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.isBudgetPaused
import com.danilkinkin.buckwheat.data.budget.normalizeAccountIds
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.settings.nearestGoal
import com.danilkinkin.buckwheat.data.normalizePeriodStart
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.util.DAY
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.dao.BudgetPeriodDao
import com.danilkinkin.buckwheat.data.dao.SavedCategoryDao
import com.danilkinkin.buckwheat.data.dao.SavedTagDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BalanceSnapshot
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordKind
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.MerchantRule
import com.danilkinkin.buckwheat.data.entities.MerchantRuleSource
import com.danilkinkin.buckwheat.data.entities.RuleApplication
import com.danilkinkin.buckwheat.data.entities.SavedCategory
import com.danilkinkin.buckwheat.data.entities.SavedTag
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.archivedWithoutActiveCopies
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.data.categories.CategoryAssigner
import com.danilkinkin.buckwheat.data.categories.CategoryAssignmentScheduler
import com.danilkinkin.buckwheat.data.categories.CategoryResolution
import com.danilkinkin.buckwheat.data.categories.KeywordRuleCandidate
import com.danilkinkin.buckwheat.data.categories.MerchantCategoryMemory
import com.danilkinkin.buckwheat.data.categories.MerchantRuleCandidate
import com.danilkinkin.buckwheat.data.categories.MerchantRuleResolver
import com.danilkinkin.buckwheat.data.categories.SeedKeywordCategory
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.categories.offlineCategoryOrNull
import com.danilkinkin.buckwheat.rules.RuleApplyResult
import com.danilkinkin.buckwheat.rules.RuleEngine
import com.danilkinkin.buckwheat.rules.RuleEvaluation
import com.danilkinkin.buckwheat.rules.RuleJson
import com.danilkinkin.buckwheat.rules.RuleTx
import com.danilkinkin.buckwheat.tools.ToolsStore
import com.danilkinkin.buckwheat.tools.matchAssociatedTitle
import com.danilkinkin.buckwheat.errorForReport
import com.danilkinkin.buckwheat.notifications.LargeSpendNotifier
import com.danilkinkin.buckwheat.notifications.OverspendingNotifier
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.util.NameNormalizer
import com.danilkinkin.buckwheat.util.NameUsage
import com.danilkinkin.buckwheat.util.countDays
import com.danilkinkin.buckwheat.util.isSameDay
import com.danilkinkin.buckwheat.util.roundToDay
import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.util.toLocalDateTime
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth
import java.util.Date
import javax.inject.Inject

val currencyStoreKey = stringPreferencesKey("currency")
val restedBudgetDistributionMethodStoreKey = stringPreferencesKey("restedBudgetDistributionMethod")
val hideOverspendingWarnStoreKey = booleanPreferencesKey("hideOverspendingWarn")

val budgetStoreKey = stringPreferencesKey("budget")
val spentStoreKey = stringPreferencesKey("spent")
val dailyBudgetStoreKey = stringPreferencesKey("dailyBudget")
val spentFromDailyBudgetStoreKey = stringPreferencesKey("spentFromDailyBudget")
val lastChangeDailyBudgetDateStoreKey = longPreferencesKey("lastChangeDailyBudgetDate")
val lastRecurringAppliedDateStoreKey = longPreferencesKey("lastRecurringAppliedDate")
val startPeriodDateStoreKey = longPreferencesKey("startPeriodDate")
val finishPeriodDateStoreKey = longPreferencesKey("finishPeriodDate")
val finishPeriodActualDateStoreKey = longPreferencesKey("finishPeriodActualDate")
val lastAutoExportedPeriodStartStoreKey = longPreferencesKey("lastAutoExportedPeriodStart")
// Transient flag: true once the daily overspend notification has been posted for the
// current day's crossing, reset when spending returns at or under the daily budget.
val overspendNotifiedStoreKey = booleanPreferencesKey("overspendNotified")
// Monotonic version of the budget counters. Undo only restores an exact snapshot when
// the counters are still at the revision produced by that removal; otherwise it applies
// the restored rows as fresh counter deltas so newer spending/budget changes survive.
val budgetRevisionStoreKey = longPreferencesKey("budgetRevision")

// Tombstones are purged after this window on app start (bills + receipt files included).
const val SOFT_DELETE_RETENTION_DAYS = 30L

// Automation audit rows are cheap but unbounded; keep only the newest ones.
const val RULE_AUDIT_RETENTION = 500

private const val PURGE_CHUNK_SIZE = 500

// Merchant backfill can touch thousands of rows; stay under SQLite's bind limit.
private const val CATEGORY_BACKFILL_CHUNK = 500
internal val pendingCategoryNormalizationKey = stringPreferencesKey("pendingCategoryNormalization")
private val pendingCategoryMetadataKey = stringPreferencesKey("pendingCategoryNormalizationMetadata")
private val normalizationMutex = Mutex()

// Exact-undo snapshot of the budget counters. Raw DataStore strings on purpose: undo
// writes them back verbatim (no BigDecimal re-scaling, no date re-derivation).
// Corrupt or wrong-typed budget counters: keep the app usable (ZERO), but leave a
// trace instead of silently showing "no budget".
private fun String?.toCounterOrZero(counterName: String): BigDecimal {
    val raw = this ?: return BigDecimal.ZERO
    return raw.toBigDecimalOrNull() ?: run {
        Log.e("SpendsRepository", "Corrupt $counterName counter")
        BigDecimal.ZERO
    }
}

data class BudgetCounterSnapshot(
    val spent: String? = null,
    val spentFromDailyBudget: String? = null,
    val dailyBudget: String? = null,
    val overspendNotified: Boolean? = null,
)

// One soft-deleted row plus the counters captured before its removal (`counters`) and
// the budget revision produced by that removal. Undo restores the exact pre-removal
// snapshot only while the counters are unchanged since then; otherwise it re-applies the
// restored row against the current counters so newer spending/budget changes survive.
data class RemovedEntry(
    val transaction: Transaction,
    val counters: BudgetCounterSnapshot? = null,
    val revisionAfterRemoval: Long = 0,
)

// A bulk removal shares one counter snapshot (the batch was applied once).
data class RemovedBatch(
    val entries: List<RemovedEntry>,
    val counters: BudgetCounterSnapshot? = null,
    val revisionAfterRemoval: Long = 0,
)

private data class AddSpendOutcome(
    val saved: Boolean,
    val notifyOverspend: Boolean = false,
)

// What a category rename/delete touched, so the management sheet can confirm with real
// numbers instead of a generic warning.
data class NormalizationSnapshot(
    val tags: List<NameUsage> = emptyList(),
    val categories: List<NameUsage> = emptyList(),
)

data class CategoryMaintenanceResult(
    val transactions: Int = 0,
    val archived: Int = 0,
    val merchantRules: Int = 0,
    val keywordRules: Int = 0,
    val billItems: Int = 0,
    val automationRules: Int = 0,
    val hadCap: Boolean = false,
) {
    val totalRows: Int get() = transactions + archived
}

// Fire the instant overspend notification only once per crossing: when spending was at or
// under the daily budget before this transaction and went over with it, and we haven't
// already notified for this crossing.
fun shouldNotifyOverspend(
    wasOver: Boolean,
    nowOver: Boolean,
    alreadyNotified: Boolean,
): Boolean = nowOver && !wasOver && !alreadyNotified

class SpendsRepository @Inject constructor(
    @ApplicationContext val context: Context,
    private val transactionDao: TransactionDao,
    private val savedTagDao: SavedTagDao,
    private val savedCategoryDao: SavedCategoryDao,
    private val budgetPeriodDao: BudgetPeriodDao,
    private val getCurrentDateUseCase: GetCurrentDateUseCase,
    private val categoryAssignmentScheduler: CategoryAssignmentScheduler,
    private val categoryAssigner: CategoryAssigner,
    private val categoryCapTracker: CategoryCapTracker,
    private val budgetCalculator: BudgetCalculator,
    private val accountDao: AccountDao,
    private val db: DatabaseModule,
    private val billDetailDao: BillDetailDao,
    private val budgetAlertTracker: BudgetAlertTracker,
) {
    // Local mood tagging shares the same DAO as the Hilt scheduler; this instance keeps the
    // repository constructor stable for existing test harnesses while coalescing saves.
    private val moodTaggingScheduler by lazy {
        com.danilkinkin.buckwheat.mood.MoodTaggingScheduler(context, transactionDao)
    }

    // Serializes the counter read-modify-write sections of add/edit/remove/undo so two
    // concurrent saves cannot both read the same stale total and write back only the last
    // one (#10), and so an undo always sees the counters its removal produced (#9).
    private val spendMutex = Mutex()
    fun getAllTransactions(): Flow<List<Transaction>> = transactionDao.getAll()
    fun getAllArchivedTransactions(): Flow<List<ArchivedTransaction>> = budgetPeriodDao.getAllArchived()

    suspend fun setPaymentMethod(uid: Int, archived: Boolean, method: String?) {
        if (archived) budgetPeriodDao.setPaymentMethod(uid, method)
        else transactionDao.setPaymentMethod(uid, method)
    }
    fun getAllBudgetPeriods(): Flow<List<BudgetPeriod>> = budgetPeriodDao.getAll()
    fun getAllSpends(): Flow<List<Transaction>> = transactionDao.getAll(TransactionType.SPENT)

    suspend fun clearMoodHistory() {
        transactionDao.clearTransactionMoods()
        transactionDao.clearArchivedMoods()
    }

    // ── Multi-account support (Item 2) ──────────────────────────────────────────────
    // Balances are lifetime figures (initial + income − spent over current + archived
    // rows); see AccountBalances. Archived accounts stay in the balance map so their
    // history never disappears from totals.
    fun getAccounts(): Flow<List<Account>> = accountDao.getAll()

    fun getAllAccounts(): Flow<List<Account>> = accountDao.getAllIncludingArchived()

    fun getAccountBalances(): Flow<Map<Long, BigDecimal>> = combine(
        accountDao.getAllIncludingArchived(),
        transactionDao.getAll(),
        budgetPeriodDao.getAllArchived(),
        db.balanceSnapshotDao().getAll(),
    ) { accounts, transactions, archived, snapshots ->
        AccountBalances.calculate(accounts, transactions, archived, snapshots)
    }

    // Balance checkpoints: user-confirmed real balances per account (see BalanceSnapshot).
    // The latest one supersedes older history; nothing else in the app changes.
    fun getBalanceSnapshots(): Flow<List<BalanceSnapshot>> = db.balanceSnapshotDao().getAll()

    suspend fun saveBalanceSnapshot(
        accountId: Long,
        balance: BigDecimal,
        date: Date = getCurrentDateUseCase(),
        note: String = "",
    ): Long = db.balanceSnapshotDao().insert(
        BalanceSnapshot(accountId = accountId, balance = balance, date = date, note = note.trim())
    )

    suspend fun deleteBalanceSnapshot(id: Long) {
        db.balanceSnapshotDao().deleteById(id)
    }

    suspend fun getDefaultAccountId(): Long? =
        com.danilkinkin.buckwheat.accounts.AccountBalances.defaultAccountId(accountDao.getAllNow())

    // ── Budget account scope (F11 phase 2) ──────────────────────────────────────────
    // Empty account ids = every account counts. Rows without an account (legacy data)
    // resolve to the default account, the same rule balances use; when that is unknown
    // they are kept rather than silently dropped from the budget.
    private suspend fun isInBudgetScope(
        transaction: Transaction,
        accountIdsRaw: String?,
        defaultAccountId: Long? = null,
    ): Boolean {
        val scope = parseAccountIds(accountIdsRaw)
        if (scope.isEmpty()) return true
        val effectiveDefault = defaultAccountId
            ?: if (transaction.accountId == null) getDefaultAccountId() else null
        return isAccountInBudgetScope(transaction.accountId, scope, effectiveDefault)
    }

    // Pin one account as the default (new spends + null-account legacy rows resolve
    // here). Transactional in the DAO; archiving the pinned account clears the flag
    // so the lowest-id fallback takes over cleanly.
    suspend fun setDefaultAccount(id: Long) {
        accountDao.setDefaultAccountTx(id)
    }

    suspend fun createAccount(
        name: String,
        type: com.danilkinkin.buckwheat.data.entities.AccountType,
        currencyCode: String = "",
        initialBalance: BigDecimal = BigDecimal.ZERO,
        last4Digits: String = "",
        creditLimit: BigDecimal = BigDecimal.ZERO,
        icon: String = "",
        color: Int = -1,
        bankGroup: String = "",
        defaultMethod: String = "",
        debitCards: String = "",
    ): Long = accountDao.insert(
        Account(
            name = name.trim(),
            type = type,
            currencyCode = currencyCode.trim(),
            initialBalance = initialBalance,
            last4Digits = last4Digits.trim(),
            creditLimit = creditLimit,
            icon = icon,
            color = color,
            bankGroup = bankGroup,
            defaultMethod = defaultMethod,
            debitCards = debitCards,
        )
    )

    suspend fun updateAccount(account: Account) {
        accountDao.update(account)
    }

    // Archive (never hard-delete): transactions keep pointing at the account and its
    // balance stays computable. The last remaining active account cannot be archived —
    // the editor always needs somewhere to record new spends.
    suspend fun archiveAccount(id: Long): Boolean {
        val active = accountDao.getAllNow().filter { !it.archived }
        if (active.size <= 1) return false
        val wasDefault = accountDao.getById(id)?.isDefault == true
        accountDao.archiveById(id)
        if (wasDefault) accountDao.clearDefaults()
        return true
    }

    suspend fun unarchiveAccount(id: Long) {
        accountDao.unarchiveById(id)
    }

    // A mistyped transfer must be removable: the row becomes a tombstone (balances are
    // derived from live rows, so no counter adjustments are needed) and is purged later.
    suspend fun deleteTransfer(uid: Int) {
        transactionDao.markDeletedById(uid, getCurrentDateUseCase().time)
    }

    // Move money between accounts as a single TRANSFER row (value is the amount leaving
    // the source account into toAccountId). No budget counters change: a transfer is
    // neither spend nor income for the period budget.
    suspend fun transfer(
        fromAccountId: Long,
        toAccountId: Long,
        amount: BigDecimal,
        date: Date = getCurrentDateUseCase(),
        comment: String = "",
    ): Boolean {
        val value = AccountBalances.transferValue(amount) ?: return false
        val accounts = accountDao.getAllNow()
        val from = accounts.firstOrNull { it.id == fromAccountId }
        val to = accounts.firstOrNull { it.id == toAccountId }
        if (!AccountBalances.canTransfer(from, to, currentCurrencyCode())) return false
        transactionDao.insert(
            Transaction(
                type = TransactionType.TRANSFER,
                value = value,
                date = date,
                comment = canonicalizeTagName(comment),
                accountId = fromAccountId,
                toAccountId = toAccountId,
            )
        )
        return true
    }

    fun getTransactionsInRange(startDate: Date, endDate: Date): Flow<List<Transaction>> =
        transactionDao.getAll(startDate.time, endDate.time)
    fun getSpendsInRange(startDate: Date, endDate: Date): Flow<List<Transaction>> =
        transactionDao.getAll(TransactionType.SPENT, startDate.time, endDate.time)

    fun getAllTags(): Flow<List<String>> = combine(
        transactionDao.getAll(),
        budgetPeriodDao.getAllArchived(),
        savedTagDao.getAll().map { tags -> tags.map { it.name } },
        context.settingsDataStore.data,
    ) { transactions, archived, savedTags, prefs ->
        val split = splitTagNotes(prefs)
        val transactionTags = deriveTags(transactions.map { NameNormalizer.storedTag(it.comment, it.note, split) })
        val archivedTags = deriveTags(archived.map { NameNormalizer.storedTag(it.comment, it.note, split) })
        // Case/space duplicates collapse to the saved spelling first, then the most used
        // transaction spelling, instead of showing "Milk" and "milk" as two chips.
        val ordered = savedTags + transactionTags + archivedTags
        val seen = LinkedHashMap<String, String>()
        ordered.forEach { name ->
            val clean = NameNormalizer.normalizeWhitespace(name)
            if (clean.isNotEmpty()) seen.putIfAbsent(NameNormalizer.normalizeKey(clean), clean)
        }
        seen.values.toList()
    }

    // Distinct non-null category values referenced by transactions (current period only —
    // archived records don't carry a category column) merged with the user's saved custom
    // categories. Categories that exist only on transactions (e.g. a saved category that was
    // later deleted) surface here so the management sheet can offer to re-save them.
    fun getAllCategories(): Flow<List<String>> = combine(
        transactionDao.getAll().map { it.mapNotNull { t -> t.category }.distinct() },
        savedCategoryDao.getAll().map { categories -> categories.map { it.name } },
    ) { transactionCategories, savedCategories ->
        val ordered = savedCategories + transactionCategories
        val seen = LinkedHashMap<String, String>()
        ordered.forEach { name ->
            val clean = NameNormalizer.normalizeWhitespace(name)
            if (clean.isNotEmpty()) seen.putIfAbsent(NameNormalizer.normalizeKey(clean), clean)
        }
        seen.values.toList()
    }

    private fun deriveTags(comments: List<String>): List<String> =
        comments
            .asSequence()
            .filter { it.isNotEmpty() }
            .groupBy { it }
            .map { it.key to it.value.size }
            .sortedBy { -it.second }
            .map { it.first }
            .distinct()
            .toList()

    // ── Tag/category name normalization ─────────────────────────────────────────────

    private fun splitTagNotes(prefs: androidx.datastore.preferences.core.Preferences): Boolean =
        (prefs[booleanPreferencesKey("splitSpendNotes")] ?: true) &&
            (prefs[booleanPreferencesKey("transactionNotesEnabled")] ?: true)

    private suspend fun splitTagNotes(): Boolean = splitTagNotes(context.settingsDataStore.data.first())

    private suspend fun existingTagNames(): List<String> {
        val split = splitTagNotes()
        return buildList {
            addAll(savedTagDao.getAllNow().map { it.name })
            addAll(transactionDao.getAllNow().map { NameNormalizer.storedTag(it.comment, it.note, split) })
            addAll(budgetPeriodDao.getAllArchivedNow().map { NameNormalizer.storedTag(it.comment, it.note, split) })
            addAll(db.recurringDao().getAllNow().map { NameNormalizer.storedTag(it.comment, null, split) })
            db.ruleDao().getAllNow().forEach { rule ->
                RuleJson.decodeActions(rule.actionsJson).forEach { action ->
                    if (action.type == com.danilkinkin.buckwheat.rules.RuleActionType.APPEND_TAG ||
                        action.type == com.danilkinkin.buckwheat.rules.RuleActionType.REMOVE_TAG
                    ) {
                        add(action.value)
                    }
                }
            }
        }.filter { it.isNotBlank() }.distinctBy { NameNormalizer.normalizeKey(it) }
    }

    suspend fun saveTag(name: String) = normalizationMutex.withLock {
        if (name.isBlank()) return@withLock
        val key = NameNormalizer.normalizeKey(name)
        if (savedTagDao.getAllNow().any { NameNormalizer.normalizeKey(it.name) == key }) return@withLock
        savedTagDao.insert(SavedTag(NameNormalizer.canonicalizeName(name, existingTagNames())))
    }

    suspend fun saveCategory(name: String, emoji: String) = normalizationMutex.withLock {
        val clean = NameNormalizer.normalizeWhitespace(name)
        if (clean.isBlank() || SpendCategory.fromStored(clean) != null) return@withLock
        if (savedCategoryDao.getAllNow().any {
                NameNormalizer.normalizeKey(it.name) == NameNormalizer.normalizeKey(clean)
            }) return@withLock
        savedCategoryDao.insert(SavedCategory(
            name = NameNormalizer.canonicalizeCategory(clean, existingCategoryNames()),
            emoji = emoji,
        ))
    }

    private suspend fun existingCategoryNames(): List<String> = buildList {
        addAll(SpendCategory.entries.map { it.name })
        addAll(savedCategoryDao.getAllNow().map { it.name })
        addAll(transactionDao.getAllNow().mapNotNull { it.category })
        addAll(budgetPeriodDao.getAllArchivedNow().mapNotNull { it.category })
        addAll(db.recurringDao().getAllNow().mapNotNull { it.category })
        addAll(db.merchantRuleDao().getAllNow().map { it.category })
        addAll(db.categoryKeywordRuleDao().getAllNow().map { it.category })
        db.ruleDao().getAllNow().forEach { rule ->
            RuleJson.decodeActions(rule.actionsJson).forEach { action ->
                if (action.type == com.danilkinkin.buckwheat.rules.RuleActionType.SET_CATEGORY) {
                    add(action.value)
                }
            }
        }
    }.filter { it.isNotBlank() }.distinctBy { NameNormalizer.normalizeKey(it) }

    private suspend fun canonicalizeCategoryName(raw: String?): String? {
        val clean = raw?.let { NameNormalizer.normalizeWhitespace(it) }.orEmpty()
        if (clean.isEmpty()) return null
        return NameNormalizer.canonicalizeCategory(clean, existingCategoryNames())
    }

    private suspend fun canonicalizeTagName(raw: String): String {
        val clean = NameNormalizer.normalizeWhitespace(raw)
        if (clean.isEmpty()) return ""
        return NameNormalizer.canonicalizeTagName(clean, existingTagNames())
    }

    private fun canonicalizeTransactionWith(
        transaction: Transaction,
        tags: List<String>,
        categories: List<String>,
        splitNotes: Boolean,
    ): Transaction {
        val comment = NameNormalizer.canonicalizeComment(transaction.comment, tags, transaction.note, splitNotes)
        val category = transaction.category
            ?.takeIf { it.isNotBlank() }
            ?.let { NameNormalizer.canonicalizeCategory(it, categories) }
        if (comment == transaction.comment && category == transaction.category) return transaction
        return transaction.copy(comment = comment, category = category).also { it.uid = transaction.uid }
    }

    private suspend fun canonicalizeTransaction(transaction: Transaction): Transaction =
        canonicalizeTransactionWith(transaction, existingTagNames(), existingCategoryNames(), splitTagNotes())

    // Full scan used by the normalization review page. Counts are usages, not money.
    suspend fun loadNormalizationSnapshot(): NormalizationSnapshot {
        recoverCategoryNormalization()
        val split = splitTagNotes()
        val transactions = transactionDao.getAllNow()
        val archived = budgetPeriodDao.getAllArchivedNow()
        val savedTags = savedTagDao.getAllNow()
        val savedCategories = savedCategoryDao.getAllNow()
        val recurring = db.recurringDao().getAllNow()
        val rules = db.ruleDao().getAllNow()
        val tagUsages = mutableListOf<NameUsage>()
        transactions.forEach { tagUsages += NameUsage(NameNormalizer.storedTag(it.comment, it.note, split), 1) }
        archived.forEach { tagUsages += NameUsage(NameNormalizer.storedTag(it.comment, it.note, split), 1) }
        recurring.forEach { tagUsages += NameUsage(NameNormalizer.storedTag(it.comment, null, split), 1) }
        savedTags.forEach { tagUsages += NameUsage(it.name, 1, isSaved = true) }
        rules.forEach { rule ->
            RuleJson.decodeActions(rule.actionsJson).forEach { action ->
                if ((action.type == com.danilkinkin.buckwheat.rules.RuleActionType.APPEND_TAG ||
                        action.type == com.danilkinkin.buckwheat.rules.RuleActionType.REMOVE_TAG) &&
                    action.value.isNotBlank()
                ) {
                    tagUsages += NameUsage(action.value, 1, isSaved = true)
                }
            }
        }

        val categoryUsages = mutableListOf<NameUsage>()
        transactions.forEach { tx ->
            tx.category?.takeIf { it.isNotBlank() }?.let { categoryUsages += NameUsage(it, 1) }
        }
        archived.forEach { tx ->
            tx.category?.takeIf { it.isNotBlank() }?.let { categoryUsages += NameUsage(it, 1) }
        }
        recurring.forEach { tx ->
            tx.category?.takeIf { it.isNotBlank() }?.let { categoryUsages += NameUsage(it, 1) }
        }
        savedCategories.forEach { categoryUsages += NameUsage(it.name, 1, isSaved = true) }
        db.tagNormalizationDao().billCategories().forEach { categoryUsages += NameUsage(it, 0) }
        db.merchantRuleDao().getAllNow().forEach {
            if (it.category.isNotBlank()) categoryUsages += NameUsage(it.category, 1, isSaved = true)
        }
        db.categoryKeywordRuleDao().getAllNow().forEach {
            if (it.category.isNotBlank()) categoryUsages += NameUsage(it.category, 1, isSaved = true)
        }
        rules.forEach { rule ->
            RuleJson.decodeActions(rule.actionsJson).forEach { action ->
                if (action.type == com.danilkinkin.buckwheat.rules.RuleActionType.SET_CATEGORY &&
                    action.value.isNotBlank()
                ) {
                    categoryUsages += NameUsage(action.value, 1, isSaved = true)
                }
            }
        }
        parseCategoryCaps(context.settingsDataStore.data.first()[categoryCapsStoreKey]).keys.forEach {
            categoryUsages += NameUsage(it, 0, isSaved = true)
        }
        return NormalizationSnapshot(tagUsages, categoryUsages)
    }

    fun getBudget() = context.budgetDataStore.data.map {
        it[budgetStoreKey].toCounterOrZero("budget").setScale(2, RoundingMode.HALF_EVEN)
    }

    fun getSpent() = context.budgetDataStore.data.map {
        it[spentStoreKey].toCounterOrZero("spent").setScale(2, RoundingMode.HALF_EVEN)
    }

    fun getDailyBudget() = context.budgetDataStore.data.map {
        it[dailyBudgetStoreKey].toCounterOrZero("dailyBudget").setScale(2, RoundingMode.HALF_EVEN)
    }

    fun getSpentFromDailyBudget() = context.budgetDataStore.data.map {
        it[spentFromDailyBudgetStoreKey].toCounterOrZero("spentFromDailyBudget")
            .setScale(2, RoundingMode.HALF_EVEN)
    }

    // True period spend total: the rolled-over counter plus today's spends (which live in
    // spentFromDailyBudget until the day rollover merges them into spent). Prefer this
    // over getSpent() anywhere a single "spent this period" figure is shown or sent.
    fun getPeriodSpent() = combine(getSpent(), getSpentFromDailyBudget()) { spent, todaySpent ->
        (spent + todaySpent).setScale(2, RoundingMode.HALF_EVEN)
    }

    fun getStartPeriodDate() = context.budgetDataStore.data.map {
        it[startPeriodDateStoreKey]?.let { value -> Date(value) } ?: getCurrentDateUseCase()
    }

    fun getFinishPeriodDate() = context.budgetDataStore.data.map {
        it[finishPeriodDateStoreKey]?.let { value -> Date(value) }
    }

    fun getFinishPeriodActualDate() = context.budgetDataStore.data.map {
        it[finishPeriodActualDateStoreKey]?.let { value -> Date(value) }
    }

    fun getLastChangeDailyBudgetDate() = context.budgetDataStore.data.map {
        it[lastChangeDailyBudgetDateStoreKey]?.let { value -> Date(value) }
    }

    fun getLastRecurringAppliedDate() = context.budgetDataStore.data.map {
        it[lastRecurringAppliedDateStoreKey]?.let { value -> Date(value) }
    }

    // Records that the daily-budget redistribution prompt was handled for today, without
    // folding spentFromDailyBudget (used when the user dismisses the ASK sheet).
    suspend fun markDailyBudgetDistributionHandled() {
        context.budgetDataStore.edit {
            it[lastChangeDailyBudgetDateStoreKey] = roundToDay(getCurrentDateUseCase()).time
        }
    }

    suspend fun setLastRecurringAppliedDate(date: Date) {
        context.budgetDataStore.edit {
            it[lastRecurringAppliedDateStoreKey] = roundToDay(date).time
        }
    }

    fun getCurrency() = context.budgetDataStore.data.map {
        it[currencyStoreKey]?.let { value ->
            ExtendCurrency.getInstance(value)
        } ?: ExtendCurrency.getInstance("INR")
    }

    // Account scope of the active plan (empty = every account). Reports use it so their
    // totals match the budget counters instead of mixing in out-of-scope rows.
    fun getBudgetAccountIds() = context.budgetDataStore.data.map {
        it[budgetAccountIdsStoreKey].orEmpty()
    }

    fun getRestedBudgetDistributionMethod() = context.budgetDataStore.data.map { it ->
        it[restedBudgetDistributionMethodStoreKey]?.let { value ->
            runCatching {
                RestedBudgetDistributionMethod.valueOf(value)
            }.getOrDefault(RestedBudgetDistributionMethod.ASK)
        } ?: RestedBudgetDistributionMethod.ASK
    }

    fun getHideOverspendingWarn() = context.budgetDataStore.data.map {
        it[hideOverspendingWarnStoreKey] ?: false
    }


    suspend fun changeDisplayCurrency(currency: ExtendCurrency) {
        context.budgetDataStore.edit {
            it[currencyStoreKey] = currency.value ?: ""
        }
    }

    suspend fun changeRestedBudgetDistributionMethod(method: RestedBudgetDistributionMethod) {
        context.budgetDataStore.edit {
            it[restedBudgetDistributionMethodStoreKey] = method.toString()
        }
    }

    // Moves the leftover of today's allowance into the goal with the nearest target
    // date - the same movement as the per-goal "Use leftover" button, without its
    // completion events. Returns the moved amount (zero when nothing moved).
    suspend fun allocateLeftoverToNearestGoal(): BigDecimal {
        val leftover = (
            (getDailyBudget().first()) - (getSpentFromDailyBudget().first())
            ).coerceAtLeast(BigDecimal.ZERO)
        if (leftover <= BigDecimal.ZERO) return BigDecimal.ZERO
        val goal = nearestGoal(db.savingsGoalDao().getAllNow()) ?: return BigDecimal.ZERO
        val remaining = (goal.targetAmount - goal.currentAmount).max(BigDecimal.ZERO)
        val amount = leftover.min(remaining)
        if (amount <= BigDecimal.ZERO || howMuchBudgetRest() < amount) return BigDecimal.ZERO
        val goalTx = Transaction(
            type = TransactionType.SPENT,
            value = amount,
            date = Date(),
            comment = "\u2192 ${goal.name}",
        )
        val newAmount = goal.currentAmount + amount
        val updatedGoal = goal.copy(
            currentAmount = newAmount,
            completed = newAmount >= goal.targetAmount,
        )
        // The spend row and the goal credit commit in the same Room transaction: a blocked
        // rule leaves both untouched, and a failed goal update rolls the spend back.
        val result = try {
            addSpent(
                goalTx,
                insideTransaction = { db.savingsGoalDao().update(updatedGoal) },
            )
        } catch (e: Exception) {
            Log.e("SpendsRepository", "allocateLeftover: goal credit failed", e)
            context.errorForReport = e.stackTraceToString()
            return BigDecimal.ZERO
        }
        if (result.blocked || result.saveFailed || goalTx.uid == 0) return BigDecimal.ZERO
        return amount
    }

    suspend fun hideOverspendingWarn(hide: Boolean) {
        context.budgetDataStore.edit {
            it[hideOverspendingWarnStoreKey] = hide
        }
    }

    suspend fun setBudget(
        newBudget: BigDecimal,
        newFinishDate: Date,
        newStartDate: Date? = null,
        scope: BudgetScope = BudgetScope(),
    ) {
        spendMutex.withLock {
            val oldSpent = getSpent().firstOrNull() ?: BigDecimal.ZERO
            val hasStoredTransactions = transactionDao.getAll().first()
                .any { it.type == TransactionType.SPENT }
            // Also check for archived transactions (e.g. from CSV imports for past periods)
            val hasArchivedTransactions = budgetPeriodDao.getAllArchived().first()
                .any { it.type == TransactionType.SPENT }
            val startDate = normalizePeriodStart(
                newStartDate ?: getCurrentDateUseCase(),
                newFinishDate,
                getCurrentDateUseCase(),
            )
            if (oldSpent > BigDecimal.ZERO || hasStoredTransactions || hasArchivedTransactions) {
                archiveCurrentPeriod(startDate)
            }

            context.budgetDataStore.edit {
                it[budgetStoreKey] = newBudget.toString()
                it[spentStoreKey] = BigDecimal.ZERO.toString()
                it[dailyBudgetStoreKey] = BigDecimal.ZERO.toString()
                it[spentFromDailyBudgetStoreKey] = BigDecimal.ZERO.toString()
                it[lastChangeDailyBudgetDateStoreKey] = roundToDay(getCurrentDateUseCase()).time
                it[startPeriodDateStoreKey] = startDate.time
                it[finishPeriodDateStoreKey] = Date(roundToDay(newFinishDate).time + DAY - 1000).time
                // The plan's amounts are in the currency that was active when it was set; a later
                // display-currency switch pauses it instead of silently reinterpreting the numbers.
                it[budgetCurrencyStoreKey] = it[currencyStoreKey].orEmpty()
                it[budgetPeriodTypeStoreKey] = scope.periodType
                it[budgetTrackTypeStoreKey] = scope.trackType
                it[budgetTypeStoreKey] = scope.budgetType
                it[budgetAccountIdsStoreKey] = normalizeAccountIds(scope.accountIds)
                it.remove(finishPeriodActualDateStoreKey)
                it[budgetRevisionStoreKey] = (it[budgetRevisionStoreKey] ?: 0L) + 1L
            }

            // Wipe only the old budget-marker rows — real INCOME (imported salary etc.)
            // must survive a budget change. Out-of-period rows survive archiveCurrentPeriod.
            transactionDao.getAllNow()
                .filter { it.isBudgetMarker }
                .forEach { transactionDao.deleteByIdHard(it.uid) }
            transactionDao.insert(
                Transaction(
                    TransactionType.INCOME,
                    newBudget,
                    startDate,
                    isBudgetMarker = true,
                )
            )

            // Rebuild the period counters from the rows that actually survived into the new
            // period (confirmed screenshots, pre-existing spends) BEFORE deriving the daily
            // allowance, so the fresh plan reflects real spending instead of starting at zero (#12).
            reconcileCountersLocked()
            setDailyBudgetLocked(whatBudgetForDay(), foldSpentFromDaily = false)

            hideOverspendingWarn(false)

            // New period: reset per-category cap crossing bookkeeping so the 80%/100% alerts
            // can fire again against the fresh period's spend totals.
            categoryCapTracker.clearCategoryCapNotifiedNow()

            // A new plan starts with a clean overall-budget alert ledger as well.
            budgetAlertTracker.clearBudgetAlertNotified()
        }
    }

    private suspend fun archiveCurrentPeriod(newPeriodStartDate: Date) {
        val transactions = transactionDao.getAll().firstOrNull() ?: emptyList()
        if (transactions.isEmpty()) return

        val startDate = getStartPeriodDate().firstOrNull()
            ?: transactions.minOf { it.date }
        val finishDate = getFinishPeriodDate().firstOrNull()
            ?: transactions.maxOf { it.date }
        // When a new period starts before the old period's scheduled finish,
        // cap the archived period's finish date at the new start date so
        // "vs previous" comparisons remain valid (the previous period
        // effectively ended when the new one began).
        val actualFinishDate = getFinishPeriodActualDate().firstOrNull()
        val cappedFinishDate = if (finishDate.after(newPeriodStartDate)) {
            newPeriodStartDate
        } else {
            finishDate
        }

        // Only archive transactions that belong to this period. Out-of-period rows
        // (e.g. CSV imports for the next period, recurring backfill before the start)
        // must stay in the active table — they are scope-guarded and must not be
        // archived into a past period.
        val inPeriod = transactions.filter {
            !it.date.before(startDate) && !it.date.after(cappedFinishDate)
        }
        val spends = inPeriod.filter { it.type == TransactionType.SPENT }

        if (inPeriod.isEmpty()) return

        val oldBudget = getBudget().firstOrNull() ?: BigDecimal.ZERO
        val currencyCode = currentCurrencyCode()
        // Scope snapshot of the plan that is being archived. All rows are archived (they
        // feed lifetime account balances), but total_spent counts only in-scope accounts.
        val scopePrefs = context.budgetDataStore.data.first()
        val scope = parseAccountIds(scopePrefs[budgetAccountIdsStoreKey])
        val defaultAccountId = if (scope.isNotEmpty()) getDefaultAccountId() else null

        val totalSpent = spends
            .filter { isAccountInBudgetScope(it.accountId, scope, defaultAccountId) }
            .fold(BigDecimal.ZERO) { acc, v -> acc + v.value }

        val periodId = budgetPeriodDao.insert(
            BudgetPeriod(
                budget = oldBudget,
                startDate = startDate,
                finishDate = cappedFinishDate,
                actualFinishDate = actualFinishDate?.takeIf { !it.after(cappedFinishDate) },
                currencyCode = currencyCode,
                totalSpent = totalSpent,
                periodType = scopePrefs[budgetPeriodTypeStoreKey] ?: PERIOD_TYPE_CUSTOM,
                trackType = scopePrefs[budgetTrackTypeStoreKey] ?: TRACK_TYPE_ALL,
                budgetType = scopePrefs[budgetTypeStoreKey] ?: BUDGET_TYPE_EXPENSE,
                accountIds = normalizeAccountIds(scopePrefs[budgetAccountIdsStoreKey].orEmpty()),
                paused = isBudgetPaused(
                    scopePrefs[budgetCurrencyStoreKey],
                    scopePrefs[currencyStoreKey],
                ),
            )
        )

        budgetPeriodDao.insertArchivedTransactions(
            inPeriod.map { tx ->
                ArchivedTransaction(
                    periodId = periodId.toInt(),
                    type = tx.type,
                    value = tx.value,
                    date = tx.date,
                    comment = tx.comment,
                    category = tx.category,
                    paymentMethod = tx.paymentMethod,
                    note = tx.note,
                    accountId = tx.accountId,
                    toAccountId = tx.toAccountId,
                    isBudgetMarker = tx.isBudgetMarker,
                    categoryLocked = tx.categoryLocked,
                    categorySource = tx.categorySource,
                    recurringTemplateId = tx.recurringTemplateId,
                    moodScore = tx.moodScore,
                    moodSource = tx.moodSource,
                )
            }
        )

        Log.d(
            "SpendsRepository",
            "Archived period #$periodId with ${inPeriod.size} transactions "
                    + "(${transactions.size - inPeriod.size} out-of-period kept)"
        )
    }

    suspend fun changeBudget(
        newBudget: BigDecimal,
        newFinishDate: Date,
        newStartDate: Date? = null,
        scope: BudgetScope? = null,
    ) {
        spendMutex.withLock {
            context.budgetDataStore.edit {
                it[budgetStoreKey] = newBudget.toString()
                it[lastChangeDailyBudgetDateStoreKey] = roundToDay(getCurrentDateUseCase()).time
                it[finishPeriodDateStoreKey] = Date(roundToDay(newFinishDate).time + DAY - 1000).time
                if (newStartDate != null) {
                    it[startPeriodDateStoreKey] = normalizePeriodStart(
                        newStartDate,
                        newFinishDate,
                        getCurrentDateUseCase(),
                    ).time
                }
                it[budgetCurrencyStoreKey] = it[currencyStoreKey].orEmpty()
                if (scope != null) {
                    it[budgetPeriodTypeStoreKey] = scope.periodType
                    it[budgetTrackTypeStoreKey] = scope.trackType
                    it[budgetTypeStoreKey] = scope.budgetType
                    it[budgetAccountIdsStoreKey] = normalizeAccountIds(scope.accountIds)
                }
                it.remove(finishPeriodActualDateStoreKey)
                it[budgetRevisionStoreKey] = (it[budgetRevisionStoreKey] ?: 0L) + 1L
            }

            // Only the synthetic budget-marker rows carry the budget amount; real income
            // (e.g. imported salary) must never be rewritten to the new budget.
            transactionDao.getAllNow()
                .filter { it.isBudgetMarker }
                .forEach { marker ->
                    transactionDao.update(marker.copy(value = newBudget).also { it.uid = marker.uid })
                }

            // The account scope may have changed: rebuild the period counters from the rows
            // that now fall inside it before re-deriving the daily allowance.
            reconcileCountersLocked()

            updateDailyBudgetLocked(whatBudgetForDay())
            // The amount changed: drop announced levels the counters no longer justify.
            budgetAlertTracker.resyncBudgetAlertNotified()
        }
    }

    suspend fun finishBudget(finishDate: Date) {
        context.budgetDataStore.edit {
            it[finishPeriodActualDateStoreKey] = finishDate.time
        }
    }

    suspend fun updateDailyBudget(newDailyBudget: BigDecimal) {
        spendMutex.withLock { updateDailyBudgetLocked(newDailyBudget) }
    }

    private suspend fun updateDailyBudgetLocked(newDailyBudget: BigDecimal) {
        context.budgetDataStore.edit {
            it[dailyBudgetStoreKey] = newDailyBudget.toString()
            it[lastChangeDailyBudgetDateStoreKey] = roundToDay(getCurrentDateUseCase()).time
            // Sync the overspend flag with the new budget: raising it clears a stale
            // notification, and after a day-change fold the fresh crossing can notify again.
            val spentFromDailyBudget = it[spentFromDailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
            it[overspendNotifiedStoreKey] = spentFromDailyBudget > newDailyBudget
            it[budgetRevisionStoreKey] = (it[budgetRevisionStoreKey] ?: 0L) + 1L
        }

        transactionDao.getAll(TransactionType.SET_DAILY_BUDGET).first().lastOrNull()
            ?.let { setDailyBudgetTransaction ->
                transactionDao.update(setDailyBudgetTransaction.copy(value = newDailyBudget).also { it.uid = setDailyBudgetTransaction.uid })
            }
    }

    suspend fun setDailyBudget(newDailyBudget: BigDecimal) {
        spendMutex.withLock { setDailyBudgetLocked(newDailyBudget, bumpRevision = true) }
    }

    /**
     * Automatic day-rollover distribution. It must not bump the budget revision:
     * undo of a removal made before the rollover is expected to restore the exact
     * pre-removal counters, and the rollover test relies on that snapshot path.
     * Explicit user changes go through [setDailyBudget] and do bump the revision.
     */
    suspend fun rolloverDailyBudget(newDailyBudget: BigDecimal) {
        spendMutex.withLock { setDailyBudgetLocked(newDailyBudget, bumpRevision = false) }
    }

    private suspend fun setDailyBudgetLocked(
        newDailyBudget: BigDecimal,
        foldSpentFromDaily: Boolean = true,
        bumpRevision: Boolean = true,
    ) {
        context.budgetDataStore.edit {
            val spent: BigDecimal = it[spentStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
            val spentFromDailyBudget: BigDecimal =
                it[spentFromDailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO

            it[dailyBudgetStoreKey] = newDailyBudget.toString()
            it[lastChangeDailyBudgetDateStoreKey] = roundToDay(getCurrentDateUseCase()).time
            if (foldSpentFromDaily) {
                it[spentStoreKey] = (spent + spentFromDailyBudget).toString()
                it[spentFromDailyBudgetStoreKey] = BigDecimal.ZERO.toString()
                it[overspendNotifiedStoreKey] = false
            } else {
                // A freshly created plan keeps in-period spending split by day; only the
                // daily allowance is initialized here.
                it[overspendNotifiedStoreKey] = spentFromDailyBudget > newDailyBudget
            }
            if (bumpRevision) {
                it[budgetRevisionStoreKey] = (it[budgetRevisionStoreKey] ?: 0L) + 1L
            }
        }

        transactionDao.insert(
            Transaction(
                TransactionType.SET_DAILY_BUDGET,
                newDailyBudget,
                getCurrentDateUseCase(),
            )
        )
    }

    suspend fun whatBudgetForDay(
        excludeCurrentDay: Boolean = false,
        applyTodaySpends: Boolean = false,
        notCommittedSpent: BigDecimal = BigDecimal.ZERO
    ): BigDecimal = budgetCalculator.whatBudgetForDay(excludeCurrentDay, applyTodaySpends, notCommittedSpent)

    suspend fun howMuchBudgetRest(): BigDecimal = budgetCalculator.howMuchBudgetRest()

    suspend fun howMuchNotSpent(
        excludeSkippedPart: Boolean = false,
    ): BigDecimal = budgetCalculator.howMuchNotSpent(excludeSkippedPart)

    suspend fun nextDayBudget(
        excludeSkippedPart: Boolean = false,
    ): BigDecimal = budgetCalculator.nextDayBudget(excludeSkippedPart)

    suspend fun howMuchSaved(): BigDecimal = budgetCalculator.howMuchSaved()

    // Self-heal: rebuild the period spend counters from the stored transaction rows so an
    // interrupted add/edit/remove (e.g. an app kill mid-write) never leaves the daily counters
    // permanently drifted. In-period SPENT rows dated today rebuild `spentFromDailyBudget`;
    // in-period rows from earlier days rebuild `spent`. Out-of-period rows are ignored.
    suspend fun reconcileCounters() {
        recoverCategoryNormalization()
        spendMutex.withLock { reconcileCountersLocked() }
    }

    private suspend fun reconcileCountersLocked() {
        val prefs = context.budgetDataStore.data.first()
        val startPeriodDate = prefs[startPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return
        val finishPeriodDate = prefs[finishPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return

        val today = getCurrentDateUseCase()
        val scope = parseAccountIds(prefs[budgetAccountIdsStoreKey])
        val defaultAccountId = if (scope.isNotEmpty()) getDefaultAccountId() else null
        val inPeriodSpends = transactionDao.getAllNow()
            .filter { it.type == TransactionType.SPENT }
            .filter { !it.date.before(startPeriodDate) && !it.date.after(finishPeriodDate) }
            .filter { isAccountInBudgetScope(it.accountId, scope, defaultAccountId) }

        val newSpentFromDailyBudget = inPeriodSpends
            .filter { isSameDay(it.date, today) }
            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
        val newSpent = inPeriodSpends
            .filter { !isSameDay(it.date, today) }
            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }

        context.budgetDataStore.edit {
            it[spentStoreKey] = newSpent.toString()
            it[spentFromDailyBudgetStoreKey] = newSpentFromDailyBudget.toString()
            it[budgetRevisionStoreKey] = (it[budgetRevisionStoreKey] ?: 0L) + 1L
        }

        // Rebuilt counters may be lower than before: drop stale announced levels.
        budgetAlertTracker.resyncBudgetAlertNotified()
    }

    // Automation rules run before any DataStore mutation: a BLOCK must never move
    // the budget counters. The result tells the editor why a save was
    // refused; applied rule names feed the audit list.
    //
    // learnMerchant is opt-in (the editor's "Remember for merchant" toggle): a user-picked
    // category on a new spend becomes a locked USER rule and backfills unlocked siblings.
    // Imports keep the default and never learn silently.
    suspend fun addSpent(
        newTransaction: Transaction,
        learnMerchant: Boolean = false,
        fromScreenshot: Boolean = false,
        insideTransaction: (suspend () -> Unit)? = null,
    ): RuleApplyResult {
        val evaluation = RuleEngine.evaluate(db.ruleDao().getActiveNow(), RuleTx.from(newTransaction))
        if (evaluation.blocked) {
            recordRuleApplications(evaluation, transactionUid = null)
            return RuleApplyResult(blockedByRuleName = evaluation.blockedByRuleName)
        }
        val transaction = canonicalizeTransaction(
            evaluation.tx.applyTo(newTransaction).withDefaultCategorySource()
        )
        // Resolve category synchronously for new spends so the saved row is never left
        // uncategorized when a merchant/keyword/seed rule matches. Background
        // CategoryAssigner still runs as a follow-up for rows no rule matched (line 1114).
        val txForSave = if (transaction.category.isNullOrBlank()) {
            val titleMatch = matchAssociatedTitle(ToolsStore.titles(context), transaction.comment)
            if (titleMatch != null) {
                transaction.copy(
                    category = titleMatch.category,
                    categorySource = CategorySource.RULE,
                    categoryLocked = false,
                ).also { it.uid = transaction.uid }
            } else {
                val inputs = categoryAssigner.resolverInputs()
                MerchantRuleResolver.resolveWithSource(
                    comment = transaction.comment,
                    merchantRules = inputs.merchantRules,
                    keywordRules = inputs.keywordRules,
                    seedCategories = inputs.seedCategories,
                )?.let { resolution ->
                    transaction.copy(
                        category = resolution.category,
                        categorySource = resolution.source,
                        categoryLocked = false,
                    ).also { it.uid = transaction.uid }
                } ?: transaction
            }
        } else {
            transaction
        }
        val outcome = addSpentInternal(txForSave, fromScreenshot, insideTransaction)
        if (!outcome.saved) {
            // Nothing persisted (missing budget dates/counters or a DataStore write failure):
            // report a distinct failure so the UI never plays SAVE_SUCCESS and keeps the draft.
            return RuleApplyResult(saveFailed = true)
        }
        transaction.uid = txForSave.uid
        newTransaction.uid = transaction.uid
        if (transaction.uid != 0) {
            recordRuleApplications(evaluation, transaction.uid)
            notifyLargeSpend(transaction)
            if (transaction.type == TransactionType.SPENT) moodTaggingScheduler.schedule()
        }
        // Only a category the user actually picked (and that no rule rewrote) teaches the
        // merchant. The row is already saved, so this is a pure follow-up.
        if (learnMerchant &&
            transaction.uid != 0 &&
            transaction.categorySource == CategorySource.USER &&
            transaction.category == canonicalizeCategoryName(newTransaction.category) &&
            !transaction.category.isNullOrBlank()
        ) {
            setSpentCategory(transaction, transaction.category)
        }
        return RuleApplyResult(appliedRuleNames = evaluation.applications.map { it.ruleName })
    }

    // A single spend that eats a quarter of the period budget deserves a heads-up even
    // when the period total still looks fine. Once per day, so an import cannot spam.
    private suspend fun notifyLargeSpend(transaction: Transaction) {
        if (transaction.type != TransactionType.SPENT) return
        val prefs = context.budgetDataStore.data.first()
        val budget = prefs[budgetStoreKey]?.toBigDecimalOrNull() ?: return
        if (budget <= BigDecimal.ZERO) return
        val percent = transaction.value
            .multiply(BigDecimal(100))
            .divide(budget, 0, RoundingMode.HALF_UP)
            .toInt()
        if (percent < LargeSpendNotifier.MIN_BUDGET_PERCENT) return
        LargeSpendNotifier.notifyIfLargeSpend(
            context = context,
            amount = transaction.value,
            currency = ExtendCurrency.getInstance(prefs[currencyStoreKey]),
            comment = transaction.comment,
            percentOfBudget = percent,
        )
    }

    // A category that reaches the write path without provenance came from the editor or a
    // user-facing dialog, so it is a user choice. Explicit sources (import, offline, AI,
    // rules, backup) are never overwritten; a cleared category clears the source too.
    // uid lives in the class body, so copy() drops it - carry it over explicitly.
    private fun Transaction.withDefaultCategorySource(): Transaction {
        val source = if (category.isNullOrBlank()) null else categorySource ?: CategorySource.USER
        if (source == categorySource) return this
        return copy(categorySource = source).also { it.uid = uid }
    }

    private suspend fun insertConfirmedAtomic(
        transaction: Transaction,
        insideTransaction: (suspend () -> Unit)?,
    ) {
        if (insideTransaction != null) {
            db.withTransaction {
                transaction.uid = transactionDao.insertConfirmed(transaction).toInt()
                insideTransaction()
            }
        } else {
            transaction.uid = transactionDao.insertConfirmed(transaction).toInt()
        }
    }

    private suspend fun addSpentInternal(
        newTransaction: Transaction,
        fromScreenshot: Boolean = false,
        insideTransaction: (suspend () -> Unit)? = null,
    ): AddSpendOutcome = spendMutex.withLock {
        addSpentInternalLocked(newTransaction, fromScreenshot, insideTransaction)
    }

    // Caller must hold spendMutex (or be the lock wrapper above).
    private suspend fun addSpentInternalLocked(
        newTransaction: Transaction,
        fromScreenshot: Boolean = false,
        insideTransaction: (suspend () -> Unit)? = null,
    ): AddSpendOutcome {
        // INCOME is not part of the spend plan: it is saved (analytics/reports read it) but
        // must never move the budget counters. Counting it as a spend inflated
        // spentFromDailyBudget/dailyBudget/spent.
        if (newTransaction.type == TransactionType.INCOME) {
            insertConfirmedAtomic(newTransaction, insideTransaction)
            if (newTransaction.category.isNullOrBlank()) {
                categoryAssignmentScheduler.schedule()
            }
            return AddSpendOutcome(saved = true)
        }

        // Read all needed DataStore values FIRST, before any modifications
        val prefs = context.budgetDataStore.data.first()
        // A confirmed screenshot is a history entry even before a budget exists.
        if (fromScreenshot && (prefs[startPeriodDateStoreKey] == null || prefs[finishPeriodDateStoreKey] == null)) {
            insertConfirmedAtomic(newTransaction, insideTransaction)
            if (newTransaction.category.isNullOrBlank()) categoryAssignmentScheduler.schedule()
            return AddSpendOutcome(saved = true)
        }
        val startPeriodDate = prefs[startPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return AddSpendOutcome(saved = false)
        val finishPeriodDate = prefs[finishPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return AddSpendOutcome(saved = false)

        // Out-of-period and out-of-scope rows never move the budget counters: the row is
        // still saved (and still feeds category caps / auto-assignment), it just is not
        // part of this budget plan.
        val outOfPeriod =
            newTransaction.date.before(startPeriodDate) || newTransaction.date.after(finishPeriodDate)
        val outOfScope = !isInBudgetScope(newTransaction, prefs[budgetAccountIdsStoreKey])
        if (outOfPeriod || outOfScope) {
            // Keep uid: bill_details references the expense by uid, so the row id must be known.
            insertConfirmedAtomic(newTransaction, insideTransaction)
            categoryCapTracker.checkCategoryCapAlert(newTransaction)
            if (newTransaction.category.isNullOrBlank()) {
                categoryAssignmentScheduler.schedule()
            }
            return AddSpendOutcome(saved = true)
        }

        // Counter read-modify-write + DB insert are serialized under spendMutex so two
        // concurrent saves cannot both read the same stale total and write back only the
        // last one (#10).
        val fresh = context.budgetDataStore.data.first()
        val dailyBudget = fresh[dailyBudgetStoreKey]?.toBigDecimal()
            ?: return AddSpendOutcome(saved = false)
        val spent = fresh[spentStoreKey]?.toBigDecimal()
            ?: return AddSpendOutcome(saved = false)
        val spentFromDailyBudget = fresh[spentFromDailyBudgetStoreKey]?.toBigDecimal()
            ?: return AddSpendOutcome(saved = false)
        val today = getCurrentDateUseCase()
        val isToday = isSameDay(newTransaction.date, today)

        var notifyOverspend = false
        var newSpentFromDailyBudget: BigDecimal? = null
        var newDailyBudget: BigDecimal? = null
        var newSpent: BigDecimal? = null
        var newOverspendNotified = false

        // Calculate new values
        if (isToday) {
            newSpentFromDailyBudget = spentFromDailyBudget + newTransaction.value
            val alreadyNotified = fresh[overspendNotifiedStoreKey] ?: false
            notifyOverspend = shouldNotifyOverspend(
                wasOver = spentFromDailyBudget > dailyBudget,
                nowOver = newSpentFromDailyBudget!! > dailyBudget,
                alreadyNotified = alreadyNotified,
            )
            newOverspendNotified = newSpentFromDailyBudget!! > dailyBudget
        } else {
            val restDays = countDays(finishPeriodDate, today).coerceAtLeast(1)
            val spreadDeltaSpentPerRestDays = newTransaction.value
                .divide(
                    restDays.toBigDecimal(),
                    2,
                    RoundingMode.HALF_EVEN,
                )

            newDailyBudget = (dailyBudget - spreadDeltaSpentPerRestDays)
            newSpent = (spent + newTransaction.value)
            newOverspendNotified = false
        }

        // Snapshot the counters before the edit: if the DB insert below fails, the
        // DataStore counters must not stay increased without a matching row.
        val counterSnapshot = BudgetCounterSnapshot(
            spent = fresh[spentStoreKey],
            spentFromDailyBudget = fresh[spentFromDailyBudgetStoreKey],
            dailyBudget = fresh[dailyBudgetStoreKey],
            overspendNotified = fresh[overspendNotifiedStoreKey],
        )

        // Update DataStore FIRST
        try {
            context.budgetDataStore.edit {
                if (isToday) {
                    it[spentFromDailyBudgetStoreKey] = newSpentFromDailyBudget!!.toString()
                    it[overspendNotifiedStoreKey] = newOverspendNotified
                } else {
                    it[dailyBudgetStoreKey] = newDailyBudget!!.toString()
                    it[spentStoreKey] = newSpent!!.toString()
                    it[overspendNotifiedStoreKey] = false
                }
                it[budgetRevisionStoreKey] = (it[budgetRevisionStoreKey] ?: 0L) + 1L
            }
        } catch (e: Exception) {
            Log.e("SpendsRepository", "addSpent DataStore update failed", e)
            context.errorForReport = e.stackTraceToString()
            return AddSpendOutcome(saved = false)
        }

        // Insert to DB AFTER successful DataStore update; a failed insert rolls the
        // counters back so they never drift from the saved rows. The optional callback
        // (e.g. savings-goal credit) commits in the same Room transaction (#15).
        try {
            insertConfirmedAtomic(newTransaction, insideTransaction)
        } catch (e: Exception) {
            Log.e("SpendsRepository", "addSpent insert failed, restoring counters", e)
            context.errorForReport = e.stackTraceToString()
            restoreCounters(counterSnapshot)
            throw e
        }

        // Keep current budget period's total_spent in sync so the stored column matches
        // the UI's dynamic calculation (Bug #2 fix).
        if (newTransaction.type == TransactionType.SPENT) {
            val currentPeriod = budgetPeriodDao.getAllNow().firstOrNull { period ->
                !newTransaction.date.before(period.startDate) && !newTransaction.date.after(period.finishDate)
            }
            currentPeriod?.let { period ->
                val currentTotal = period.totalSpent
                budgetPeriodDao.updateTotalSpent(
                    period.id,
                    (currentTotal + newTransaction.value).setScale(2, RoundingMode.HALF_EVEN),
                )
            }
        }

        if (notifyOverspend && (context.settingsDataStore.data.first()[overspendNotifyEnabledStoreKey] ?: false)) {
            val freshPrefs = context.budgetDataStore.data.first()
            val freshDailyBudget = freshPrefs[dailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
            val freshSpentFromDailyBudget =
                freshPrefs[spentFromDailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
            val currency = freshPrefs[currencyStoreKey]?.let { ExtendCurrency.getInstance(it) }
                ?: ExtendCurrency.none()
            OverspendingNotifier.notify(context, freshDailyBudget, freshSpentFromDailyBudget, currency)
        }

        categoryCapTracker.checkCategoryCapAlert(newTransaction)
        budgetAlertTracker.checkBudgetAlert()

        // Auto-assign a category (offline keywords, then the AI model) to records that have
        // none. Runs in the background on an application-scoped coroutine so the app never
        // blocks — the record is already saved by the time the AI provider answers.
        if (newTransaction.category.isNullOrBlank()) {
            categoryAssignmentScheduler.schedule()
        }
        return AddSpendOutcome(saved = true, notifyOverspend = notifyOverspend)
    }

    suspend fun importTransactions(
        transactions: List<Transaction>,
        statementMode: Boolean = false,
    ): Int {
        val existingTxs = transactionDao.getAll().first()
        val knownTags = existingTagNames()
        val knownCategories = existingCategoryNames()
        val split = splitTagNotes()
        val normalizedInput = transactions.map {
            canonicalizeTransactionWith(it, knownTags, knownCategories, split)
        }

        val defaultId = getDefaultAccountId()
        fun dayKey(tx: Transaction) = "${tx.accountId ?: defaultId}|${MerchantCategoryMemory.dayKey(tx)}"
        fun exactKey(tx: Transaction) =
            "${tx.accountId ?: defaultId}|${tx.type}|${tx.value.stripTrailingZeros().toPlainString()}|${tx.date.time}|${tx.comment}"

        val filtered: List<Transaction> = if (statementMode) {
            // Statement imports: multiset dedupe on the day key. A row is skipped only
            // when a previous import (or manual entry) already holds that many copies
            // of the same day+amount+merchant — legitimate repeats inside one
            // statement (two identical coffee spends) survive, and re-importing the
            // same file adds nothing. Archived rows count too, so re-imports after a
            // period rollover stay idempotent.
            val existingCounts = mutableMapOf<String, Int>()
            fun bump(key: String) {
                existingCounts[key] = (existingCounts[key] ?: 0) + 1
            }
            // Budget-marker rows are synthetic INCOME (not real money movement) and
            // must never count as existing copies blocking a real import.
            existingTxs.filter { !it.isBudgetMarker }
                .forEach { bump(dayKey(it)) }
            // An archived copy of a still-active row is the SAME spend, not a second
            // occurrence: dedupe before counting or a new identical row is skipped (BIZ-08).
            budgetPeriodDao.getAllArchivedNow()
                .filter { !it.isBudgetMarker }
                .map { it.toTransaction() }
                .let { archived -> archivedWithoutActiveCopies(existingTxs, archived) }
                .forEach { bump(dayKey(it)) }
            normalizedInput.filter { tx ->
                val key = dayKey(tx)
                val count = existingCounts[key] ?: 0
                if (count > 0) {
                    existingCounts[key] = count - 1
                    false
                } else {
                    true
                }
            }
        } else {
            // Screenshot/CSV-spend imports: skip rows that already exist (same type,
            // value, date, comment), dedupe repeated rows within the file itself, and
            // drop day-level duplicates even when timestamps differ by minutes.
            val existingKeys = buildSet {
                existingTxs.filter { !it.isBudgetMarker }.forEach { tx ->
                    add(exactKey(tx))
                }
                budgetPeriodDao.getAllArchivedNow()
                    .filter { !it.isBudgetMarker }
                    .forEach { tx ->
                        add(exactKey(tx.toTransaction()))
                    }
            }
            val existingDayKeys = existingTxs.filter { !it.isBudgetMarker }
                .map { dayKey(it) }.toSet()
            val unique = LinkedHashMap<String, Transaction>()
            normalizedInput.forEach { tx ->
                val key = exactKey(tx)
                if (key !in existingKeys && key !in unique &&
                    dayKey(tx) !in existingDayKeys
                ) {
                    unique[key] = tx
                }
            }
            unique.values.toList()
        }
        if (filtered.isEmpty()) return 0

        // Persist the offline keyword category on any imported row that has none, so the
        // assignment is saved with the data and never needs an AI reload later. Persisted
        // merchant/keyword rules (F10) resolve first; the historical majority vote and the
        // built-in seed keywords remain the fallbacks. Rows without a confident match stay
        // uncategorized (display falls back to OTHER).
        val learnedCategories = MerchantCategoryMemory.learn(existingTxs)
        val ruleInputs = merchantRuleInputs()
        val associatedTitles = ToolsStore.titles(context)
        val categorized = filtered.map { transaction ->
            if (transaction.category.isNullOrBlank()) {
                val titleMatch = matchAssociatedTitle(associatedTitles, transaction.comment)
                if (titleMatch != null) {
                    transaction.copy(
                        category = titleMatch.category,
                        categorySource = CategorySource.RULE,
                    )
                } else {
                    val resolved = MerchantRuleResolver.resolveWithSource(
                        comment = transaction.comment,
                        merchantRules = ruleInputs.merchantRules,
                        keywordRules = ruleInputs.keywordRules,
                        seedCategories = ruleInputs.seedCategories,
                    )
                    val learnedCategory = resolved?.category
                        ?: MerchantCategoryMemory.categoryFor(transaction.comment, learnedCategories)
                    when {
                        learnedCategory != null -> transaction.copy(
                            category = learnedCategory,
                            categorySource = resolved?.source ?: CategorySource.LEARNED,
                        )
                        else -> offlineCategoryOrNull(transaction.comment)
                            ?.let {
                                transaction.copy(
                                    category = it.name,
                                    categorySource = CategorySource.OFFLINE,
                                )
                            }
                            ?: transaction
                    }
                }
            } else {
                transaction
            }
        }

        val currentPeriodStart = context.budgetDataStore.data.first()[startPeriodDateStoreKey]
            ?.let { Date(it) }
        val currentPeriodFinish = context.budgetDataStore.data.first()[finishPeriodDateStoreKey]
            ?.let { Date(it) }

        if (currentPeriodStart == null || currentPeriodFinish == null) {
            // No active period: addSpent() would drop these rows because the period prefs
            // are missing, but an import must never lose data. Persist the rows as-is
            // (offline keyword category already applied above) so they survive until a
            // period is set up.
            categorized.forEach { transactionDao.insert(it) }
            categoryAssignmentScheduler.schedule()
            moodTaggingScheduler.schedule()
            return categorized.size
        }

        val inPeriod = categorized.filter {
            !it.date.before(currentPeriodStart) && !it.date.after(currentPeriodFinish)
        }
        val outOfPeriod = categorized.filter {
            it.date.before(currentPeriodStart) || it.date.after(currentPeriodFinish)
        }

        // Only SPENT rows go through addSpent() (it adjusts period counters). INCOME
        // and other rows insert directly — routing salary through addSpent inflated
        // the spent counter and shrank the session daily budget.
        var blocked = 0
        inPeriod.filter { it.type == TransactionType.SPENT }.forEach { tx ->
            if (addSpent(tx).blocked) blocked++
        }
        inPeriod.filter { it.type != TransactionType.SPENT }
            .forEach { transactionDao.insert(it) }
        archiveImported(outOfPeriod)
        // AI categories for the rows keywords couldn't place (both in-period and archived) are
        // assigned in the background — the import itself returns without waiting on the model.
        categoryAssignmentScheduler.schedule()
        moodTaggingScheduler.schedule()
        // Blocked rows were reported through their audit entry, not inserted.
        return categorized.size - blocked
    }

    // Rows that fall outside the active budget period are archived into month buckets
    // (grouped by calendar month) or merged into an already-archived period that covers
    // their date. They must never touch the active table, so they stay out of the budget.
    private suspend fun archiveImported(outOfPeriod: List<Transaction>) {
        if (outOfPeriod.isEmpty()) return

        val existingPeriods = budgetPeriodDao.getAllNow().sortedBy { it.isImported }
        val currencyCode = currentCurrencyCode()
        val monthBucketIds = mutableMapOf<YearMonth, Int>()
        val rowsByPeriod = mutableMapOf<Int, MutableList<Transaction>>()

        outOfPeriod.forEach { tx ->
            val month = YearMonth.from(tx.date.toLocalDateTime())
            val coveringPeriod = existingPeriods.firstOrNull { period ->
                !tx.date.before(period.startDate) && !tx.date.after(period.finishDate)
            }

            val periodId = coveringPeriod?.id ?: monthBucketIds.getOrPut(month) {
                budgetPeriodDao.insert(
                    BudgetPeriod(
                        budget = BigDecimal.ZERO,
                        startDate = month.atDay(1).toDate(),
                        finishDate = Date(month.atEndOfMonth().atTime(23, 59, 59).toDate().time + 999),
                        actualFinishDate = null,
                        currencyCode = currencyCode,
                        totalSpent = BigDecimal.ZERO,
                        isImported = true,
                    )
                ).toInt()
            }

            rowsByPeriod.getOrPut(periodId) { mutableListOf() }.add(tx)
        }

        rowsByPeriod.forEach { (periodId, rows) ->
            val spentDelta = rows
                .filter { it.type == TransactionType.SPENT }
                .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
            val currentTotal = budgetPeriodDao.getById(periodId)?.totalSpent ?: BigDecimal.ZERO
            if (spentDelta > BigDecimal.ZERO) {
                budgetPeriodDao.updateTotalSpent(periodId, (currentTotal + spentDelta).setScale(2, RoundingMode.HALF_EVEN))
            }
            budgetPeriodDao.insertArchivedTransactions(
                rows.map { tx ->
                    ArchivedTransaction(
                        periodId = periodId,
                        type = tx.type,
                        value = tx.value,
                        date = tx.date,
                        comment = tx.comment,
                        category = tx.category,
                        paymentMethod = tx.paymentMethod,
                        note = tx.note,
                        accountId = tx.accountId,
                        toAccountId = tx.toAccountId,
                        isBudgetMarker = tx.isBudgetMarker,
                        categoryLocked = tx.categoryLocked,
                        categorySource = tx.categorySource,
                        recurringTemplateId = tx.recurringTemplateId,
                        moodScore = tx.moodScore,
                        moodSource = tx.moodSource,
                    )
                }
            )
        }
    }

    private suspend fun currentCurrencyCode(): String {
        val currency = getCurrency().firstOrNull()
        return when (currency?.type) {
            ExtendCurrency.Type.CUSTOM -> currency.value ?: ""
            ExtendCurrency.Type.NONE -> ""
            else -> currency?.value ?: ""
        }
    }

    // Same BLOCK contract as addSpent: rules are evaluated before anything is
    // removed, updated or reinserted. learnMerchant (editor toggle) controls whether a
    // user category change also persists a locked merchant rule + backfill; the row is
    // always locked because the category itself is the user's choice.
    suspend fun editSpent(
        oldTransaction: Transaction,
        newTransaction: Transaction,
        learnMerchant: Boolean = true,
    ): RuleApplyResult {
        val evaluation = RuleEngine.evaluate(db.ruleDao().getActiveNow(), RuleTx.from(newTransaction))
        if (evaluation.blocked) {
            recordRuleApplications(evaluation, transactionUid = oldTransaction.uid)
            return RuleApplyResult(blockedByRuleName = evaluation.blockedByRuleName)
        }
        val tags = existingTagNames()
        val categories = existingCategoryNames()
        val transaction = canonicalizeTransactionWith(
            evaluation.tx.applyTo(newTransaction), tags, categories, splitTagNotes(),
        )
        val oldCategory = oldTransaction.category?.let { NameNormalizer.canonicalizeCategory(it, categories) }
        val newCategory = newTransaction.category?.let { NameNormalizer.canonicalizeCategory(it, categories) }
        // A category change that the rules did NOT make is the user's own choice: lock the
        // row and learn the merchant. Rule-driven changes stay unlocked. The lock is carried
        // through the reinsert because RuleTx.applyTo preserves unlisted fields.
        val userChangedCategory = oldCategory != transaction.category &&
            newCategory == transaction.category
        val ruleChangedCategory = !userChangedCategory &&
            oldCategory != transaction.category
        val locked = if (userChangedCategory) transaction.category != null else oldTransaction.categoryLocked
        val source = when {
            userChangedCategory -> CategorySource.USER
            ruleChangedCategory -> CategorySource.RULE
            else -> oldTransaction.categorySource
        }.takeIf { !transaction.category.isNullOrBlank() }
        val newUid = editSpentInternal(
            oldTransaction,
            transaction.copy(categoryLocked = locked, categorySource = source),
        )
        newTransaction.uid = newUid
        if (newUid != 0) {
            recordRuleApplications(evaluation, newUid)
            if (userChangedCategory && learnMerchant) {
                learnFromUserCategory(transaction, transaction.category)
            }
            if (transaction.type == TransactionType.SPENT) moodTaggingScheduler.schedule()
        }
        return RuleApplyResult(
            appliedRuleNames = evaluation.applications.map { it.ruleName },
            saveFailed = newUid == 0,
        )
    }

    private suspend fun editSpentInternal(oldTransaction: Transaction, newTransaction: Transaction): Int =
        spendMutex.withLock {
        // INCOME never moved the counters, so an income-to-income edit is a plain row
        // replacement. Mixed edits (income<->spent) must go through remove+add below so
        // only the spend side moves the counters.
        val oldMovesCounters = oldTransaction.type != TransactionType.INCOME
        val newMovesCounters = newTransaction.type != TransactionType.INCOME
        if (!oldMovesCounters && !newMovesCounters) {
            val bill = billDetailDao.getByParentNow(oldTransaction.uid)
            db.withTransaction {
                transactionDao.deleteByIdHard(oldTransaction.uid)
                newTransaction.uid = transactionDao.insertConfirmed(newTransaction).toInt()
                bill?.let { billDetailDao.reparentById(it.id, newTransaction.uid, Date()) }
            }
            categoryCapTracker.resyncCategoryCapNotified(oldTransaction)
            categoryCapTracker.checkCategoryCapAlert(newTransaction)
            budgetAlertTracker.resyncBudgetAlertNotified()
            return@withLock newTransaction.uid
        }

        // Read all needed DataStore values FIRST, before any modifications
        val prefs = context.budgetDataStore.data.first()
        val startPeriodDate = prefs[startPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return@withLock 0
        val finishPeriodDate = prefs[finishPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return@withLock 0

        // If both transactions are outside the current period or budget account scope,
        // just update the DB: no budget counters are involved.
        val oldOutside = oldTransaction.date.before(startPeriodDate) || oldTransaction.date.after(finishPeriodDate)
        val newOutside = newTransaction.date.before(startPeriodDate) || newTransaction.date.after(finishPeriodDate)
        val oldInScope = isInBudgetScope(oldTransaction, prefs[budgetAccountIdsStoreKey])
        val newInScope = isInBudgetScope(newTransaction, prefs[budgetAccountIdsStoreKey])
        if ((oldOutside || !oldInScope) && (newOutside || !newInScope)) {
            val bill = billDetailDao.getByParentNow(oldTransaction.uid)
            db.withTransaction {
                transactionDao.deleteByIdHard(oldTransaction.uid)
                newTransaction.uid = transactionDao.insertConfirmed(newTransaction).toInt()
                bill?.let { billDetailDao.reparentById(it.id, newTransaction.uid, Date()) }
            }
            categoryCapTracker.resyncCategoryCapNotified(oldTransaction)
            categoryCapTracker.checkCategoryCapAlert(newTransaction)
            budgetAlertTracker.resyncBudgetAlertNotified()
            return@withLock newTransaction.uid
        }

        val lastChangeDailyBudgetDate = prefs[lastChangeDailyBudgetDateStoreKey]
            ?.let { value -> Date(value) }
        val foldRanToday = lastChangeDailyBudgetDate !== null
                && isSameDay(lastChangeDailyBudgetDate, getCurrentDateUseCase())
        val oldIsToday = isSameDay(oldTransaction.date, getCurrentDateUseCase())
        val newIsToday = isSameDay(newTransaction.date, getCurrentDateUseCase())
        val bothToday = oldMovesCounters && newMovesCounters && oldInScope && newInScope &&
            (oldIsToday || !foldRanToday) && (newIsToday || !foldRanToday) && oldIsToday && newIsToday

        var newSpentFromDailyBudget: BigDecimal? = null
        var newDailyBudget: BigDecimal? = null
        var newSpent: BigDecimal? = null
        var newOverspendNotified = false

        if (bothToday) {
            val spentFromDailyBudget = prefs[spentFromDailyBudgetStoreKey]?.toBigDecimal()
                ?: return@withLock 0
            val dailyBudget = prefs[dailyBudgetStoreKey]?.toBigDecimal() ?: return@withLock 0
            val delta = newTransaction.value.subtract(oldTransaction.value)
            newSpentFromDailyBudget = (spentFromDailyBudget + delta).coerceAtLeast(BigDecimal.ZERO)
            newOverspendNotified = newSpentFromDailyBudget!! > dailyBudget
        } else {
            // Replace the row, tombstone the old one and re-point the bill in ONE Room
            // transaction. Counter changes are compensated on any failure so the original
            // row/bill/counters survive a failed edit (#6).
            val bill = billDetailDao.getByParentNow(oldTransaction.uid)
            val preEditSnapshot = BudgetCounterSnapshot(
                spent = prefs[spentStoreKey],
                spentFromDailyBudget = prefs[spentFromDailyBudgetStoreKey],
                dailyBudget = prefs[dailyBudgetStoreKey],
                overspendNotified = prefs[overspendNotifiedStoreKey],
            )
            try {
                db.withTransaction {
                    val removed = removeSpentLocked(oldTransaction, silent = true)
                        ?: throw IllegalStateException("old row not removed")
                    val outcome = addSpentInternalLocked(newTransaction)
                    if (!outcome.saved) {
                        throw IllegalStateException("replacement insert failed")
                    }
                    if (bill != null) {
                        if (transactionDao.getById(newTransaction.uid) != null) {
                            billDetailDao.reparentById(bill.id, newTransaction.uid, Date())
                        } else {
                            billDetailDao.deleteById(bill.id)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("SpendsRepository", "editSpent replace failed, restoring original", e)
                context.errorForReport = e.stackTraceToString()
                restoreCounters(preEditSnapshot)
                return@withLock 0
            }
            return@withLock newTransaction.uid
        }

        // Snapshot before the counter edit: a failed DB transaction below must not
        // leave the counters updated.
        val counterSnapshot = BudgetCounterSnapshot(
            spent = prefs[spentStoreKey],
            spentFromDailyBudget = prefs[spentFromDailyBudgetStoreKey],
            dailyBudget = prefs[dailyBudgetStoreKey],
            overspendNotified = prefs[overspendNotifiedStoreKey],
        )

        try {
            context.budgetDataStore.edit {
                it[spentFromDailyBudgetStoreKey] = newSpentFromDailyBudget!!.toString()
                it[overspendNotifiedStoreKey] = newOverspendNotified
                it[budgetRevisionStoreKey] = (it[budgetRevisionStoreKey] ?: 0L) + 1L
            }
        } catch (e: Exception) {
            Log.e("SpendsRepository", "editSpent DataStore update failed", e)
            context.errorForReport = e.stackTraceToString()
            return@withLock 0
        }

        val bill = billDetailDao.getByParentNow(oldTransaction.uid)
        try {
            db.withTransaction {
                transactionDao.deleteByIdHard(oldTransaction.uid)
                newTransaction.uid = transactionDao.insertConfirmed(newTransaction).toInt()
                bill?.let { billDetailDao.reparentById(it.id, newTransaction.uid, Date()) }
            }
        } catch (e: Exception) {
            Log.e("SpendsRepository", "editSpent DB update failed, restoring counters", e)
            context.errorForReport = e.stackTraceToString()
            restoreCounters(counterSnapshot)
            throw e
        }
        categoryCapTracker.resyncCategoryCapNotified(oldTransaction)
        categoryCapTracker.checkCategoryCapAlert(newTransaction)
        // The edit may have lowered the spend: drop stale levels first, then re-arm.
        budgetAlertTracker.resyncBudgetAlertNotified()
        budgetAlertTracker.checkBudgetAlert()
        return@withLock newTransaction.uid
    }

    // ── F10 merchant/category learning ──────────────────────────────────────────────

    private data class MerchantRuleInputs(
        val merchantRules: List<MerchantRuleCandidate>,
        val keywordRules: List<KeywordRuleCandidate>,
        val seedCategories: List<SeedKeywordCategory>,
    )

    // Seed keyword identity: built-ins keep their enum keywords unless a saved category
    // claims them through seed_name, in which case the saved (possibly renamed) name owns
    // the keyword list. A rename therefore never loses classification.
    private suspend fun merchantRuleInputs(): MerchantRuleInputs {
        val merchantRules = db.merchantRuleDao().getAllNow().map {
            MerchantRuleCandidate(it.pattern, it.category, it.lockedByUser, it.sourceType)
        }
        val keywordRules = db.categoryKeywordRuleDao().getAllNow().map {
            KeywordRuleCandidate(
                category = it.category,
                keyword = it.keyword,
                kind = CategoryKeywordKind.fromStored(it.kind),
                position = it.position,
            )
        }
        val saved = savedCategoryDao.getAllNow()
        val seededNames = saved.mapNotNull { it.seedName.takeIf { seed -> seed.isNotBlank() } }.toSet()
        val seedCategories = buildList {
            SpendCategory.entries
                .filter { it.keywords.isNotEmpty() && it.name !in seededNames }
                .forEach { add(SeedKeywordCategory(it.name, it.keywords)) }
            saved.forEach { category ->
                val seed = SpendCategory.fromStored(category.seedName) ?: return@forEach
                add(SeedKeywordCategory(category.name, seed.keywords))
            }
        }
        return MerchantRuleInputs(merchantRules, keywordRules, seedCategories)
    }

    // Persist one merchant rule. Only an explicit user correction locks; AI/auto writes
    // can refine an unlocked rule but never replace a locked one.
    private suspend fun learnMerchantRule(
        comment: String,
        category: String?,
        lockedByUser: Boolean,
        source: MerchantRuleSource,
    ): MerchantRule? {
        val pattern = MerchantCategoryMemory.normalizeMerchant(comment)
        if (pattern.length < MerchantRuleResolver.MIN_MERCHANT_PATTERN_LENGTH) return null
        val dao = db.merchantRuleDao()
        val existing = dao.getByPattern(pattern)
        if (existing?.lockedByUser == true && !lockedByUser) return existing
        val existingCandidate = existing?.let {
            MerchantRuleCandidate(it.pattern, it.category, it.lockedByUser, it.sourceType)
        }
        val candidate = if (lockedByUser) {
            MerchantRuleResolver.userRuleFor(comment, category)
        } else {
            MerchantRuleResolver.aiRuleFor(comment, category, existingCandidate)
        } ?: return null
        val now = System.currentTimeMillis()
        val rule = MerchantRule(
            pattern = candidate.pattern,
            category = candidate.category,
            lockedByUser = candidate.lockedByUser,
            source = candidate.source.name,
            hitCount = existing?.hitCount ?: 0,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )
        dao.upsert(rule)
        return rule
    }

    // Rewrites every unlocked row of the merchant (current + archived) to the rule's
    // category. Locked rows are the user's explicit choice and stay untouched; backfilled
    // rows themselves remain unlocked so a later correction can move them again.
    private suspend fun backfillMerchant(pattern: String, category: String): Int {
        if (pattern.isBlank()) return 0
        return db.withTransaction {
            val transactionUids = transactionDao.getUnlockedForBackfill()
                .filter {
                    MerchantCategoryMemory.normalizeMerchant(it.comment) == pattern &&
                        it.category != category
                }
                .map { it.uid }
            val archivedUids = budgetPeriodDao.getUnlockedForBackfill()
                .filter {
                    MerchantCategoryMemory.normalizeMerchant(it.comment) == pattern &&
                        it.category != category
                }
                .map { it.uid }
            var updated = 0
            transactionUids.chunked(CATEGORY_BACKFILL_CHUNK).forEach {
                updated += transactionDao.backfillCategory(it, category, CategorySource.LEARNED)
            }
            archivedUids.chunked(CATEGORY_BACKFILL_CHUNK).forEach {
                updated += budgetPeriodDao.backfillCategory(it, category, CategorySource.LEARNED)
            }
            updated
        }
    }

    // One user correction: lock the edited row, remember the merchant, backfill siblings.
    // Returns how many other rows followed the new category.
    private suspend fun learnFromUserCategory(transaction: Transaction, category: String?): Int {
        val target = canonicalizeCategoryName(category) ?: return 0
        learnMerchantRule(transaction.comment, target, lockedByUser = true, source = MerchantRuleSource.USER)
        val pattern = MerchantCategoryMemory.normalizeMerchant(transaction.comment)
        return backfillMerchant(pattern, target)
    }

    // An explicitly picked category on an existing row is a user correction too.
    suspend fun rememberMerchantCategory(comment: String, category: String?): Int {
        val target = canonicalizeCategoryName(category) ?: return 0
        learnMerchantRule(comment, target, lockedByUser = true, source = MerchantRuleSource.USER)
        return backfillMerchant(MerchantCategoryMemory.normalizeMerchant(comment), target)
    }

    // Full persisted history (current + archived) for the one-time learn preview; the
    // planning itself is pure (MerchantCategoryMemory.learningDrafts).
    suspend fun getHistoryForLearning(): List<Transaction> =
        transactionDao.getAllNow() + budgetPeriodDao.getAllArchivedNow().map { it.toTransaction() }

    // Applies a user-confirmed learn-from-history draft: locked USER rules plus backfill
    // of unlocked siblings. A locked rule already on the merchant is never overwritten
    // (user beats history). Returns how many rows were backfilled.
    suspend fun learnMerchantsFromHistory(
        drafts: List<MerchantCategoryMemory.MerchantLearningDraft>,
    ): Int {
        var updated = 0
        drafts.forEach { draft ->
            val existing = db.merchantRuleDao().getByPattern(draft.pattern)
            if (existing?.lockedByUser == true) return@forEach
            learnMerchantRule(
                draft.sampleComment,
                draft.category,
                lockedByUser = true,
                source = MerchantRuleSource.USER,
            )
            updated += backfillMerchant(draft.pattern, draft.category)
        }
        return updated
    }

    // User explicitly picked a category for one row: lock it, persist the merchant rule
    // and backfill other unlocked rows of the same merchant.
    suspend fun setSpentCategory(transaction: Transaction, category: String?): Int {
        val target = canonicalizeCategoryName(category)
        transactionDao.updateCategoryAndLock(
            transaction.uid,
            target,
            target != null,
            target?.let { CategorySource.USER },
        )
        categoryCapTracker.resyncCategoryCapNotified(transaction)
        categoryCapTracker.checkCategoryCapAlert(transaction.copy(category = target))
        budgetAlertTracker.resyncBudgetAlertNotified()
        return if (target == null) 0 else learnFromUserCategory(transaction, target)
    }

    suspend fun removeSpent(transactionForRemove: Transaction, silent: Boolean = false): RemovedEntry? =
        spendMutex.withLock { removeSpentLocked(transactionForRemove, silent) }

    // Caller must hold spendMutex.
    private suspend fun removeSpentLocked(transactionForRemove: Transaction, silent: Boolean = false): RemovedEntry? {
        // Read all needed DataStore values FIRST, before any modifications
        val prefs = context.budgetDataStore.data.first()
        val startPeriodDate = prefs[startPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return null
        val finishPeriodDate = prefs[finishPeriodDateStoreKey]
            ?.let { value -> Date(value) } ?: return null
        val now = getCurrentDateUseCase()

        // INCOME never moved the counters: just tombstone it (undo restores the row).
        if (transactionForRemove.type == TransactionType.INCOME) {
            val marked = transactionDao.markDeletedById(transactionForRemove.uid, now.time)
            if (marked == 0) {
                Log.w("SpendsRepository", "removeSpent: transaction not found (uid=${transactionForRemove.uid})")
                return null
            }
            categoryCapTracker.resyncCategoryCapNotified(transactionForRemove)
            budgetAlertTracker.resyncBudgetAlertNotified()
            return RemovedEntry(transactionForRemove)
        }

        // Outside the current period or budget account scope: just tombstone it
        // (no counters moved).
        val outOfPeriod =
            transactionForRemove.date.before(startPeriodDate) || transactionForRemove.date.after(finishPeriodDate)
        val outOfScope = !isInBudgetScope(transactionForRemove, prefs[budgetAccountIdsStoreKey])
        if (outOfPeriod || outOfScope) {
            val marked = transactionDao.markDeletedById(transactionForRemove.uid, now.time)
            if (marked == 0) {
                Log.w("SpendsRepository", "removeSpent: transaction not found (uid=${transactionForRemove.uid})")
                return null
            }
            categoryCapTracker.resyncCategoryCapNotified(transactionForRemove)
            budgetAlertTracker.resyncBudgetAlertNotified()
            return RemovedEntry(transactionForRemove)
        }

        val lastChangeDailyBudgetDate = prefs[lastChangeDailyBudgetDateStoreKey]
            ?.let { value -> Date(value) }

        // The daily-budget fold (setDailyBudget) moves yesterday's spends from
        // `spentFromDailyBudget` into `spent`. So the counter a removal must touch is
        // decided by whether that fold has already run today — not merely by the
        // transaction's date. Otherwise removing a previous-day spend before the fold
        // runs would drain `spent` and leave a stale value in `spentFromDailyBudget`.
        val foldRanToday = lastChangeDailyBudgetDate !== null
                && isSameDay(lastChangeDailyBudgetDate, now)
        val transactionIsToday = isSameDay(transactionForRemove.date, now)

        var newSpentFromDailyBudget: BigDecimal? = null
        var newDailyBudget: BigDecimal? = null
        var newSpent: BigDecimal? = null
        var newOverspendNotified = false

        // Calculate new values
        if (transactionIsToday || !foldRanToday) {
            val spentFromDailyBudget = prefs[spentFromDailyBudgetStoreKey]?.toBigDecimal() ?: return null
            val dailyBudget = prefs[dailyBudgetStoreKey]?.toBigDecimal() ?: return null

            newSpentFromDailyBudget = (spentFromDailyBudget - transactionForRemove.value)
                .coerceAtLeast(BigDecimal.ZERO)
            newOverspendNotified = newSpentFromDailyBudget!! > dailyBudget
        } else {
            val dailyBudget = prefs[dailyBudgetStoreKey]?.toBigDecimal() ?: return null
            val spent = prefs[spentStoreKey]?.toBigDecimal() ?: return null

            val restDays = countDays(finishPeriodDate, now)
                .coerceAtLeast(1)
            val spreadDeltaSpentPerRestDays = transactionForRemove.value
                .divide(
                    restDays.toBigDecimal(),
                    2,
                    RoundingMode.HALF_EVEN,
                )

            newDailyBudget = (dailyBudget + spreadDeltaSpentPerRestDays)
            newSpent = (spent - transactionForRemove.value)
                .coerceAtLeast(BigDecimal.ZERO)
        }

        // Snapshot the counters BEFORE the edit: undo writes these back verbatim, so a
        // day rollover between delete and undo can no longer distort the fold.
        val counterSnapshot = BudgetCounterSnapshot(
            spent = prefs[spentStoreKey],
            spentFromDailyBudget = prefs[spentFromDailyBudgetStoreKey],
            dailyBudget = prefs[dailyBudgetStoreKey],
            overspendNotified = prefs[overspendNotifiedStoreKey],
        )

        // Update DataStore FIRST
        try {
            context.budgetDataStore.edit {
                if (transactionIsToday || !foldRanToday) {
                    it[spentFromDailyBudgetStoreKey] = newSpentFromDailyBudget!!.toString()
                    it[overspendNotifiedStoreKey] = newOverspendNotified
                } else {
                    it[dailyBudgetStoreKey] = newDailyBudget!!.toString()
                    it[spentStoreKey] = newSpent!!.toString()
                }
                it[budgetRevisionStoreKey] = (it[budgetRevisionStoreKey] ?: 0L) + 1L
            }
        } catch (e: Exception) {
            Log.e("SpendsRepository", "removeSpent DataStore update failed", e)
            context.errorForReport = e.stackTraceToString()
            return null // Don't tombstone transaction if DataStore failed
        }
        val revisionAfterRemoval = context.budgetDataStore.data.first()[budgetRevisionStoreKey] ?: 0L

        // Tombstone AFTER the successful DataStore update. The row keeps its uid and its
        // bill_details link until the purge window ends, so undo is exact.
        val marked = transactionDao.markDeletedById(transactionForRemove.uid, now.time)
        if (marked == 0) {
            Log.w("SpendsRepository", "removeSpent: transaction not found (uid=${transactionForRemove.uid})")
            restoreCounters(counterSnapshot)
            return null
        }

        categoryCapTracker.resyncCategoryCapNotified(transactionForRemove)
        budgetAlertTracker.resyncBudgetAlertNotified()
        return RemovedEntry(transactionForRemove, counterSnapshot, revisionAfterRemoval)
    }

    // Restores a single removed row: same uid (bill link survives). Counters go back to the
    // exact pre-removal snapshot only when no budget mutation happened since the delete;
    // otherwise the restored row is added as fresh spending so intervening edits survive (#9).
    suspend fun undoRemove(entry: RemovedEntry) {
        var restored = 0
        spendMutex.withLock {
            restored = db.withTransaction { transactionDao.restoreById(entry.transaction.uid) }
            if (restored == 0) return@withLock
            if (entry.counters != null) {
                val currentRevision = context.budgetDataStore.data.first()[budgetRevisionStoreKey] ?: 0L
                if (currentRevision == entry.revisionAfterRemoval) {
                    restoreCounters(entry.counters)
                } else {
                    applyRestoredCounters(listOf(entry.transaction))
                }
            }
        }
        if (restored == 0) {
            Log.w("SpendsRepository", "undoRemove: transaction gone (uid=${entry.transaction.uid})")
            return
        }
        categoryCapTracker.checkCategoryCapAlert(entry.transaction)
        budgetAlertTracker.checkBudgetAlert()
    }

    // Applies the effect of restored rows to the CURRENT counters, used when budget state
    // changed between removal and undo (revision mismatch).
    private suspend fun applyRestoredCounters(entries: List<Transaction>) {
        val prefs = context.budgetDataStore.data.first()
        val startPeriodDate = prefs[startPeriodDateStoreKey]?.let { Date(it) } ?: return
        val finishPeriodDate = prefs[finishPeriodDateStoreKey]?.let { Date(it) } ?: return
        val today = getCurrentDateUseCase()
        val scope = parseAccountIds(prefs[budgetAccountIdsStoreKey])
        val defaultAccountId = if (scope.isNotEmpty()) getDefaultAccountId() else null
        val foldRanToday = prefs[lastChangeDailyBudgetDateStoreKey]?.let { Date(it) }
            ?.let { isSameDay(it, today) } ?: false
        val counted = entries.filter {
            it.type != TransactionType.INCOME &&
                !it.date.before(startPeriodDate) && !it.date.after(finishPeriodDate) &&
                isAccountInBudgetScope(it.accountId, scope, defaultAccountId)
        }
        if (counted.isEmpty()) return
        val todayGroup = counted.filter { isSameDay(it.date, today) || !foldRanToday }
        val previousGroup = counted.filter { !isSameDay(it.date, today) && foldRanToday }
        try {
            context.budgetDataStore.edit { store ->
                var spentFrom = store[spentFromDailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
                var daily = store[dailyBudgetStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
                if (todayGroup.isNotEmpty()) {
                    val total = todayGroup.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
                    spentFrom = spentFrom + total
                }
                if (previousGroup.isNotEmpty()) {
                    val total = previousGroup.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
                    val restDays = countDays(finishPeriodDate, today).coerceAtLeast(1)
                    val spread = total.divide(restDays.toBigDecimal(), 2, RoundingMode.HALF_EVEN)
                    daily = daily - spread
                    val spent = (store[spentStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO) + total
                    store[spentStoreKey] = spent.toString()
                }
                store[spentFromDailyBudgetStoreKey] = spentFrom.toString()
                store[dailyBudgetStoreKey] = daily.toString()
                store[overspendNotifiedStoreKey] = spentFrom > daily
                store[budgetRevisionStoreKey] = (store[budgetRevisionStoreKey] ?: 0L) + 1L
            }
        } catch (e: Exception) {
            Log.e("SpendsRepository", "applyRestoredCounters DataStore update failed", e)
            context.errorForReport = e.stackTraceToString()
        }
    }

    // Bulk removal with the same counter rules as removeSpent, applied ONCE for the
    // whole batch (aggregated deltas) and one transactional tombstone update.
    suspend fun removeSpendsBulk(transactions: List<Transaction>): RemovedBatch? =
        spendMutex.withLock {
            if (transactions.isEmpty()) return@withLock null
            val prefs = context.budgetDataStore.data.first()
            val startPeriodDate = prefs[startPeriodDateStoreKey]?.let { Date(it) } ?: return@withLock null
            val finishPeriodDate = prefs[finishPeriodDateStoreKey]?.let { Date(it) } ?: return@withLock null

            val today = getCurrentDateUseCase()
            val lastChangeDailyBudgetDate = prefs[lastChangeDailyBudgetDateStoreKey]
                ?.let { Date(it) }
            val foldRanToday = lastChangeDailyBudgetDate !== null &&
                isSameDay(lastChangeDailyBudgetDate, today)

            val inPeriod = transactions.filter {
                !it.date.before(startPeriodDate) && !it.date.after(finishPeriodDate)
            }
            // Only non-income rows in scope move the counters; every row is still tombstoned below.
            val scope = parseAccountIds(prefs[budgetAccountIdsStoreKey])
            val defaultAccountId = if (scope.isNotEmpty()) getDefaultAccountId() else null
            val counted = inPeriod.filter {
                it.type != TransactionType.INCOME && isAccountInBudgetScope(it.accountId, scope, defaultAccountId)
            }
            val todayGroup = counted.filter { isSameDay(it.date, today) || !foldRanToday }
            val previousGroup = counted.filter { !(isSameDay(it.date, today) || !foldRanToday) }

            // One snapshot for the whole batch; null when no counters move (all out of period
            // or out of scope).
            val counterSnapshot = if (counted.isEmpty()) {
                null
            } else {
                BudgetCounterSnapshot(
                    spent = prefs[spentStoreKey],
                    spentFromDailyBudget = prefs[spentFromDailyBudgetStoreKey],
                    dailyBudget = prefs[dailyBudgetStoreKey],
                    overspendNotified = prefs[overspendNotifiedStoreKey],
                )
            }

            try {
                context.budgetDataStore.edit { store ->
                    if (todayGroup.isNotEmpty()) {
                        val current = store[spentFromDailyBudgetStoreKey]?.toBigDecimal()
                            ?: BigDecimal.ZERO
                        val dailyBudget = store[dailyBudgetStoreKey]?.toBigDecimal()
                            ?: BigDecimal.ZERO
                        val total = todayGroup.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
                        val updated = (current - total).coerceAtLeast(BigDecimal.ZERO)
                        store[spentFromDailyBudgetStoreKey] = updated.toString()
                        store[overspendNotifiedStoreKey] = updated > dailyBudget
                    }
                    if (previousGroup.isNotEmpty()) {
                        val spent = store[spentStoreKey]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
                        val dailyBudget = store[dailyBudgetStoreKey]?.toBigDecimal()
                            ?: BigDecimal.ZERO
                        val total = previousGroup.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
                        val restDays = countDays(finishPeriodDate, today).coerceAtLeast(1)
                        val spread = total.divide(restDays.toBigDecimal(), 2, RoundingMode.HALF_EVEN)
                        store[dailyBudgetStoreKey] = (dailyBudget + spread).toString()
                        store[spentStoreKey] =
                            (spent - total).coerceAtLeast(BigDecimal.ZERO).toString()
                    }
                    if (counted.isNotEmpty()) {
                        store[budgetRevisionStoreKey] = (store[budgetRevisionStoreKey] ?: 0L) + 1L
                    }
                }
            } catch (e: Exception) {
                Log.e("SpendsRepository", "removeSpendsBulk DataStore update failed", e)
                context.errorForReport = e.stackTraceToString()
                return@withLock null
            }
            val revisionAfterRemoval = if (counterSnapshot != null) {
                context.budgetDataStore.data.first()[budgetRevisionStoreKey] ?: 0L
            } else {
                0L
            }

            val marked = transactionDao.markDeletedByUids(transactions.map { it.uid }, today.time)
            if (marked == 0) {
                counterSnapshot?.let { restoreCounters(it) }
                Log.w("SpendsRepository", "removeSpendsBulk: no transactions marked")
                return@withLock null
            }
            transactions.forEach { categoryCapTracker.resyncCategoryCapNotified(it) }
            budgetAlertTracker.resyncBudgetAlertNotified()
            RemovedBatch(
                entries = transactions.map { RemovedEntry(it) },
                counters = counterSnapshot,
                revisionAfterRemoval = revisionAfterRemoval,
            )
        }

    // Restores a whole batch; counters go back only when every row was still present.
    suspend fun undoRemove(batch: RemovedBatch) {
        var restored = 0
        spendMutex.withLock {
            restored = db.withTransaction {
                batch.entries.count { transactionDao.restoreById(it.transaction.uid) > 0 }
            }
            if (restored == batch.entries.size && batch.counters != null) {
                val currentRevision = context.budgetDataStore.data.first()[budgetRevisionStoreKey] ?: 0L
                if (currentRevision == batch.revisionAfterRemoval) {
                    restoreCounters(batch.counters)
                } else {
                    applyRestoredCounters(batch.entries.map { it.transaction })
                }
            }
        }
        if (restored != batch.entries.size) {
            Log.w(
                "SpendsRepository",
                "undoRemove: restored $restored/${batch.entries.size} rows, counters left alone",
            )
        }
        batch.entries.forEach { categoryCapTracker.checkCategoryCapAlert(it.transaction) }
        budgetAlertTracker.checkBudgetAlert()
    }

    // Purges tombstones past the retention window, together with their bill rows and
    // receipt files. Runs on app start (Application) and is safe to run concurrently:
    // the Room transaction re-checks each uid and files are only deleted after commit.
    suspend fun purgeDeletedTransactions(
        now: Date = getCurrentDateUseCase(),
        retentionDays: Long = SOFT_DELETE_RETENTION_DAYS,
    ): Int {
        val cutoff = now.time - retentionDays * DAY
        val tombstones = transactionDao.getDeletedBefore(cutoff)
        if (tombstones.isEmpty()) return 0

        val receiptPaths = mutableListOf<String>()
        val purged = db.withTransaction {
            tombstones.forEach { tombstone ->
                // Re-check inside the transaction: an undo may have restored it since the
                // tombstone list was read, and a restored row keeps its bill.
                if (transactionDao.getById(tombstone.uid)?.isDeleted != true) return@forEach
                billDetailDao.getByParentNow(tombstone.uid)?.let { bill ->
                    bill.receiptImagePath?.let { receiptPaths += it }
                    billDetailDao.deleteById(bill.id)
                }
            }
            // Chunked: a long accumulation of tombstones can exceed SQLite's bind limit.
            var deleted = 0
            tombstones.chunked(PURGE_CHUNK_SIZE).forEach { chunk ->
                deleted += transactionDao.purgeByUids(chunk.map { it.uid })
            }
            deleted
        }
        // After the DB commit, so a rolled-back purge never loses a live receipt.
        // Containment check: a restored backup can carry an arbitrary path, and this
        // delete must never touch anything outside the app's own files dir.
        val root = context.filesDir.canonicalFile
        receiptPaths.forEach { path ->
            runCatching {
                val file = File(root, path).canonicalFile
                if (file.toPath().startsWith(root.toPath())) file.delete()
            }
        }
        return purged
    }

    // Writes a captured counter snapshot back verbatim. Best-effort: the startup
    // reconcileCounters() is the safety net if DataStore rejects the write.
    private suspend fun restoreCounters(snapshot: BudgetCounterSnapshot) {
        try {
            context.budgetDataStore.edit { prefs ->
                snapshot.spent?.let { prefs[spentStoreKey] = it }
                snapshot.spentFromDailyBudget?.let { prefs[spentFromDailyBudgetStoreKey] = it }
                snapshot.dailyBudget?.let { prefs[dailyBudgetStoreKey] = it }
                snapshot.overspendNotified?.let { prefs[overspendNotifiedStoreKey] = it }
                prefs[budgetRevisionStoreKey] = (prefs[budgetRevisionStoreKey] ?: 0L) + 1L
            }
        } catch (e: Exception) {
            Log.e("SpendsRepository", "restoreCounters DataStore update failed", e)
            context.errorForReport = e.stackTraceToString()
        }
    }

    // One audit row per rule that ran. uid is null for a blocked row (nothing was
    // saved); the signature is the final transaction state, which is what undo
    // re-checks before restoring fields.
    private suspend fun recordRuleApplications(evaluation: RuleEvaluation, transactionUid: Int?) {
        if (evaluation.applications.isEmpty()) return
        val appliedAt = getCurrentDateUseCase()
        val signature = evaluation.tx.signature()
        db.ruleDao().insertApplications(
            evaluation.applications.map { draft ->
                RuleApplication(
                    ruleId = draft.ruleId,
                    ruleName = draft.ruleName,
                    transactionUid = transactionUid,
                    transactionSignature = signature,
                    fieldsModifiedJson = RuleJson.encodeChanges(draft.changes),
                    blocked = draft.blocked,
                    appliedAt = appliedAt,
                )
            },
        )
        db.ruleDao().pruneApplications(RULE_AUDIT_RETENTION)
    }

    // User bulk assignment: every edited row is locked, each distinct merchant gets a
    // locked rule and its unlocked siblings are backfilled. Returns the backfilled count.
    suspend fun setSpentCategoryBulk(transactions: List<Transaction>, category: String?): Int {
        if (transactions.isEmpty()) return 0
        val target = canonicalizeCategoryName(category)
        db.withTransaction {
            transactions.forEach {
                transactionDao.updateCategoryAndLock(
                    it.uid,
                    target,
                    target != null,
                    target?.let { CategorySource.USER },
                )
            }
        }
        transactions.forEach { tx ->
            categoryCapTracker.resyncCategoryCapNotified(tx)
            categoryCapTracker.checkCategoryCapAlert(tx.copy(category = target))
        }
        budgetAlertTracker.resyncBudgetAlertNotified()
        if (target == null) return 0
        var backfilled = 0
        transactions
            .filter { it.comment.isNotBlank() }
            .groupBy { MerchantCategoryMemory.normalizeMerchant(it.comment) }
            .forEach { (pattern, rows) ->
                learnMerchantRule(
                    rows.first().comment,
                    target,
                    lockedByUser = true,
                    source = MerchantRuleSource.USER,
                )
                backfilled += backfillMerchant(pattern, target)
            }
        return backfilled
    }

    // ── Category rename-all / delete re-home ────────────────────────────────────────

    // What a rename/delete would touch, for the confirmation dialog.
    suspend fun categoryUsage(name: String): CategoryMaintenanceResult {
        val capSet = parseCategoryCaps(context.settingsDataStore.data.first()[categoryCapsStoreKey])
        return CategoryMaintenanceResult(
            transactions = transactionDao.countByCategory(name),
            archived = budgetPeriodDao.countByCategory(name),
            merchantRules = db.merchantRuleDao().countByCategory(name),
            keywordRules = db.categoryKeywordRuleDao().getForCategory(name).size,
            billItems = db.billItemDao().countByCategory(name),
            automationRules = countAutomationRulesForCategory(name),
            hadCap = capSet.containsKey(name),
        )
    }

    private suspend fun countAutomationRulesForCategory(name: String): Int =
        db.ruleDao().getAllNow().count { rule ->
            runCatching { JSONArray(rule.actionsJson) }.getOrNull()?.let { array ->
                (0 until array.length()).any { index ->
                    val row = array.optJSONObject(index) ?: return@any false
                    row.optString("type") == "SET_CATEGORY" && row.optString("value") == name
                }
            } ?: false
        }

    // Keeps unknown action fields intact: only SET_CATEGORY values are rewritten.
    private fun renameCategoryInActions(json: String?, oldName: String, newName: String): String? {
        if (json.isNullOrBlank()) return json
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return json
        var changed = false
        for (index in 0 until array.length()) {
            val row = array.optJSONObject(index) ?: continue
            if (row.optString("type") == "SET_CATEGORY" && row.optString("value") == oldName) {
                row.put("value", newName)
                changed = true
            }
        }
        return if (changed) array.toString() else json
    }

    private suspend fun renameAutomationCategory(oldName: String, newName: String): Int {
        var updated = 0
        db.ruleDao().getAllNow().forEach { rule ->
            val rewritten = renameCategoryInActions(rule.actionsJson, oldName, newName) ?: rule.actionsJson
            if (rewritten != rule.actionsJson) {
                db.ruleDao().update(rule.copy(actionsJson = rewritten, updatedAt = Date()).also { it.id = rule.id })
                updated++
            }
        }
        return updated
    }

    // Rename/merge a tag across every place comments are stored, and fold a duplicate
    // saved tag row into the target spelling.
    suspend fun renameTagEverywhere(oldName: String, newName: String): Int =
        normalizeTags(mapOf(oldName to newName))

    suspend fun normalizeTags(replacements: Map<String, String>): Int = normalizationMutex.withLock {
        val names = validatedReplacements(replacements)
        val split = splitTagNotes()
        var touched = 0
        db.withTransaction {
            val dao = db.tagNormalizationDao()
            dao.transactionsIncludingDeleted().forEach { tx ->
                val comment = NameNormalizer.replaceStoredTag(tx.comment, tx.note, split, names)
                if (comment != tx.comment) touched += dao.updateTransactionComment(tx.uid, comment)
            }
            dao.archivedTransactions().forEach { tx ->
                val comment = NameNormalizer.replaceStoredTag(tx.comment, tx.note, split, names)
                if (comment != tx.comment) touched += dao.updateArchivedComment(tx.uid, comment)
            }
            db.recurringDao().getAllNow().forEach { template ->
                val comment = NameNormalizer.replaceStoredTag(template.comment, null, split, names)
                if (comment != template.comment) {
                    db.recurringDao().update(template.copy(comment = comment))
                    touched++
                }
            }
            // Patch JSON in place so future/unknown action fields survive.
            db.ruleDao().getAllNow().forEach { rule ->
                val actions = JSONArray(rule.actionsJson)
                var changed = false
                for (i in 0 until actions.length()) {
                    val action = actions.optJSONObject(i) ?: continue
                    val target = names[action.optString("value")] ?: continue
                    if (action.optString("type") in listOf("APPEND_TAG", "REMOVE_TAG")) {
                        action.put("value", target)
                        changed = true
                    }
                }
                if (changed) {
                    db.ruleDao().update(
                        rule.copy(
                            actionsJson = actions.toString(),
                            updatedAt = Date(),
                        ).also { it.id = rule.id }
                    )
                    touched += 1
                }
            }
            names.forEach { (oldName, target) ->
                val saved = savedTagDao.getAllNow()
                val row = saved.firstOrNull { it.name == oldName } ?: return@forEach
                if (saved.any { it.name == target }) {
                    savedTagDao.deleteById(row.id)
                } else {
                    savedTagDao.update(SavedTag(name = target).also { it.id = row.id })
                }
                touched += 1
            }
        }
        touched
    }

    private fun validatedReplacements(replacements: Map<String, String>): Map<String, String> {
        require(replacements.all { it.key.isNotBlank() && it.value.isNotBlank() })
        val names = replacements.mapValues { NameNormalizer.normalizeWhitespace(it.value) }
            .filter { it.key != it.value }
        // Each batch is a set of disjoint groups, never a chain or a swap.
        require(names.values.none { it in names.keys })
        return names
    }

    // Journal the confirmed intent before touching Room. All Room changes commit together;
    // caps and journal removal then commit together. Replay is idempotent after interruption.
    suspend fun normalizeCategories(replacements: Map<String, String>) = normalizationMutex.withLock {
        recoverCategoryNormalizationLocked()
        val names = validatedReplacements(replacements.mapValues {
            SpendCategory.fromStored(it.value)?.name ?: it.value
        })
        if (names.isEmpty()) return@withLock
        context.settingsDataStore.edit { it[pendingCategoryNormalizationKey] = JSONObject(names).toString() }
        recoverCategoryNormalizationLocked()
    }

    suspend fun recoverCategoryNormalization() = normalizationMutex.withLock {
        recoverCategoryNormalizationLocked()
    }

    private suspend fun recoverCategoryNormalizationLocked() {
        val settings = context.settingsDataStore.data.first()
        val pending = settings[pendingCategoryNormalizationKey] ?: return
        val json = JSONObject(pending)
        val names = validatedReplacements(json.keys().asSequence().associateWith { json.getString(it) })
        db.withTransaction {
            names.forEach { (oldName, target) -> renameCategoryRows(oldName, target) }
            settings[pendingCategoryMetadataKey]?.let { encoded ->
                val metadata = JSONObject(encoded)
                savedCategoryDao.getById(metadata.getInt("id"))?.let { row ->
                    savedCategoryDao.update(
                        SavedCategory(row.name, metadata.getString("emoji"), row.seedName)
                            .also { it.id = row.id },
                    )
                }
            }
        }
        context.settingsDataStore.edit { prefs ->
            names.forEach { (oldName, target) -> renameCategoryPreferences(prefs, oldName, target) }
            prefs.remove(pendingCategoryNormalizationKey)
            prefs.remove(pendingCategoryMetadataKey)
        }
    }

    private suspend fun renameCategoryRows(oldName: String, newName: String): CategoryMaintenanceResult? {
        val oldClean = NameNormalizer.normalizeWhitespace(oldName)
        val newClean = NameNormalizer.normalizeWhitespace(newName)
        if (oldClean.isEmpty() || newClean.isEmpty()) return null
        val builtIn = SpendCategory.fromStored(newClean)
        // Preserve an explicitly chosen target spelling; new names from management are
        // canonicalized before reaching here.
        val target = builtIn?.name ?: newClean
        if (target.isEmpty() || oldName == target) return null
        val result = db.withTransaction {
            val transactions = db.tagNormalizationDao().renameTransactionCategory(oldName, target)
            val archived = db.tagNormalizationDao().renameArchivedCategory(oldName, target)
            val recurring = db.tagNormalizationDao().renameRecurringCategory(oldName, target)
            val merchantRules = db.merchantRuleDao().renameCategory(
                oldName,
                target,
                System.currentTimeMillis(),
            )
            val keywordRules = db.categoryKeywordRuleDao().renameCategory(oldName, target)
            val billItems = db.billItemDao().renameCategory(oldName, target)
            val automationRules = renameAutomationCategory(oldName, target)
            val saved = savedCategoryDao.getAllNow()
            val oldRows = saved.filter { it.name == oldName && it.name != target }
            val targetRow = saved.firstOrNull { it.name == target }
            oldRows.forEach { row ->
                when {
                    builtIn != null -> savedCategoryDao.deleteById(row.id)
                    targetRow != null && targetRow.id != row.id -> savedCategoryDao.deleteById(row.id)
                    else -> savedCategoryDao.update(
                        SavedCategory(
                            name = target,
                            emoji = row.emoji,
                            seedName = row.seedName,
                        ).also { it.id = row.id }
                    )
                }
            }
            CategoryMaintenanceResult(
                transactions = transactions,
                archived = archived,
                merchantRules = merchantRules,
                keywordRules = keywordRules,
                billItems = billItems,
                automationRules = automationRules + recurring,
            )
        }
        return result
    }

    // Journaled rename across every category reference and cap/notified key.
    // `seedName` is kept, so seed keywords keep
    // resolving to the renamed category. Returns null for an unknown id, a built-in
    // target name or a name collision.
    suspend fun renameCategoryEverywhere(
        categoryId: Int,
        newName: String,
        emoji: String = "",
    ): CategoryMaintenanceResult? = normalizationMutex.withLock {
        recoverCategoryNormalizationLocked()
        val saved = savedCategoryDao.getById(categoryId) ?: return@withLock null
        val oldName = saved.name
        if (NameNormalizer.normalizeWhitespace(newName).isEmpty() ||
            SpendCategory.fromStored(newName) != null
        ) return@withLock null
        val trimmed = NameNormalizer.canonicalizeName(
            newName,
            existingCategoryNames().filter {
                NameNormalizer.normalizeKey(it) != NameNormalizer.normalizeKey(oldName)
            },
        )
        if (trimmed.isBlank()) return@withLock null
        val other = savedCategoryDao.getAllNow().firstOrNull {
            it.id != categoryId && NameNormalizer.normalizeKey(it.name) == NameNormalizer.normalizeKey(trimmed)
        }
        if (other != null) return@withLock null
        val result = categoryUsage(oldName)
        val names = validatedReplacements(mapOf(oldName to trimmed))
        context.settingsDataStore.edit {
            it[pendingCategoryNormalizationKey] = JSONObject(names).toString()
            it[pendingCategoryMetadataKey] = JSONObject()
                .put("id", categoryId).put("emoji", emoji).toString()
        }
        recoverCategoryNormalizationLocked()
        result
    }

    // Delete keeps history by re-homing rows to Other (default), drops the category's
    // merchant/keyword rules and its cap. Returns null for an unknown id.
    suspend fun deleteCategoryEverywhere(
        categoryId: Int,
        rehomeTo: String = SpendCategory.OTHER.name,
    ): CategoryMaintenanceResult? {
        val saved = savedCategoryDao.getById(categoryId) ?: return null
        val oldName = saved.name
        val target = rehomeTo.trim().ifBlank { SpendCategory.OTHER.name }
        if (target == oldName) return null

        val result = db.withTransaction {
            savedCategoryDao.deleteById(categoryId)
            val transactions = transactionDao.renameCategory(oldName, target)
            val archived = budgetPeriodDao.renameCategory(oldName, target)
            val merchantRules = db.merchantRuleDao().getByCategory(oldName).size
            db.merchantRuleDao().deleteByCategory(oldName)
            val keywordRules = db.categoryKeywordRuleDao().getForCategory(oldName).size
            db.categoryKeywordRuleDao().deleteByCategory(oldName)
            val billItems = db.billItemDao().renameCategory(oldName, target)
            val automationRules = renameAutomationCategory(oldName, target)
            CategoryMaintenanceResult(
                transactions = transactions,
                archived = archived,
                merchantRules = merchantRules,
                keywordRules = keywordRules,
                billItems = billItems,
                automationRules = automationRules,
            )
        }
        val hadCap = removeCategoryPreferenceKeys(oldName)
        return result.copy(hadCap = hadCap)
    }

    private fun renameCategoryPreferences(prefs: MutablePreferences, oldName: String, newName: String): Boolean {
            val caps = parseCategoryCaps(prefs[categoryCapsStoreKey]).toMutableMap()
            val hadCap = caps.containsKey(oldName)
            if (oldName != newName) {
                caps.remove(oldName)?.let { caps.putIfAbsent(newName, it) }
            }
            if (caps.isEmpty()) {
                prefs.remove(categoryCapsStoreKey)
            } else {
                prefs[categoryCapsStoreKey] = serializeCategoryCaps(caps)
            }
            val notified = parseCategoryCapNotified(prefs[categoryCapNotifiedStoreKey]).toMutableMap()
            if (oldName != newName) {
                notified.remove(oldName)?.let { notified.putIfAbsent(newName, it) }
            }
            if (notified.isEmpty()) {
                prefs.remove(categoryCapNotifiedStoreKey)
            } else {
                prefs[categoryCapNotifiedStoreKey] = serializeCategoryCapNotified(notified)
            }
        return hadCap
    }

    private suspend fun removeCategoryPreferenceKeys(oldName: String): Boolean {
        var hadCap = false
        context.settingsDataStore.edit { prefs ->
            val caps = parseCategoryCaps(prefs[categoryCapsStoreKey]).toMutableMap()
            hadCap = caps.remove(oldName) != null
            if (caps.isEmpty()) {
                prefs.remove(categoryCapsStoreKey)
            } else {
                prefs[categoryCapsStoreKey] = serializeCategoryCaps(caps)
            }
            val notified = parseCategoryCapNotified(prefs[categoryCapNotifiedStoreKey]).toMutableMap()
            notified.remove(oldName)
            if (notified.isEmpty()) {
                prefs.remove(categoryCapNotifiedStoreKey)
            } else {
                prefs[categoryCapNotifiedStoreKey] = serializeCategoryCapNotified(notified)
            }
        }
        return hadCap
    }
}
