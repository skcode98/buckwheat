package com.danilkinkin.buckwheat.backup

import com.danilkinkin.buckwheat.billbreakdown.data.BillDetail
import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordRule
import com.danilkinkin.buckwheat.data.entities.MerchantRule
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.RecurringTemplateState
import com.danilkinkin.buckwheat.data.entities.SavedCategory
import com.danilkinkin.buckwheat.data.entities.SavedTag
import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionRule
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal

// Current database rows, read before a MERGE/SELECTIVE restore so the planner can
// match natural keys and hand out collision-free ids.
data class ExistingBackupRows(
    val accounts: List<Account> = emptyList(),
    val periods: List<BudgetPeriod> = emptyList(),
    val archived: List<ArchivedTransaction> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    // Soft-deleted rows keep their uid reserved until purge; the merge id allocator must
    // never hand out one of those uids (PK conflict on insert).
    val deletedTransactions: List<Transaction> = emptyList(),
    val savedTags: List<SavedTag> = emptyList(),
    val savedCategories: List<SavedCategory> = emptyList(),
    val recurringTemplates: List<RecurringTemplate> = emptyList(),
    val savingsGoals: List<SavingsGoal> = emptyList(),
    val billDetails: List<BillDetail> = emptyList(),
    val billItems: List<BillItem> = emptyList(),
    val rules: List<TransactionRule> = emptyList(),
    val merchantRules: List<MerchantRule> = emptyList(),
    val categoryKeywordRules: List<CategoryKeywordRule> = emptyList(),
)

// old backup id -> id in the resulting database (existing row or freshly allocated).
data class BackupIdMaps(
    val accounts: Map<Long, Long> = emptyMap(),
    val budgetPeriods: Map<Int, Int> = emptyMap(),
    val transactions: Map<Int, Int> = emptyMap(),
    val archivedTransactions: Map<Int, Int> = emptyMap(),
    val billDetails: Map<Long, Long> = emptyMap(),
)

// Everything a MERGE/SELECTIVE restore has to insert, already remapped onto local ids.
data class MergePlan(
    val accounts: List<Account> = emptyList(),
    val periods: List<BudgetPeriod> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val archivedTransactions: List<ArchivedTransaction> = emptyList(),
    val billDetails: List<BillDetail> = emptyList(),
    val billItems: List<BillItem> = emptyList(),
    val savedTags: List<SavedTag> = emptyList(),
    val savedCategories: List<SavedCategory> = emptyList(),
    val recurringTemplates: List<RecurringTemplate> = emptyList(),
    val savingsGoals: List<SavingsGoal> = emptyList(),
    val rules: List<TransactionRule> = emptyList(),
    val merchantRules: List<MerchantRule> = emptyList(),
    val categoryKeywordRules: List<CategoryKeywordRule> = emptyList(),
    val idMaps: BackupIdMaps = BackupIdMaps(),
    val skipped: Map<BackupTable, Int> = emptyMap(),
)

// Keeps only the enabled sections (plus their dependencies) and applies the optional
// transaction date range.
fun BackupData.select(tables: Set<BackupTable>, dateRange: LongRange? = null): BackupData {
    val selected = tables.withDependencies()
    fun isSelected(table: BackupTable) = table in selected
    fun inRange(time: Long) = dateRange == null || dateRange.contains(time)

    return copy(
        accounts = if (isSelected(BackupTable.ACCOUNTS)) accounts else emptyList(),
        budgetPeriods = if (isSelected(BackupTable.BUDGET_PERIODS)) budgetPeriods else emptyList(),
        transactions = if (isSelected(BackupTable.TRANSACTIONS)) {
            // Tombstones are not restorable data (see BackupData).
            transactions.filter { !it.isDeleted && inRange(it.date.time) }
        } else {
            emptyList()
        },
        archivedTransactions = if (isSelected(BackupTable.ARCHIVED_TRANSACTIONS)) {
            archivedTransactions.filter { inRange(it.date.time) }
        } else {
            emptyList()
        },
        billDetails = if (isSelected(BackupTable.BILL_DETAILS)) billDetails else emptyList(),
        billItems = if (isSelected(BackupTable.BILL_ITEMS)) billItems else emptyList(),
        savedTags = if (isSelected(BackupTable.SAVED_TAGS)) savedTags else emptyList(),
        savedCategories = if (isSelected(BackupTable.SAVED_CATEGORIES)) savedCategories else emptyList(),
        merchantRules = if (isSelected(BackupTable.MERCHANT_RULES)) merchantRules else emptyList(),
        categoryKeywordRules = if (isSelected(BackupTable.CATEGORY_KEYWORD_RULES)) {
            categoryKeywordRules
        } else {
            emptyList()
        },
        recurringTemplates = if (isSelected(BackupTable.RECURRING_TEMPLATES)) {
            recurringTemplates
        } else {
            emptyList()
        },
        savingsGoals = if (isSelected(BackupTable.SAVINGS_GOALS)) savingsGoals else emptyList(),
        rules = if (isSelected(BackupTable.RULES)) rules else emptyList(),
        budgetPreferences = if (isSelected(BackupTable.BUDGET_PREFERENCES)) {
            budgetPreferences
        } else {
            emptyMap()
        },
        settingsPreferences = if (isSelected(BackupTable.SETTINGS_PREFERENCES)) {
            settingsPreferences
        } else {
            emptyMap()
        },
    )
}

/**
 * Plans a merge of [backup] into [existing]: every inserted row gets a fresh local id and
 * every foreign id is remapped through [MergePlan.idMaps]. Rows whose natural key already
 * exists locally are not inserted again; the backup id maps to the local id instead.
 */
fun buildMergePlan(backup: BackupData, existing: ExistingBackupRows): MergePlan {
    val skipped = LinkedHashMap<BackupTable, Int>()
    fun skip(table: BackupTable) {
        skipped[table] = (skipped[table] ?: 0) + 1
    }

    // ---- Accounts: match by (name, type, last4) ----
    val accountAllocator = IdAllocator(existing.accounts.map { it.id })
    val accountIndex = HashMap<AccountKey, Long>()
    existing.accounts.forEach { accountIndex.putIfAbsent(it.naturalKey(), it.id) }
    val accountMap = LinkedHashMap<Long, Long>()
    val accountsToInsert = mutableListOf<Account>()
    backup.accounts.forEach { account ->
        val key = account.naturalKey()
        val existingId = accountIndex[key]
        if (existingId != null) {
            accountMap[account.id] = existingId
            skip(BackupTable.ACCOUNTS)
        } else {
            val newId = accountAllocator.allocate()
            accountMap[account.id] = newId
            accountIndex[key] = newId
            accountsToInsert += account.copy().also { it.id = newId }
        }
    }

    // ---- Budget periods: match by (start, finish) ----
    val periodAllocator = IdAllocator(existing.periods.map { it.id.toLong() })
    val periodIndex = HashMap<PeriodKey, Int>()
    existing.periods.forEach { periodIndex.putIfAbsent(it.naturalKey(), it.id) }
    val periodMap = LinkedHashMap<Int, Int>()
    val periodsToInsert = mutableListOf<BudgetPeriod>()
    backup.budgetPeriods.forEach { period ->
        val key = period.naturalKey()
        val existingId = periodIndex[key]
        if (existingId != null) {
            periodMap[period.id] = existingId
            skip(BackupTable.BUDGET_PERIODS)
        } else {
            val newId = periodAllocator.allocate().toInt()
            periodMap[period.id] = newId
            periodIndex[key] = newId
            periodsToInsert += period.copy().also { it.id = newId }
        }
    }

    // ---- Transactions: match by natural key, remap accounts ----
    // One allocator for current + archived rows: a bill parent id must stay unambiguous.
    val transactionAllocator = IdAllocator(
        existing.transactions.map { it.uid.toLong() } +
            existing.deletedTransactions.map { it.uid.toLong() } +
            existing.archived.map { it.uid.toLong() }
    )
    val transactionIndex = HashMap<TransactionKey, Int>()
    existing.transactions.forEach { transactionIndex.putIfAbsent(it.naturalKey(), it.uid) }
    val transactionMap = LinkedHashMap<Int, Int>()
    val transactionsToInsert = mutableListOf<Transaction>()
    backup.transactions.forEach { transaction ->
        if (transaction.isDeleted) {
            // Never merge a tombstone back into the live table.
            skip(BackupTable.TRANSACTIONS)
            return@forEach
        }
        val mapped = transaction.copy(
            accountId = transaction.accountId?.let { accountMap[it] ?: it },
            toAccountId = transaction.toAccountId?.let { accountMap[it] ?: it },
        )
        val key = mapped.naturalKey()
        val existingUid = transactionIndex[key]
        if (existingUid != null) {
            transactionMap[transaction.uid] = existingUid
            skip(BackupTable.TRANSACTIONS)
        } else {
            val newUid = transactionAllocator.allocate().toInt()
            transactionMap[transaction.uid] = newUid
            transactionIndex[key] = newUid
            transactionsToInsert += mapped.copy().also { it.uid = newUid }
        }
    }

    // ---- Archived transactions: same, period + account remapped ----
    val archivedIndex = HashMap<ArchivedKey, Int>()
    existing.archived.forEach { archivedIndex.putIfAbsent(it.naturalKey(), it.uid) }
    val archivedMap = LinkedHashMap<Int, Int>()
    val archivedToInsert = mutableListOf<ArchivedTransaction>()
    backup.archivedTransactions.forEach { transaction ->
        val mapped = transaction.copy(
            periodId = periodMap[transaction.periodId] ?: transaction.periodId,
            accountId = transaction.accountId?.let { accountMap[it] ?: it },
            toAccountId = transaction.toAccountId?.let { accountMap[it] ?: it },
        )
        val key = mapped.naturalKey()
        val existingUid = archivedIndex[key]
        if (existingUid != null) {
            archivedMap[transaction.uid] = existingUid
            skip(BackupTable.ARCHIVED_TRANSACTIONS)
        } else {
            val newUid = transactionAllocator.allocate().toInt()
            archivedMap[transaction.uid] = newUid
            archivedIndex[key] = newUid
            archivedToInsert += mapped.copy().also { it.uid = newUid }
        }
    }

    // ---- Bills: one per (mapped) parent transaction ----
    val billAllocator = IdAllocator(existing.billDetails.map { it.id })
    val billByParent = HashMap<Int, Long>()
    existing.billDetails.forEach { billByParent.putIfAbsent(it.parentTransactionId, it.id) }
    val billMap = LinkedHashMap<Long, Long>()
    val billsToInsert = mutableListOf<BillDetail>()
    backup.billDetails.forEach { bill ->
        val mappedParent = transactionMap[bill.parentTransactionId]
            ?: archivedMap[bill.parentTransactionId]
        if (mappedParent == null) {
            skip(BackupTable.BILL_DETAILS)
            return@forEach
        }
        val existingBillId = billByParent[mappedParent]
        if (existingBillId != null) {
            billMap[bill.id] = existingBillId
            skip(BackupTable.BILL_DETAILS)
        } else {
            val newId = billAllocator.allocate()
            billMap[bill.id] = newId
            billByParent[mappedParent] = newId
            billsToInsert += bill.copy(id = newId, parentTransactionId = mappedParent)
        }
    }

    // ---- Bill items: match by (mapped bill, name, line total, position) ----
    val billItemAllocator = IdAllocator(existing.billItems.map { it.id })
    val billItemIndex = HashSet<BillItemKey>()
    existing.billItems.forEach { billItemIndex.add(it.naturalKey()) }
    val billItemsToInsert = mutableListOf<BillItem>()
    backup.billItems.forEach { item ->
        val mappedBill = billMap[item.billDetailId]
        if (mappedBill == null) {
            skip(BackupTable.BILL_ITEMS)
            return@forEach
        }
        val mapped = item.copy(billDetailId = mappedBill)
        if (billItemIndex.add(mapped.naturalKey())) {
            billItemsToInsert += mapped.copy(id = billItemAllocator.allocate())
        } else {
            skip(BackupTable.BILL_ITEMS)
        }
    }

    // ---- Standalone lists: skip rows whose content already exists ----
    val tagAllocator = IdAllocator(existing.savedTags.map { it.id.toLong() })
    val tagNames = existing.savedTags.mapTo(HashSet<String>()) { it.name }
    val tagsToInsert = mutableListOf<SavedTag>()
    backup.savedTags.forEach { tag ->
        if (tagNames.add(tag.name)) {
            tagsToInsert += tag.copy().also { it.id = tagAllocator.allocate().toInt() }
        } else {
            skip(BackupTable.SAVED_TAGS)
        }
    }

    val categoryAllocator = IdAllocator(existing.savedCategories.map { it.id.toLong() })
    val categoryNames = existing.savedCategories.mapTo(HashSet<String>()) { it.name }
    val categoriesToInsert = mutableListOf<SavedCategory>()
    backup.savedCategories.forEach { category ->
        if (categoryNames.add(category.name)) {
            categoriesToInsert += category.copy()
                .also { it.id = categoryAllocator.allocate().toInt() }
        } else {
            skip(BackupTable.SAVED_CATEGORIES)
        }
    }

    val recurringAllocator = IdAllocator(existing.recurringTemplates.map { it.id.toLong() })
    val recurringIndex = HashSet<RecurringKey>()
    existing.recurringTemplates.forEach { recurringIndex.add(it.naturalKey()) }
    val recurringToInsert = mutableListOf<RecurringTemplate>()
    backup.recurringTemplates.forEach { template ->
        if (recurringIndex.add(template.naturalKey())) {
            recurringToInsert += template.copy(id = recurringAllocator.allocate().toInt())
        } else {
            skip(BackupTable.RECURRING_TEMPLATES)
        }
    }

    val goalAllocator = IdAllocator(existing.savingsGoals.map { it.id })
    val goalIndex = HashSet<GoalKey>()
    existing.savingsGoals.forEach { goalIndex.add(it.naturalKey()) }
    val goalsToInsert = mutableListOf<SavingsGoal>()
    backup.savingsGoals.forEach { goal ->
        if (goalIndex.add(goal.naturalKey())) {
            goalsToInsert += goal.copy(id = goalAllocator.allocate())
        } else {
            skip(BackupTable.SAVINGS_GOALS)
        }
    }

    // ---- Rules: match by (name, conditions, actions) ----
    // The audit table is device-local and not part of a backup, so no rule id is
    // referenced anywhere else in the payload; fresh ids are enough.
    val ruleAllocator = IdAllocator(existing.rules.map { it.id })
    val ruleIndex = HashSet<RuleKey>()
    existing.rules.forEach { ruleIndex.add(it.naturalKey()) }
    val rulesToInsert = mutableListOf<TransactionRule>()
    backup.rules.forEach { rule ->
        if (ruleIndex.add(rule.naturalKey())) {
            rulesToInsert += rule.copy().also { it.id = ruleAllocator.allocate() }
        } else {
            skip(BackupTable.RULES)
        }
    }

    // ---- Merchant rules: pattern is unique, so an existing pattern wins ----
    val merchantAllocator = IdAllocator(existing.merchantRules.map { it.id })
    val merchantPatterns = existing.merchantRules.mapTo(HashSet<String>()) { it.pattern }
    val merchantRulesToInsert = mutableListOf<MerchantRule>()
    backup.merchantRules.forEach { rule ->
        if (merchantPatterns.add(rule.pattern)) {
            merchantRulesToInsert += rule.copy().also { it.id = merchantAllocator.allocate() }
        } else {
            skip(BackupTable.MERCHANT_RULES)
        }
    }

    // ---- Keyword rules: match by (category, keyword, kind) ----
    val keywordAllocator = IdAllocator(existing.categoryKeywordRules.map { it.id })
    val keywordIndex = HashSet<KeywordRuleKey>()
    existing.categoryKeywordRules.forEach { keywordIndex.add(it.naturalKey()) }
    val keywordRulesToInsert = mutableListOf<CategoryKeywordRule>()
    backup.categoryKeywordRules.forEach { rule ->
        if (keywordIndex.add(rule.naturalKey())) {
            keywordRulesToInsert += rule.copy().also { it.id = keywordAllocator.allocate() }
        } else {
            skip(BackupTable.CATEGORY_KEYWORD_RULES)
        }
    }

    return MergePlan(
        accounts = accountsToInsert,
        periods = periodsToInsert,
        transactions = transactionsToInsert,
        archivedTransactions = archivedToInsert,
        billDetails = billsToInsert,
        billItems = billItemsToInsert,
        savedTags = tagsToInsert,
        savedCategories = categoriesToInsert,
        recurringTemplates = recurringToInsert,
        savingsGoals = goalsToInsert,
        rules = rulesToInsert,
        merchantRules = merchantRulesToInsert,
        categoryKeywordRules = keywordRulesToInsert,
        idMaps = BackupIdMaps(
            accounts = accountMap,
            budgetPeriods = periodMap,
            transactions = transactionMap,
            archivedTransactions = archivedMap,
            billDetails = billMap,
        ),
        skipped = skipped.toMap(),
    )
}

// ---------- Natural keys ----------

private fun BigDecimal.normalized(): String = stripTrailingZeros().toPlainString()

private data class AccountKey(val name: String, val type: AccountType, val last4: String)
private data class PeriodKey(val start: Long, val finish: Long)
private data class TransactionKey(
    val type: TransactionType,
    val value: String,
    val date: Long,
    val comment: String,
    val accountId: Long?,
    val toAccountId: Long?,
    val budgetMarker: Boolean,
)
private data class ArchivedKey(
    val periodId: Int,
    val type: TransactionType,
    val value: String,
    val date: Long,
    val comment: String,
    val accountId: Long?,
    val toAccountId: Long?,
    val budgetMarker: Boolean,
)
private data class BillItemKey(
    val billId: Long,
    val name: String,
    val lineTotal: String,
    val position: Int,
)
private data class RecurringKey(
    val amount: String,
    val comment: String,
    val dayOfMonth: Int,
    val enabled: Boolean,
    // Identity fields added by F12. Derived dates (anchor/next/last) are deliberately
    // excluded: they move with charging, and a merge must not duplicate a subscription
    // just because its next date advanced. mandateKey is a matching hint, not identity.
    val cadence: String,
    val state: RecurringTemplateState,
)
private data class GoalKey(val name: String, val target: String, val createdAt: Long)
private data class RuleKey(val name: String, val conditions: String, val actions: String)
private data class KeywordRuleKey(val category: String, val keyword: String, val kind: String)

private fun Account.naturalKey() = AccountKey(name, type, last4Digits)
private fun BudgetPeriod.naturalKey() = PeriodKey(startDate.time, finishDate.time)
private fun Transaction.naturalKey() = TransactionKey(
    type = type,
    value = value.normalized(),
    date = date.time,
    comment = comment,
    accountId = accountId,
    toAccountId = toAccountId,
    // Included so a synthetic budget marker never collapses into a real income row.
    budgetMarker = isBudgetMarker,
)
private fun ArchivedTransaction.naturalKey() = ArchivedKey(
    periodId = periodId,
    type = type,
    value = value.normalized(),
    date = date.time,
    comment = comment,
    accountId = accountId,
    toAccountId = toAccountId,
    budgetMarker = isBudgetMarker,
)
private fun BillItem.naturalKey() = BillItemKey(
    billId = billDetailId,
    name = itemName,
    lineTotal = lineTotal.normalized(),
    position = position,
)
private fun RecurringTemplate.naturalKey() = RecurringKey(
    amount = amount.normalized(),
    comment = comment,
    dayOfMonth = dayOfMonth,
    enabled = enabled,
    cadence = cadence,
    state = state,
)
private fun SavingsGoal.naturalKey() = GoalKey(
    name = name,
    target = targetAmount.normalized(),
    createdAt = createdAt.time,
)
private fun TransactionRule.naturalKey() = RuleKey(
    name = name,
    conditions = conditionsJson,
    actions = actionsJson,
)
private fun CategoryKeywordRule.naturalKey() = KeywordRuleKey(
    category = category,
    keyword = keyword,
    kind = kind,
)

private class IdAllocator(used: Collection<Long>) {
    private var next: Long = ((used.maxOrNull() ?: 0L) + 1L).coerceAtLeast(1L)

    fun allocate(): Long = next++
}
