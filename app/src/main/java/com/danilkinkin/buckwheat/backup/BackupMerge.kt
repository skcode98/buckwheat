package com.danilkinkin.buckwheat.backup

import com.danilkinkin.buckwheat.billbreakdown.data.BillDetail
import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.RuleApplication
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.AgentArtifact
import com.danilkinkin.buckwheat.data.entities.AgentArtifactKind
import com.danilkinkin.buckwheat.data.entities.AgentConversation
import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import com.danilkinkin.buckwheat.data.entities.BalanceSnapshot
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
import com.danilkinkin.buckwheat.data.entities.AssetEntity
import com.danilkinkin.buckwheat.data.entities.AssetValuationEntity
import com.danilkinkin.buckwheat.data.entities.DebtEntity
import com.danilkinkin.buckwheat.data.entities.SavedTransactionFilter
import com.danilkinkin.buckwheat.data.budget.normalizeAccountIds
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import java.math.BigDecimal

// Current database rows, read before a MERGE/SELECTIVE restore so the planner can
// match natural keys and hand out collision-free ids.
data class ExistingBackupRows(
    val ruleApplications: List<RuleApplication> = emptyList(),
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
    val balanceSnapshots: List<BalanceSnapshot> = emptyList(),
    val agentConversations: List<AgentConversation> = emptyList(),
    val agentMessages: List<AgentMessage> = emptyList(),
    val agentArtifacts: List<AgentArtifact> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),
    val assets: List<AssetEntity> = emptyList(),
    val assetValuations: List<AssetValuationEntity> = emptyList(),
    val savedTransactionFilters: List<SavedTransactionFilter> = emptyList(),
)

// old backup id -> id in the resulting database (existing row or freshly allocated).
data class BackupIdMaps(
    val accounts: Map<Long, Long> = emptyMap(),
    val budgetPeriods: Map<Int, Int> = emptyMap(),
    val transactions: Map<Int, Int> = emptyMap(),
    val archivedTransactions: Map<Int, Int> = emptyMap(),
    val billDetails: Map<Long, Long> = emptyMap(),
    val agentConversations: Map<Long, Long> = emptyMap(),
    val agentMessages: Map<Long, Long> = emptyMap(),
    val debts: Map<Long, Long> = emptyMap(),
    val assets: Map<Long, Long> = emptyMap(),
)

// Everything a MERGE/SELECTIVE restore has to insert, already remapped onto local ids.
data class MergePlan(
    val ruleApplications: List<RuleApplication> = emptyList(),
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
    val balanceSnapshots: List<BalanceSnapshot> = emptyList(),
    val agentConversations: List<AgentConversation> = emptyList(),
    val agentMessages: List<AgentMessage> = emptyList(),
    val agentArtifacts: List<AgentArtifact> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),
    val assets: List<AssetEntity> = emptyList(),
    val assetValuations: List<AssetValuationEntity> = emptyList(),
    val savedTransactionFilters: List<SavedTransactionFilter> = emptyList(),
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
        ruleApplications = if (isSelected(BackupTable.RULE_APPLICATIONS)) {
            ruleApplications.filter { inRange(it.appliedAt.time) }
        } else emptyList(),
        balanceSnapshots = if (isSelected(BackupTable.BALANCE_SNAPSHOTS)) {
            balanceSnapshots.filter { inRange(it.date.time) }
        } else {
            emptyList()
        },
        agentConversations = if (isSelected(BackupTable.AGENT_CONVERSATIONS)) {
            agentConversations
        } else {
            emptyList()
        },
        agentMessages = if (isSelected(BackupTable.AGENT_MESSAGES)) {
            agentMessages
        } else {
            emptyList()
        },
        agentArtifacts = if (isSelected(BackupTable.AGENT_ARTIFACTS)) {
            agentArtifacts
        } else {
            emptyList()
        },
        billImages = if (isSelected(BackupTable.BILL_IMAGES)) billImages else emptyMap(),
        widgetLayouts = if (isSelected(BackupTable.WIDGET_LAYOUTS)) widgetLayouts else emptyMap(),
        debts = if (isSelected(BackupTable.DEBTS)) debts else emptyList(),
        assets = if (isSelected(BackupTable.ASSETS)) assets else emptyList(),
        assetValuations = if (isSelected(BackupTable.ASSET_VALUATIONS)) assetValuations else emptyList(),
        savedTransactionFilters = if (isSelected(BackupTable.SAVED_TRANSACTION_FILTERS)) savedTransactionFilters else emptyList(),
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
    // Matches are consumed one-for-one from the existing rows only. Indexing rows
    // inserted from the backup itself would collapse two distinct backup accounts
    // that share a key (e.g. every account in a masked backup) into one local row.
    val accountAllocator = IdAllocator(existing.accounts.map { it.id })
    val accountIndex = HashMap<AccountKey, ArrayDeque<Long>>()
    existing.accounts.forEach { account ->
        // Placeholder rows in a masked/anonymous backup must never be matched against
        // real local accounts (or placeholders from another backup): their names and
        // last4 are redaction text, not identity.
        if (!account.isMaskedPlaceholder()) {
            accountIndex.getOrPut(account.naturalKey()) { ArrayDeque() }.addLast(account.id)
        }
    }
    val accountMap = LinkedHashMap<Long, Long>()
    val accountsToInsert = mutableListOf<Account>()
    backup.accounts.forEach { account ->
        val key = account.naturalKey()
        val existingId = if (account.isMaskedPlaceholder()) {
            null
        } else {
            accountIndex[key]?.removeFirstOrNull()
        }
        if (existingId != null) {
            accountMap[account.id] = existingId
            skip(BackupTable.ACCOUNTS)
        } else {
            val newId = accountAllocator.allocate()
            accountMap[account.id] = newId
            accountsToInsert += account.copy().also { it.id = newId }
        }
    }

    // ---- Budget periods: match by (start, finish) ----
    val periodAllocator = IdAllocator(existing.periods.map { it.id.toLong() })
    val periodIndex = HashMap<PeriodKey, ArrayDeque<Int>>()
    existing.periods.forEach { period ->
        periodIndex.getOrPut(period.naturalKey()) { ArrayDeque() }.addLast(period.id)
    }
    val periodMap = LinkedHashMap<Int, Int>()
    val periodsToInsert = mutableListOf<BudgetPeriod>()
    backup.budgetPeriods.forEach { period ->
        val key = period.naturalKey()
        val existingId = periodIndex[key]?.removeFirstOrNull()
        if (existingId != null) {
            periodMap[period.id] = existingId
            skip(BackupTable.BUDGET_PERIODS)
        } else {
            val newId = periodAllocator.allocate().toInt()
            periodMap[period.id] = newId
            // The scope CSV references backup account ids; remap it through the
            // account map so the merged period keeps tracking the same accounts.
            periodsToInsert += period.copy(
                accountIds = remapAccountIds(period.accountIds, accountMap),
            ).also { it.id = newId }
        }
    }

    // ---- Debts: match by natural key, remember id map before transaction remap ----
    val debtAllocator = IdAllocator(existing.debts.map { it.id })
    val debtIndex = HashMap<DebtKey, ArrayDeque<Long>>()
    existing.debts.forEach { debtIndex.getOrPut(it.naturalKey()) { ArrayDeque() }.addLast(it.id) }
    val debtMap = LinkedHashMap<Long, Long>()
    val debtsToInsert = mutableListOf<DebtEntity>()
    backup.debts.forEach { debt ->
        val existingId = debtIndex[debt.naturalKey()]?.removeFirstOrNull()
        if (existingId != null) {
            debtMap[debt.id] = existingId
            skip(BackupTable.DEBTS)
        } else {
            val newId = debtAllocator.allocate()
            debtMap[debt.id] = newId
            debtsToInsert += debt.copy(id = newId)
        }
    }

    // ---- Recurring templates: match by natural key, remember the id map ----
    // Transaction provenance references backup template ids, so this map must exist
    // before live/archived transaction copies are remapped onto local ids.
    val recurringAllocator = IdAllocator(existing.recurringTemplates.map { it.id.toLong() })
    val recurringIndex = HashMap<RecurringKey, Int>()
    existing.recurringTemplates.forEach { recurringIndex.putIfAbsent(it.naturalKey(), it.id) }
    val recurringMap = LinkedHashMap<Int, Int>()
    val recurringToInsert = mutableListOf<RecurringTemplate>()
    backup.recurringTemplates.forEach { template ->
        val key = template.naturalKey()
        val existingId = recurringIndex[key]
        if (existingId != null) {
            recurringMap[template.id] = existingId
            skip(BackupTable.RECURRING_TEMPLATES)
        } else {
            val newId = recurringAllocator.allocate().toInt()
            recurringMap[template.id] = newId
            recurringIndex[key] = newId
            recurringToInsert += template.copy(id = newId)
        }
    }

    // ---- Transactions: match by natural key, remap accounts ----
    // One allocator for current + archived rows: a bill parent id must stay unambiguous.
    val transactionAllocator = IdAllocator(
        existing.transactions.map { it.uid.toLong() } +
            existing.deletedTransactions.map { it.uid.toLong() } +
            existing.archived.map { it.uid.toLong() }
    )
    // Existing rows are matched one-for-one (consume-once): indexing rows inserted
    // from the backup itself would collapse legitimately repeated identical
    // purchases in the backup into a single local row.
    // Exact key includes note; a second pass matches ignoring note so a backup that
    // predates a note-only edit still maps to the edited local row. Matching exact
    // keys first keeps note-distinct genuine purchases from collapsing.
    val transactionExactIndex = HashMap<TransactionKey, ArrayDeque<Int>>()
    existing.transactions.forEach { transaction ->
        transactionExactIndex.getOrPut(transaction.naturalKey()) { ArrayDeque() }
            .addLast(transaction.uid)
    }
    val transactionMap = LinkedHashMap<Int, Int>()
    val transactionsToInsert = mutableListOf<Transaction>()
    val liveTransactions = backup.transactions.filter { !it.isDeleted }
    backup.transactions.filter { it.isDeleted }.forEach { skip(BackupTable.TRANSACTIONS) }
    val mappedTransactions = liveTransactions.map { transaction ->
        transaction to transaction.copy(
            accountId = transaction.accountId?.let { accountMap[it] ?: it },
            toAccountId = transaction.toAccountId?.let { accountMap[it] ?: it },
            recurringTemplateId = transaction.recurringTemplateId?.let(recurringMap::get),
        )
    }
    val matchedTransactionUids = HashMap<Int, Int>()
    val consumedTransactionUids = HashSet<Int>()
    mappedTransactions.forEach { (original, mapped) ->
        val existingUid = transactionExactIndex[mapped.naturalKey()]?.removeFirstOrNull()
        if (existingUid != null) {
            matchedTransactionUids[original.uid] = existingUid
            consumedTransactionUids += existingUid
        }
    }
    val transactionFallbackIndex = HashMap<TransactionKey, ArrayDeque<Int>>()
    existing.transactions.forEach { transaction ->
        if (transaction.uid !in consumedTransactionUids) {
            transactionFallbackIndex.getOrPut(transaction.naturalKey().copy(note = "")) { ArrayDeque() }
                .addLast(transaction.uid)
        }
    }
    mappedTransactions.forEach { (original, mapped) ->
        if (original.uid in matchedTransactionUids) return@forEach
        val existingUid = transactionFallbackIndex[mapped.naturalKey().copy(note = "")]?.removeFirstOrNull()
        if (existingUid != null) {
            matchedTransactionUids[original.uid] = existingUid
            consumedTransactionUids += existingUid
        }
    }
    liveTransactions.forEach { transaction ->
        val mapped = transaction.copy(
            accountId = transaction.accountId?.let { accountMap[it] ?: it },
            toAccountId = transaction.toAccountId?.let { accountMap[it] ?: it },
            recurringTemplateId = transaction.recurringTemplateId?.let(recurringMap::get),
        )
        val existingUid = matchedTransactionUids[transaction.uid]
        if (existingUid != null) {
            transactionMap[transaction.uid] = existingUid
            skip(BackupTable.TRANSACTIONS)
        } else {
            val newUid = transactionAllocator.allocate().toInt()
            transactionMap[transaction.uid] = newUid
            transactionsToInsert += mapped.copy().also { it.uid = newUid }
        }
    }

    // ---- Archived transactions: same, period + account remapped ----
    val archivedExactIndex = HashMap<ArchivedKey, ArrayDeque<Int>>()
    existing.archived.forEach { transaction ->
        archivedExactIndex.getOrPut(transaction.naturalKey()) { ArrayDeque() }
            .addLast(transaction.uid)
    }
    val archivedMap = LinkedHashMap<Int, Int>()
    val archivedToInsert = mutableListOf<ArchivedTransaction>()
    val mappedArchived = backup.archivedTransactions.map { transaction ->
        transaction to transaction.copy(
            periodId = periodMap[transaction.periodId] ?: transaction.periodId,
            accountId = transaction.accountId?.let { accountMap[it] ?: it },
            toAccountId = transaction.toAccountId?.let { accountMap[it] ?: it },
            recurringTemplateId = transaction.recurringTemplateId?.let(recurringMap::get),
            debtId = transaction.debtId?.let { debtMap[it] ?: it },
        )
    }
    val matchedArchivedUids = HashMap<Int, Int>()
    val consumedArchivedUids = HashSet<Int>()
    mappedArchived.forEach { (original, mapped) ->
        val existingUid = archivedExactIndex[mapped.naturalKey()]?.removeFirstOrNull()
        if (existingUid != null) {
            matchedArchivedUids[original.uid] = existingUid
            consumedArchivedUids += existingUid
        }
    }
    val archivedFallbackIndex = HashMap<ArchivedKey, ArrayDeque<Int>>()
    existing.archived.forEach { transaction ->
        if (transaction.uid !in consumedArchivedUids) {
            archivedFallbackIndex.getOrPut(transaction.naturalKey().copy(note = "")) { ArrayDeque() }
                .addLast(transaction.uid)
        }
    }
    mappedArchived.forEach { (original, mapped) ->
        if (original.uid in matchedArchivedUids) return@forEach
        val existingUid = archivedFallbackIndex[mapped.naturalKey().copy(note = "")]?.removeFirstOrNull()
        if (existingUid != null) {
            matchedArchivedUids[original.uid] = existingUid
            consumedArchivedUids += existingUid
        }
    }
    backup.archivedTransactions.forEach { transaction ->
        val mapped = transaction.copy(
            periodId = periodMap[transaction.periodId] ?: transaction.periodId,
            accountId = transaction.accountId?.let { accountMap[it] ?: it },
            toAccountId = transaction.toAccountId?.let { accountMap[it] ?: it },
            recurringTemplateId = transaction.recurringTemplateId?.let(recurringMap::get),
            debtId = transaction.debtId?.let { debtMap[it] ?: it },
        )
        val existingUid = matchedArchivedUids[transaction.uid]
        if (existingUid != null) {
            archivedMap[transaction.uid] = existingUid
            skip(BackupTable.ARCHIVED_TRANSACTIONS)
        } else {
            val newUid = transactionAllocator.allocate().toInt()
            archivedMap[transaction.uid] = newUid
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
    val ruleAllocator = IdAllocator(existing.rules.map { it.id })
    val ruleIndex = existing.rules.associate { it.naturalKey() to it.id }.toMutableMap()
    val ruleMap = mutableMapOf<Long, Long>()
    val rulesToInsert = mutableListOf<TransactionRule>()
    backup.rules.forEach { rule ->
        val key = rule.naturalKey()
        val existingId = ruleIndex[key]
        if (existingId != null) skip(BackupTable.RULES)
        ruleMap[rule.id] = existingId ?: ruleAllocator.allocate().also { id ->
            rulesToInsert += rule.copy().also { it.id = id }
            ruleIndex[key] = id
        }
    }

    // RuleApplication equality excludes its generated primary key. Missing parents
    // remain history only; never attach undo to a coincidentally matching local uid.
    val historyIndex = existing.ruleApplications.toMutableSet()
    val historyToInsert = backup.ruleApplications.mapNotNull { row ->
        val mapped = row.copy(
            ruleId = ruleMap[row.ruleId] ?: 0L,
            transactionUid = row.transactionUid?.let(transactionMap::get),
        )
        if (historyIndex.add(mapped)) mapped else {
            skip(BackupTable.RULE_APPLICATIONS)
            null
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

    // ---- Balance snapshots: match by (mapped account, date, balance) ----
    val snapshotAllocator = IdAllocator(existing.balanceSnapshots.map { it.id })
    val existingAccountIds = existing.accounts.mapTo(HashSet<Long>()) { it.id }
    val snapshotIndex = HashSet<SnapshotKey>()
    existing.balanceSnapshots.forEach { snapshotIndex.add(it.naturalKey()) }
    val snapshotsToInsert = mutableListOf<BalanceSnapshot>()
    backup.balanceSnapshots.forEach { snapshot ->
        val mappedAccount = accountMap[snapshot.accountId]
            ?: snapshot.accountId.takeIf { it in existingAccountIds }
        if (mappedAccount == null) {
            skip(BackupTable.BALANCE_SNAPSHOTS)
            return@forEach
        }
        val mapped = snapshot.copy(accountId = mappedAccount)
        if (snapshotIndex.add(mapped.naturalKey())) {
            snapshotsToInsert += mapped.copy().also { it.id = snapshotAllocator.allocate() }
        } else {
            skip(BackupTable.BALANCE_SNAPSHOTS)
        }
    }

    // ---- Assets: match by natural key, remap linked debt ----
    val assetAllocator = IdAllocator(existing.assets.map { it.id })
    val assetIndex = HashMap<AssetKey, ArrayDeque<Long>>()
    existing.assets.forEach { assetIndex.getOrPut(it.naturalKey()) { ArrayDeque() }.addLast(it.id) }
    val assetMap = LinkedHashMap<Long, Long>()
    val assetsToInsert = mutableListOf<AssetEntity>()
    backup.assets.forEach { asset ->
        val mappedDebt = asset.linkedDebtId?.let { debtMap[it] ?: it }
        val mapped = asset.copy(linkedDebtId = mappedDebt)
        val existingId = assetIndex[mapped.naturalKey()]?.removeFirstOrNull()
        if (existingId != null) {
            assetMap[asset.id] = existingId
            skip(BackupTable.ASSETS)
        } else {
            val newId = assetAllocator.allocate()
            assetMap[asset.id] = newId
            assetsToInsert += mapped.copy(id = newId)
        }
    }

    // ---- Asset valuations: match by mapped asset + date + value + note ----
    val valuationAllocator = IdAllocator(existing.assetValuations.map { it.id })
    val valuationIndex = HashSet<AssetValuationKey>()
    existing.assetValuations.forEach { valuationIndex.add(it.naturalKey()) }
    val valuationsToInsert = mutableListOf<AssetValuationEntity>()
    backup.assetValuations.forEach { valuation ->
        val mappedAsset = assetMap[valuation.assetId]
            ?: existing.assets.firstOrNull { it.id == valuation.assetId }?.id
        if (mappedAsset == null) {
            skip(BackupTable.ASSET_VALUATIONS)
            return@forEach
        }
        val mapped = valuation.copy(assetId = mappedAsset)
        if (valuationIndex.add(mapped.naturalKey())) {
            valuationsToInsert += mapped.copy(id = valuationAllocator.allocate())
        } else {
            skip(BackupTable.ASSET_VALUATIONS)
        }
    }

    // ---- Saved transaction filters: match by name ----
    val filterAllocator = IdAllocator(existing.savedTransactionFilters.map { it.id })
    val filterNames = existing.savedTransactionFilters.mapTo(HashSet()) { it.name.trim().lowercase() }
    val filtersToInsert = mutableListOf<SavedTransactionFilter>()
    backup.savedTransactionFilters.forEach { filter ->
        val key = filter.name.trim().lowercase()
        if (!filterNames.add(key)) {
            skip(BackupTable.SAVED_TRANSACTION_FILTERS)
        } else {
            filtersToInsert += filter.copy(id = filterAllocator.allocate())
        }
    }

    // ---- AI chats: conversations by (title, created), then messages, then artifacts ----
    val conversationAllocator = IdAllocator(existing.agentConversations.map { it.id })
    val conversationIndex = HashMap<ConversationKey, Long>()
    existing.agentConversations.forEach { conversationIndex.putIfAbsent(it.naturalKey(), it.id) }
    val conversationMap = LinkedHashMap<Long, Long>()
    val conversationsToInsert = mutableListOf<AgentConversation>()
    backup.agentConversations.forEach { conversation ->
        val key = conversation.naturalKey()
        val existingId = conversationIndex[key]
        if (existingId != null) {
            conversationMap[conversation.id] = existingId
            skip(BackupTable.AGENT_CONVERSATIONS)
        } else {
            val newId = conversationAllocator.allocate()
            conversationMap[conversation.id] = newId
            conversationIndex[key] = newId
            conversationsToInsert += conversation.copy(id = newId)
        }
    }

    val messageAllocator = IdAllocator(existing.agentMessages.map { it.id })
    val messageIndex = HashMap<MessageKey, Long>()
    existing.agentMessages.forEach { messageIndex.putIfAbsent(it.naturalKey(), it.id) }
    val messageMap = LinkedHashMap<Long, Long>()
    val messagesToInsert = mutableListOf<AgentMessage>()
    backup.agentMessages.forEach { message ->
        val mappedConversation = conversationMap[message.conversationId]
        if (mappedConversation == null) {
            skip(BackupTable.AGENT_MESSAGES)
            return@forEach
        }
        val mapped = message.copy(conversationId = mappedConversation)
        val key = mapped.naturalKey()
        val twinId = messageIndex[key]
        if (twinId == null) {
            val newId = messageAllocator.allocate()
            messageMap[message.id] = newId
            messageIndex[key] = newId
            messagesToInsert += mapped.copy(id = newId)
        } else {
            // Map to the local twin so artifacts hanging off this message still land.
            messageMap[message.id] = twinId
            skip(BackupTable.AGENT_MESSAGES)
        }
    }

    val artifactAllocator = IdAllocator(existing.agentArtifacts.map { it.id })
    val artifactIndex = HashSet<ArtifactKey>()
    existing.agentArtifacts.forEach { artifactIndex.add(it.naturalKey()) }
    val artifactsToInsert = mutableListOf<AgentArtifact>()
    backup.agentArtifacts.forEach { artifact ->
        val mappedMessage = messageMap[artifact.messageId]
        if (mappedMessage == null) {
            skip(BackupTable.AGENT_ARTIFACTS)
            return@forEach
        }
        val mapped = artifact.copy(messageId = mappedMessage)
        if (artifactIndex.add(mapped.naturalKey())) {
            artifactsToInsert += mapped.copy(id = artifactAllocator.allocate())
        } else {
            skip(BackupTable.AGENT_ARTIFACTS)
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
        ruleApplications = historyToInsert,
        merchantRules = merchantRulesToInsert,
        categoryKeywordRules = keywordRulesToInsert,
        balanceSnapshots = snapshotsToInsert,
        agentConversations = conversationsToInsert,
        agentMessages = messagesToInsert,
        agentArtifacts = artifactsToInsert,
        debts = debtsToInsert,
        assets = assetsToInsert,
        assetValuations = valuationsToInsert,
        savedTransactionFilters = filtersToInsert,
        idMaps = BackupIdMaps(
            accounts = accountMap,
            budgetPeriods = periodMap,
            transactions = transactionMap,
            archivedTransactions = archivedMap,
            billDetails = billMap,
            agentConversations = conversationMap,
            agentMessages = messageMap,
            debts = debtMap,
            assets = assetMap,
        ),
        skipped = skipped.toMap(),
    )
}

// ---------- Natural keys ----------

private fun BigDecimal.normalized(): String = stripTrailingZeros().toPlainString()

private data class AccountKey(val name: String, val type: AccountType, val last4: String)
private data class PeriodKey(val start: Long, val finish: Long)
private data class DebtKey(val name: String, val direction: String, val initialAmount: String, val currency: String, val openedAt: Long, val closedAt: Long?, val note: String)
private data class AssetKey(val name: String, val type: String, val initialValue: String, val acquiredAt: Long, val linkedDebtId: Long?, val note: String, val archived: Boolean)
private data class AssetValuationKey(val assetId: Long, val date: Long, val value: String, val note: String)
// Note is part of the exact key; the merge also has a note-ignoring fallback pass so
// a note-only edit still matches the local row without collapsing two distinct
// purchases that happen to differ only by note.
private data class TransactionKey(
    val type: TransactionType,
    val value: String,
    val date: Long,
    val comment: String,
    val note: String?,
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
    val note: String?,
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
private data class SnapshotKey(val accountId: Long, val date: Long, val balance: String)
private data class ConversationKey(val title: String, val createdAt: Long)
private data class MessageKey(
    val conversationId: Long,
    val role: AgentMessageRole,
    val content: String,
    val createdAt: Long,
)
private data class ArtifactKey(val messageId: Long, val kind: AgentArtifactKind, val specJson: String)

private fun Account.naturalKey() = AccountKey(name, type, last4Digits)
private fun BudgetPeriod.naturalKey() = PeriodKey(startDate.time, finishDate.time)
private fun Transaction.naturalKey() = TransactionKey(
    type = type,
    value = value.normalized(),
    date = date.time,
    comment = comment,
    note = note,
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
    note = note,
    accountId = accountId,
    toAccountId = toAccountId,
    budgetMarker = isBudgetMarker,
)
private fun Account.isMaskedPlaceholder(): Boolean = last4Digits == BackupSanitizer.MASK

// Remaps a budget-scope CSV through the merge account map and returns the canonical
// form. Ids with no local counterpart are dropped rather than kept: a backup id
// that happens to collide with an unrelated local account must never silently
// become that account's scope. An empty result means "all accounts" (BudgetScope).
internal fun remapAccountIds(raw: String, accountMap: Map<Long, Long>): String =
    normalizeAccountIds(parseAccountIds(raw).mapNotNull { accountMap[it] }.joinToString(","))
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

private fun DebtEntity.naturalKey() = DebtKey(
    name = name,
    direction = direction.name,
    initialAmount = initialAmount.normalized(),
    currency = currency,
    openedAt = openedAt.time,
    closedAt = closedAt?.time,
    note = note.orEmpty(),
)

private fun AssetEntity.naturalKey() = AssetKey(
    name = name,
    type = type.name,
    initialValue = initialValue.normalized(),
    acquiredAt = acquiredAt.time,
    linkedDebtId = linkedDebtId,
    note = note.orEmpty(),
    archived = archived,
)

private fun AssetValuationEntity.naturalKey() = AssetValuationKey(
    assetId = assetId,
    date = date.time,
    value = value.normalized(),
    note = note.orEmpty(),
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
private fun BalanceSnapshot.naturalKey() = SnapshotKey(
    accountId = accountId,
    date = date.time,
    balance = balance.normalized(),
)
private fun AgentConversation.naturalKey() = ConversationKey(
    title = title,
    createdAt = createdAt.time,
)
private fun AgentMessage.naturalKey() = MessageKey(
    conversationId = conversationId,
    role = role,
    content = content,
    createdAt = createdAt.time,
)
private fun AgentArtifact.naturalKey() = ArtifactKey(
    messageId = messageId,
    kind = kind,
    specJson = specJson,
)

private class IdAllocator(used: Collection<Long>) {
    private var next: Long = ((used.maxOrNull() ?: 0L) + 1L).coerceAtLeast(1L)

    fun allocate(): Long = next++
}
