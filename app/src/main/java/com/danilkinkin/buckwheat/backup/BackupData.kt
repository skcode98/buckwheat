package com.danilkinkin.buckwheat.backup

import com.danilkinkin.buckwheat.billbreakdown.data.BillDetail
import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.billbreakdown.data.BillOcrStatus
import com.danilkinkin.buckwheat.billbreakdown.data.BillVerificationStatus
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.AgentArtifact
import com.danilkinkin.buckwheat.data.entities.AgentArtifactKind
import com.danilkinkin.buckwheat.data.entities.AgentConversation
import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import com.danilkinkin.buckwheat.data.entities.AgentMessageStatus
import com.danilkinkin.buckwheat.data.entities.BalanceSnapshot
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordKind
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordRule
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.MerchantRule
import com.danilkinkin.buckwheat.data.entities.MerchantRuleSource
import com.danilkinkin.buckwheat.data.entities.AssetEntity
import com.danilkinkin.buckwheat.data.entities.AssetType
import com.danilkinkin.buckwheat.data.entities.AssetValuationEntity
import com.danilkinkin.buckwheat.data.entities.DebtDirection
import com.danilkinkin.buckwheat.data.entities.DebtEntity
import com.danilkinkin.buckwheat.data.entities.RecurringEndMode
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.RecurringTemplateSource
import com.danilkinkin.buckwheat.data.entities.SavedTransactionFilter
import com.danilkinkin.buckwheat.data.entities.TransactionStatus
import com.danilkinkin.buckwheat.data.entities.RecurringTemplateState
import com.danilkinkin.buckwheat.data.entities.SavedCategory
import com.danilkinkin.buckwheat.data.entities.SavedTag
import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionRule
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import org.json.JSONArray
import org.json.JSONObject
import com.danilkinkin.buckwheat.data.entities.RuleApplication
import java.math.BigDecimal
import java.util.Date

// Legacy container version, still written under the old "version" key so an older
// build can read new files. New readers use formatVersion (see BackupFormat).
const val BACKUP_VERSION = 1

const val BACKUP_APP_TAG = "buckwheat"
const val BACKUP_APP_TAG_KEY = "app"
const val BACKUP_VERSION_KEY = "version"
const val BACKUP_EXPORTED_AT_KEY = "exportedAt"

// Sections added after format 2 shipped: an older v2 file may legitimately omit them.
private val OPTIONAL_TABLES = setOf(
    BackupTable.RULES,
    BackupTable.MERCHANT_RULES,
    BackupTable.CATEGORY_KEYWORD_RULES,
    BackupTable.BALANCE_SNAPSHOTS,
    BackupTable.AGENT_CONVERSATIONS,
    BackupTable.AGENT_MESSAGES,
    BackupTable.AGENT_ARTIFACTS,
    BackupTable.RULE_APPLICATIONS,
    BackupTable.BILL_IMAGES,
    BackupTable.WIDGET_LAYOUTS,
    BackupTable.DEBTS,
    BackupTable.ASSETS,
    BackupTable.ASSET_VALUATIONS,
    BackupTable.SAVED_TRANSACTION_FILTERS,
)

// Typed value for one DataStore preference entry, so a restore can recreate the exact
// Preferences.Key<*> type (a plain JSON value would blur Int vs Long vs String).
sealed class BackupValue {
    data class Bool(val value: Boolean) : BackupValue()
    data class IntValue(val value: Int) : BackupValue()
    data class LongValue(val value: Long) : BackupValue()
    data class FloatValue(val value: Float) : BackupValue()
    data class Str(val value: String) : BackupValue()
    data class StrSet(val value: Set<String>) : BackupValue()

    fun toJson(): JSONObject = when (this) {
        is Bool -> JSONObject().put("type", "Boolean").put("value", value)
        is IntValue -> JSONObject().put("type", "Int").put("value", value)
        is LongValue -> JSONObject().put("type", "Long").put("value", value)
        is FloatValue -> JSONObject().put("type", "Float").put("value", value.toDouble())
        is Str -> JSONObject().put("type", "String").put("value", value)
        is StrSet -> JSONObject().put("type", "StringSet").put("value", JSONArray(value.toList()))
    }

    companion object {
        fun fromJson(obj: JSONObject): BackupValue? {
            return when (obj.optString("type")) {
                "Boolean" -> BackupValue.Bool(obj.optBoolean("value"))
                "Int" -> BackupValue.IntValue(obj.optInt("value"))
                "Long" -> BackupValue.LongValue(obj.optLong("value"))
                "Float" -> BackupValue.FloatValue(obj.optDouble("value").toFloat())
                "String" -> BackupValue.Str(obj.optString("value"))
                "StringSet" -> {
                    val array = obj.optJSONArray("value")
                    val values = if (array == null) {
                        emptyList()
                    } else {
                        buildList {
                            for (i in 0 until array.length()) {
                                add(array.optString(i))
                            }
                        }
                    }
                    BackupValue.StrSet(values.toSet())
                }
                else -> null
            }
        }
    }
}

// Payload of a backup. The container header (format/schema/mode/checksum) is parsed
// separately into BackupHeader so this stays a plain data holder.
data class BackupData(
    val version: Int,
    val exportedAt: Long,
    val transactions: List<Transaction>,
    val budgetPeriods: List<BudgetPeriod>,
    val archivedTransactions: List<ArchivedTransaction>,
    val savedTags: List<SavedTag>,
    val savedCategories: List<SavedCategory>,
    val recurringTemplates: List<RecurringTemplate>,
    val savingsGoals: List<SavingsGoal>,
    val budgetPreferences: Map<String, BackupValue>,
    val settingsPreferences: Map<String, BackupValue>,
    // Added with multi-account support (Item 2) as a defaulted trailing field so
    // backups written before accounts existed still parse (empty list → seeded default
    // account on restore).
    val accounts: List<Account> = emptyList(),
    // Added with the smart bill breakdown, also defaulted: older backups restore with
    // no bills. Receipt bytes ride along in billImages below (path -> base64).
    val billDetails: List<BillDetail> = emptyList(),
    val billItems: List<BillItem> = emptyList(),
    // Automation rules (F9), also defaulted so older backups restore with none.
    val rules: List<TransactionRule> = emptyList(),
    // Merchant/category learning (F10), defaulted for the same reason.
    val merchantRules: List<MerchantRule> = emptyList(),
    val categoryKeywordRules: List<CategoryKeywordRule> = emptyList(),
    // Everything-is-backed-up slice, also defaulted: balance checkpoints, AI chat
    // rows, receipt image bytes (path -> base64 JPEG) and widget tile layouts
    // (SharedPreferences "KIND:id" -> JSON string).
    val balanceSnapshots: List<BalanceSnapshot> = emptyList(),
    val agentConversations: List<AgentConversation> = emptyList(),
    val agentMessages: List<AgentMessage> = emptyList(),
    val agentArtifacts: List<AgentArtifact> = emptyList(),
    val ruleApplications: List<RuleApplication> = emptyList(),
    val billImages: Map<String, String> = emptyMap(),
    val widgetLayouts: Map<String, String> = emptyMap(),
    val debts: List<DebtEntity> = emptyList(),
    val assets: List<AssetEntity> = emptyList(),
    val assetValuations: List<AssetValuationEntity> = emptyList(),
    val savedTransactionFilters: List<SavedTransactionFilter> = emptyList(),
)

// Deliberately excluded: notification markers, crash logs and soft-deleted transaction
// tombstones (never restored). API keys and the app-lock PIN stay excluded too: they are
// encrypted with a device-bound key that a backup cannot carry (see BackupRepository).

// ---------- Serialization ----------

fun BackupData.toJsonString(
    schemaVersion: Int,
    mode: BackupMode = BackupMode.FULL,
    appVersion: String = "",
): String {
    val root = JSONObject()
        .put(BACKUP_APP_TAG_KEY, BACKUP_APP_TAG)
        // Legacy field kept for older readers; formatVersion below is authoritative.
        .put(BACKUP_VERSION_KEY, version)
        .put(BACKUP_FORMAT_VERSION_KEY, BACKUP_FORMAT_VERSION)
        .put(BACKUP_SCHEMA_VERSION_KEY, schemaVersion)
        .put(BACKUP_APP_VERSION_KEY, appVersion)
        .put(BACKUP_MODE_KEY, mode.name)
        .put(BACKUP_EXPORTED_AT_KEY, exportedAt)
        .put(BackupTable.TRANSACTIONS.jsonKey, JSONArray(transactions.filterNot { it.isDeleted }.map { it.toJson() }))
        .put(BackupTable.BUDGET_PERIODS.jsonKey, JSONArray(budgetPeriods.map { it.toJson() }))
        .put(
            BackupTable.ARCHIVED_TRANSACTIONS.jsonKey,
            JSONArray(archivedTransactions.map { it.toJson() }),
        )
        .put(BackupTable.SAVED_TAGS.jsonKey, JSONArray(savedTags.map { it.toJson() }))
        .put(BackupTable.SAVED_CATEGORIES.jsonKey, JSONArray(savedCategories.map { it.toJson() }))
        .put(BackupTable.MERCHANT_RULES.jsonKey, JSONArray(merchantRules.map { it.toJson() }))
        .put(
            BackupTable.CATEGORY_KEYWORD_RULES.jsonKey,
            JSONArray(categoryKeywordRules.map { it.toJson() }),
        )
        .put(
            BackupTable.RECURRING_TEMPLATES.jsonKey,
            JSONArray(recurringTemplates.map { it.toJson() }),
        )
        .put(BackupTable.SAVINGS_GOALS.jsonKey, JSONArray(savingsGoals.map { it.toJson() }))
        .put(BackupTable.BUDGET_PREFERENCES.jsonKey, preferencesToJson(budgetPreferences))
        .put(BackupTable.SETTINGS_PREFERENCES.jsonKey, preferencesToJson(settingsPreferences))
        .put(BackupTable.ACCOUNTS.jsonKey, JSONArray(accounts.map { it.toJson() }))
        .put(BackupTable.BILL_DETAILS.jsonKey, JSONArray(billDetails.map { it.toJson() }))
        .put(BackupTable.BILL_ITEMS.jsonKey, JSONArray(billItems.map { it.toJson() }))
        .put(BackupTable.RULES.jsonKey, JSONArray(rules.map { it.toJson() }))
        .put(BackupTable.BALANCE_SNAPSHOTS.jsonKey, JSONArray(balanceSnapshots.map { it.toJson() }))
        .put(
            BackupTable.AGENT_CONVERSATIONS.jsonKey,
            JSONArray(agentConversations.map { it.toJson() }),
        )
        .put(BackupTable.AGENT_MESSAGES.jsonKey, JSONArray(agentMessages.map { it.toJson() }))
        .put(BackupTable.AGENT_ARTIFACTS.jsonKey, JSONArray(agentArtifacts.map { it.toJson() }))
        .put(BackupTable.RULE_APPLICATIONS.jsonKey, JSONArray(ruleApplications.map { it.toJson() }))
        .put(BackupTable.BILL_IMAGES.jsonKey, stringMapToJson(billImages))
        .put(BackupTable.WIDGET_LAYOUTS.jsonKey, stringMapToJson(widgetLayouts))
        .put(BackupTable.DEBTS.jsonKey, JSONArray(debts.map { it.toJson() }))
        .put(BackupTable.ASSETS.jsonKey, JSONArray(assets.map { it.toJson() }))
        .put(BackupTable.ASSET_VALUATIONS.jsonKey, JSONArray(assetValuations.map { it.toJson() }))
        .put(
            BackupTable.SAVED_TRANSACTION_FILTERS.jsonKey,
            JSONArray(savedTransactionFilters.map { it.toJson() }),
        )
    root.put(BACKUP_CHECKSUM_KEY, computeBackupChecksum(root))
    return root.toString()
}

// ---------- Deserialization ----------

/**
 * Parses and validates a backup without touching any storage.
 *
 * [currentSchemaVersion] is the running database version (DatabaseModule.DB_VERSION);
 * a file exported from a newer schema is rejected instead of half-restored.
 */
fun parseBackupData(json: String, currentSchemaVersion: Int): BackupParseResult {
    val root = try {
        JSONObject(json)
    } catch (e: Exception) {
        return BackupParseResult.Failure(BackupFailureReason.MALFORMED_JSON, e.message)
    }

    if (root.optString(BACKUP_APP_TAG_KEY) != BACKUP_APP_TAG) {
        return BackupParseResult.Failure(BackupFailureReason.NOT_BUCKWHEAT)
    }

    val legacyVersion = root.optInt(BACKUP_VERSION_KEY, 0)
    val hasFormatVersion = root.has(BACKUP_FORMAT_VERSION_KEY)
    val formatVersion = if (hasFormatVersion) {
        root.optInt(BACKUP_FORMAT_VERSION_KEY, 1).coerceAtLeast(1)
    } else {
        // Legacy container only ever had version 1. A higher value came from an
        // unknown newer writer, so refuse it rather than misreading its rows.
        if (legacyVersion > BACKUP_VERSION) {
            return BackupParseResult.Failure(
                BackupFailureReason.FORMAT_TOO_NEW,
                "version $legacyVersion",
            )
        }
        1
    }
    if (formatVersion > BACKUP_FORMAT_VERSION) {
        return BackupParseResult.Failure(
            BackupFailureReason.FORMAT_TOO_NEW,
            "format $formatVersion > $BACKUP_FORMAT_VERSION",
        )
    }

    val schemaVersion = root.optInt(BACKUP_SCHEMA_VERSION_KEY, 1).coerceAtLeast(1)
    if (schemaVersion > currentSchemaVersion) {
        return BackupParseResult.Failure(
            BackupFailureReason.SCHEMA_TOO_NEW,
            "schema $schemaVersion > $currentSchemaVersion",
        )
    }

    if (!verifyBackupChecksum(root)) {
        return BackupParseResult.Failure(BackupFailureReason.CHECKSUM_MISMATCH)
    }

    // A v2 writer always emits every section. Legacy (v1) files may omit any of them.
    // `rules` and the F10 tables were added after format 2 shipped, so an older v2 file
    // without them parses as "none" instead of failing.
    if (formatVersion >= 2) {
        val missing = BackupTable.entries.firstOrNull {
            it !in OPTIONAL_TABLES && !root.has(it.jsonKey)
        }
        if (missing != null) {
            return BackupParseResult.Failure(BackupFailureReason.MISSING_TABLE, missing.jsonKey)
        }
    }

    val issues = mutableListOf<BackupValidationIssue>()

    fun array(table: BackupTable): JSONArray? = root.optJSONArray(table.jsonKey)

    fun objectSection(table: BackupTable): JSONObject? {
        val value = root.optJSONObject(table.jsonKey)
        if (value == null && root.has(table.jsonKey)) {
            issues += BackupValidationIssue(table, 0, "not an object")
        }
        return value
    }

    val data = BackupData(
        version = if (legacyVersion > 0) legacyVersion else BACKUP_VERSION,
        exportedAt = root.optLong(BACKUP_EXPORTED_AT_KEY),
        transactions = array(BackupTable.TRANSACTIONS)
            ?.decodeRows(BackupTable.TRANSACTIONS, issues) { it.toTransaction() }
            // Tombstones are never restorable: a restore must not resurrect a row the
            // user deleted (and a crafted file must not hide rows either).
            ?.filterNot { it.isDeleted } ?: emptyList(),
        budgetPeriods = array(BackupTable.BUDGET_PERIODS)
            ?.decodeRows(BackupTable.BUDGET_PERIODS, issues) { it.toBudgetPeriod() } ?: emptyList(),
        archivedTransactions = array(BackupTable.ARCHIVED_TRANSACTIONS)
            ?.decodeRows(BackupTable.ARCHIVED_TRANSACTIONS, issues) { it.toArchivedTransaction() }
            ?: emptyList(),
        savedTags = array(BackupTable.SAVED_TAGS)
            ?.decodeRows(BackupTable.SAVED_TAGS, issues) { it.toSavedTag() } ?: emptyList(),
        savedCategories = array(BackupTable.SAVED_CATEGORIES)
            ?.decodeRows(BackupTable.SAVED_CATEGORIES, issues) { it.toSavedCategory() }
            ?: emptyList(),
        merchantRules = array(BackupTable.MERCHANT_RULES)
            ?.decodeRows(BackupTable.MERCHANT_RULES, issues) { it.toMerchantRule() }
            ?: emptyList(),
        categoryKeywordRules = array(BackupTable.CATEGORY_KEYWORD_RULES)
            ?.decodeRows(BackupTable.CATEGORY_KEYWORD_RULES, issues) { it.toCategoryKeywordRule() }
            ?: emptyList(),
        recurringTemplates = array(BackupTable.RECURRING_TEMPLATES)
            ?.decodeRows(BackupTable.RECURRING_TEMPLATES, issues) { it.toRecurringTemplate() }
            ?: emptyList(),
        savingsGoals = array(BackupTable.SAVINGS_GOALS)
            ?.decodeRows(BackupTable.SAVINGS_GOALS, issues) { it.toSavingsGoal() } ?: emptyList(),
        budgetPreferences = objectSection(BackupTable.BUDGET_PREFERENCES)
            ?.let { preferencesFromJson(it) } ?: emptyMap(),
        settingsPreferences = objectSection(BackupTable.SETTINGS_PREFERENCES)
            ?.let { preferencesFromJson(it) } ?: emptyMap(),
        accounts = array(BackupTable.ACCOUNTS)
            ?.decodeRows(BackupTable.ACCOUNTS, issues) { it.toAccount() } ?: emptyList(),
        billDetails = array(BackupTable.BILL_DETAILS)
            ?.decodeRows(BackupTable.BILL_DETAILS, issues) { it.toBillDetail() } ?: emptyList(),
        billItems = array(BackupTable.BILL_ITEMS)
            ?.decodeRows(BackupTable.BILL_ITEMS, issues) { it.toBillItem() } ?: emptyList(),
        rules = array(BackupTable.RULES)
            ?.decodeRows(BackupTable.RULES, issues) { it.toRule() } ?: emptyList(),
        balanceSnapshots = array(BackupTable.BALANCE_SNAPSHOTS)
            ?.decodeRows(BackupTable.BALANCE_SNAPSHOTS, issues) { it.toBalanceSnapshot() }
            ?: emptyList(),
        agentConversations = array(BackupTable.AGENT_CONVERSATIONS)
            ?.decodeRows(BackupTable.AGENT_CONVERSATIONS, issues) { it.toAgentConversation() }
            ?: emptyList(),
        agentMessages = array(BackupTable.AGENT_MESSAGES)
            ?.decodeRows(BackupTable.AGENT_MESSAGES, issues) { it.toAgentMessage() }
            ?: emptyList(),
        agentArtifacts = array(BackupTable.AGENT_ARTIFACTS)
            ?.decodeRows(BackupTable.AGENT_ARTIFACTS, issues) { it.toAgentArtifact() }
            ?: emptyList(),
        ruleApplications = array(BackupTable.RULE_APPLICATIONS)
            ?.decodeRows(BackupTable.RULE_APPLICATIONS, issues) { it.toRuleApplication() }.orEmpty(),
        // Untrusted input: only well-shaped receipt paths survive, values must be
        // strings. Decoded size is capped at restore time (BackupRepository).
        billImages = objectSection(BackupTable.BILL_IMAGES)
            ?.let { stringMapFromJson(it) }
            ?.filterKeys { RECEIPT_IMAGE_PATH.matches(it) } ?: emptyMap(),
        widgetLayouts = objectSection(BackupTable.WIDGET_LAYOUTS)
            ?.let { stringMapFromJson(it) } ?: emptyMap(),
        debts = array(BackupTable.DEBTS)
            ?.decodeRows(BackupTable.DEBTS, issues) { it.toDebt() } ?: emptyList(),
        assets = array(BackupTable.ASSETS)
            ?.decodeRows(BackupTable.ASSETS, issues) { it.toAsset() } ?: emptyList(),
        assetValuations = array(BackupTable.ASSET_VALUATIONS)
            ?.decodeRows(BackupTable.ASSET_VALUATIONS, issues) { it.toAssetValuation() } ?: emptyList(),
        savedTransactionFilters = array(BackupTable.SAVED_TRANSACTION_FILTERS)
            ?.decodeRows(BackupTable.SAVED_TRANSACTION_FILTERS, issues) { it.toSavedTransactionFilter() }
            ?: emptyList(),
    )

    issues += validateBackup(data)
    if (issues.isNotEmpty()) {
        val first = issues.first()
        return BackupParseResult.Failure(
            reason = BackupFailureReason.INVALID_ROW,
            detail = "${first.table.jsonKey}[${first.index}]: ${first.reason}",
            issues = issues,
        )
    }

    val header = BackupHeader(
        formatVersion = formatVersion,
        schemaVersion = schemaVersion,
        appVersion = root.optString(BACKUP_APP_VERSION_KEY),
        exportedAt = data.exportedAt,
        mode = runCatching {
            BackupMode.valueOf(root.optString(BACKUP_MODE_KEY, BackupMode.FULL.name))
        }.getOrDefault(BackupMode.FULL),
        checksum = if (root.has(BACKUP_CHECKSUM_KEY)) {
            root.optString(BACKUP_CHECKSUM_KEY, null)
        } else {
            null
        },
    )

    return BackupParseResult.Success(data = data, header = header, summary = data.toSummary(header))
}

// ---------- Per-row decoding ----------

private inline fun <T> JSONArray.decodeRows(
    table: BackupTable,
    issues: MutableList<BackupValidationIssue>,
    crossinline decode: (JSONObject) -> T,
): List<T> = buildList {
    for (index in 0 until length()) {
        val row = optJSONObject(index)
        if (row == null) {
            issues += BackupValidationIssue(table, index, "not an object")
            continue
        }
        try {
            add(decode(row))
        } catch (e: Exception) {
            issues += BackupValidationIssue(
                table,
                index,
                e.message ?: e.javaClass.simpleName,
            )
        }
    }
}

// ---------- Entity codecs ----------

private fun RuleApplication.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("ruleId", ruleId)
    .put("ruleName", ruleName)
    .put("transactionUid", transactionUid)
    .put("transactionSignature", transactionSignature)
    .put("fieldsModifiedJson", fieldsModifiedJson)
    .put("blocked", blocked)
    .put("appliedAt", appliedAt.time)

private fun JSONObject.toRuleApplication(): RuleApplication = RuleApplication(
    ruleId = getLong("ruleId"),
    ruleName = getString("ruleName"),
    transactionUid = if (isNull("transactionUid")) null else getInt("transactionUid"),
    transactionSignature = getString("transactionSignature"),
    fieldsModifiedJson = getString("fieldsModifiedJson"),
    blocked = getBoolean("blocked"),
    appliedAt = Date(getLong("appliedAt")),
).also { it.id = getLong("id") }

private fun Transaction.toJson(): JSONObject = JSONObject()
    .put("uid", uid)
    .put("type", type.name)
    .put("value", value.toPlainString())
    .put("date", date.time)
    .put("comment", comment)
    .put("category", category ?: JSONObject.NULL)
    .put("accountId", accountId ?: JSONObject.NULL)
    .put("paymentMethod", paymentMethod ?: JSONObject.NULL)
    .put("note", note)
    .put("toAccountId", toAccountId ?: JSONObject.NULL)
    .put("isBudgetMarker", isBudgetMarker)
    // Written for completeness; readers drop tombstone rows (see parseBackupData).
    .put("isDeleted", isDeleted)
    .put("deletedAt", deletedAt?.time ?: JSONObject.NULL)
    .put("categoryLocked", categoryLocked)
    // Nullable: old files omit it and parse as unknown.
    .put("categorySource", categorySource?.name ?: JSONObject.NULL)
    .put("recurringTemplateId", recurringTemplateId ?: JSONObject.NULL)
    .put("moodScore", moodScore ?: JSONObject.NULL)
    .put("moodSource", moodSource?.name ?: JSONObject.NULL)
    .put("status", status?.name ?: JSONObject.NULL)
    .put("debtId", debtId ?: JSONObject.NULL)

private fun JSONObject.toTransaction(): Transaction {
    val transaction = Transaction(
        type = TransactionType.valueOf(optString("type", TransactionType.SPENT.name)),
        value = BigDecimal(optString("value", "0")),
        date = Date(optLong("date")),
        comment = optString("comment"),
        category = if (isNull("category")) null else optString("category", null),
        accountId = if (isNull("accountId")) null else optLong("accountId"),
        paymentMethod = if (isNull("paymentMethod")) null else optString("paymentMethod"),
        note = if (isNull("note")) null else getString("note"),
        toAccountId = if (isNull("toAccountId")) null else optLong("toAccountId"),
        isBudgetMarker = optBoolean("isBudgetMarker"),
        isDeleted = optBoolean("isDeleted"),
        deletedAt = if (isNull("deletedAt")) null else Date(optLong("deletedAt")),
        categoryLocked = optBoolean("categoryLocked"),
        // A legacy file has no provenance: a locked row is the one case we can infer
        // (the lock is only ever set by an explicit user choice).
        categorySource = if (isNull("categorySource")) {
            CategorySource.USER.takeIf { optBoolean("categoryLocked") }
        } else {
            CategorySource.fromStored(optString("categorySource", null))
        },
        recurringTemplateId = if (isNull("recurringTemplateId")) null else optInt("recurringTemplateId"),
        moodScore = if (isNull("moodScore")) null else optInt("moodScore").takeIf { it in 1..5 },
        moodSource = if (isNull("moodSource")) null else com.danilkinkin.buckwheat.data.entities.MoodSource.fromStored(optString("moodSource", null)),
        status = if (isNull("status")) null else runCatching { TransactionStatus.valueOf(optString("status")) }.getOrNull(),
        debtId = if (isNull("debtId")) null else optLong("debtId"),
    )
    transaction.uid = optInt("uid")
    return transaction
}

private fun BudgetPeriod.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("budget", budget.toPlainString())
    .put("startDate", startDate.time)
    .put("finishDate", finishDate.time)
    .put("actualFinishDate", actualFinishDate?.time ?: JSONObject.NULL)
    .put("currencyCode", currencyCode)
    .put("totalSpent", totalSpent.toPlainString())
    .put("isImported", isImported)
    .put("periodType", periodType)
    .put("trackType", trackType)
    .put("budgetType", budgetType)
    .put("accountIds", accountIds)
    .put("paused", paused)

private fun JSONObject.toBudgetPeriod(): BudgetPeriod {
    val period = BudgetPeriod(
        budget = BigDecimal(optString("budget", "0")),
        startDate = Date(optLong("startDate")),
        finishDate = Date(optLong("finishDate")),
        actualFinishDate = if (isNull("actualFinishDate")) null else Date(optLong("actualFinishDate")),
        currencyCode = optString("currencyCode"),
        totalSpent = BigDecimal(optString("totalSpent", "0")),
        isImported = optBoolean("isImported"),
        // Old backups have no scope fields: parse them as the legacy defaults.
        periodType = optString("periodType", "CUSTOM"),
        trackType = optString("trackType", "ALL"),
        budgetType = optString("budgetType", "EXPENSE"),
        accountIds = optString("accountIds", ""),
        paused = optBoolean("paused"),
    )
    period.id = optInt("id")
    return period
}

private fun ArchivedTransaction.toJson(): JSONObject = JSONObject()
    .put("uid", uid)
    .put("periodId", periodId)
    .put("type", type.name)
    .put("value", value.toPlainString())
    .put("date", date.time)
    .put("comment", comment)
    .put("category", category ?: JSONObject.NULL)
    .put("accountId", accountId ?: JSONObject.NULL)
    .put("paymentMethod", paymentMethod ?: JSONObject.NULL)
    .put("note", note)
    .put("toAccountId", toAccountId ?: JSONObject.NULL)
    .put("isBudgetMarker", isBudgetMarker)
    .put("categoryLocked", categoryLocked)
    .put("categorySource", categorySource?.name ?: JSONObject.NULL)
    .put("recurringTemplateId", recurringTemplateId ?: JSONObject.NULL)
    .put("moodScore", moodScore ?: JSONObject.NULL)
    .put("moodSource", moodSource?.name ?: JSONObject.NULL)
    .put("status", status?.name ?: JSONObject.NULL)
    .put("debtId", debtId ?: JSONObject.NULL)

private fun JSONObject.toArchivedTransaction(): ArchivedTransaction {
    val transaction = ArchivedTransaction(
        periodId = optInt("periodId"),
        type = TransactionType.valueOf(optString("type", TransactionType.SPENT.name)),
        value = BigDecimal(optString("value", "0")),
        date = Date(optLong("date")),
        comment = optString("comment"),
        category = if (isNull("category")) null else optString("category", null),
        accountId = if (isNull("accountId")) null else optLong("accountId"),
        paymentMethod = if (isNull("paymentMethod")) null else optString("paymentMethod"),
        note = if (isNull("note")) null else getString("note"),
        toAccountId = if (isNull("toAccountId")) null else optLong("toAccountId"),
        isBudgetMarker = optBoolean("isBudgetMarker"),
        categoryLocked = optBoolean("categoryLocked"),
        // A legacy file has no provenance: a locked row is the one case we can infer
        // (the lock is only ever set by an explicit user choice).
        categorySource = if (isNull("categorySource")) {
            CategorySource.USER.takeIf { optBoolean("categoryLocked") }
        } else {
            CategorySource.fromStored(optString("categorySource", null))
        },
        recurringTemplateId = if (isNull("recurringTemplateId")) null else optInt("recurringTemplateId"),
        moodScore = if (isNull("moodScore")) null else optInt("moodScore").takeIf { it in 1..5 },
        moodSource = if (isNull("moodSource")) null else com.danilkinkin.buckwheat.data.entities.MoodSource.fromStored(optString("moodSource", null)),
        status = if (isNull("status")) null else runCatching { TransactionStatus.valueOf(optString("status")) }.getOrNull(),
        debtId = if (isNull("debtId")) null else optLong("debtId"),
    )
    transaction.uid = optInt("uid")
    return transaction
}

private fun SavedTag.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)

private fun JSONObject.toSavedTag(): SavedTag {
    val tag = SavedTag(name = optString("name"))
    tag.id = optInt("id")
    return tag
}

private fun SavedCategory.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("emoji", emoji)
    .put("seedName", seedName)

private fun JSONObject.toSavedCategory(): SavedCategory {
    val category = SavedCategory(
        name = optString("name"),
        emoji = optString("emoji"),
        seedName = optString("seedName"),
    )
    category.id = optInt("id")
    return category
}

private fun MerchantRule.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("pattern", pattern)
    .put("category", category)
    .put("lockedByUser", lockedByUser)
    .put("source", source)
    .put("hitCount", hitCount)
    .put("createdAt", createdAt)
    .put("updatedAt", updatedAt)

private fun JSONObject.toMerchantRule(): MerchantRule {
    val source = optString("source", MerchantRuleSource.USER.name)
    require(MerchantRuleSource.entries.any { it.name == source }) { "unknown source $source" }
    return MerchantRule(
        pattern = optString("pattern"),
        category = optString("category"),
        lockedByUser = optBoolean("lockedByUser"),
        source = source,
        hitCount = optInt("hitCount"),
        createdAt = optLong("createdAt"),
        updatedAt = optLong("updatedAt"),
    ).also { it.id = optLong("id") }
}

private fun CategoryKeywordRule.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("category", category)
    .put("keyword", keyword)
    .put("kind", kind)
    .put("position", position)
    .put("createdAt", createdAt)

private fun JSONObject.toCategoryKeywordRule(): CategoryKeywordRule {
    val kind = optString("kind", CategoryKeywordKind.INCLUDE.name)
    require(CategoryKeywordKind.entries.any { it.name == kind }) { "unknown kind $kind" }
    return CategoryKeywordRule(
        category = optString("category"),
        keyword = optString("keyword"),
        kind = kind,
        position = optInt("position"),
        createdAt = optLong("createdAt"),
    ).also { it.id = optLong("id") }
}

private fun RecurringTemplate.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("amount", amount.toPlainString())
    .put("comment", comment)
    .put("dayOfMonth", dayOfMonth)
    .put("enabled", enabled)
    // F12 lifecycle fields. Old readers ignore unknown keys; old files omit them and
    // parse back as monthly/active/manual (see below).
    .put("cadence", cadence)
    .put("anchorDate", anchorDate?.time ?: JSONObject.NULL)
    .put("nextPaymentDate", nextPaymentDate?.time ?: JSONObject.NULL)
    .put("lastPaidDate", lastPaidDate?.time ?: JSONObject.NULL)
    .put("state", state.name)
    .put("source", source.name)
    .put("mandateKey", mandateKey ?: JSONObject.NULL)
    .put("category", category ?: JSONObject.NULL)
    .put("endMode", endMode.name)
    .put("endDate", endDate?.time ?: JSONObject.NULL)
    .put("remainingCount", remainingCount ?: JSONObject.NULL)

private fun JSONObject.toRecurringTemplate(): RecurringTemplate = RecurringTemplate(
    amount = BigDecimal(optString("amount", "0")),
    comment = optString("comment"),
    dayOfMonth = optInt("dayOfMonth"),
    enabled = optBoolean("enabled"),
    id = optInt("id"),
    cadence = RecurringCadence.fromKey(optString("cadence", RecurringCadence.Monthly.key)).storageKey,
    anchorDate = if (isNull("anchorDate")) null else Date(optLong("anchorDate")),
    nextPaymentDate = if (isNull("nextPaymentDate")) null else Date(optLong("nextPaymentDate")),
    lastPaidDate = if (isNull("lastPaidDate")) null else Date(optLong("lastPaidDate")),
    state = runCatching { RecurringTemplateState.valueOf(optString("state")) }
        .getOrDefault(RecurringTemplateState.ACTIVE),
    source = runCatching { RecurringTemplateSource.valueOf(optString("source")) }
        .getOrDefault(RecurringTemplateSource.MANUAL),
    mandateKey = if (isNull("mandateKey")) null else optString("mandateKey", null),
    category = if (isNull("category")) null else optString("category", null),
    endMode = runCatching { RecurringEndMode.valueOf(optString("endMode", RecurringEndMode.NEVER.name)) }
        .getOrDefault(RecurringEndMode.NEVER),
    endDate = if (isNull("endDate")) null else Date(optLong("endDate")),
    remainingCount = if (isNull("remainingCount")) null else optInt("remainingCount"),
)

private fun DebtEntity.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("direction", direction.name)
    .put("initialAmount", initialAmount.toPlainString())
    .put("currency", currency)
    .put("openedAt", openedAt.time)
    .put("closedAt", closedAt?.time ?: JSONObject.NULL)
    .put("note", note ?: JSONObject.NULL)

private fun JSONObject.toDebt(): DebtEntity = DebtEntity(
    name = optString("name"),
    direction = DebtDirection.valueOf(optString("direction", DebtDirection.BORROWED.name)),
    initialAmount = optMoney("initialAmount") ?: BigDecimal.ZERO,
    currency = optString("currency"),
    openedAt = Date(optLong("openedAt")),
    closedAt = if (isNull("closedAt")) null else Date(optLong("closedAt")),
    note = if (isNull("note")) null else optString("note", null),
    id = optLong("id"),
)

private fun AssetEntity.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("type", type.name)
    .put("initialValue", initialValue.toPlainString())
    .put("acquiredAt", acquiredAt.time)
    .put("linkedDebtId", linkedDebtId ?: JSONObject.NULL)
    .put("note", note ?: JSONObject.NULL)
    .put("archived", archived)
    .put("createdAt", createdAt.time)

private fun JSONObject.toAsset(): AssetEntity = AssetEntity(
    name = optString("name"),
    type = runCatching { AssetType.valueOf(optString("type", AssetType.OTHER.name)) }
        .getOrDefault(AssetType.OTHER),
    initialValue = optMoney("initialValue") ?: BigDecimal.ZERO,
    acquiredAt = Date(optLong("acquiredAt")),
    linkedDebtId = if (isNull("linkedDebtId")) null else optLong("linkedDebtId"),
    note = if (isNull("note")) null else optString("note", null),
    archived = optBoolean("archived"),
    createdAt = Date(optLong("createdAt")),
    id = optLong("id"),
)

private fun AssetValuationEntity.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("assetId", assetId)
    .put("date", date.time)
    .put("value", value.toPlainString())
    .put("note", note ?: JSONObject.NULL)

private fun JSONObject.toAssetValuation(): AssetValuationEntity = AssetValuationEntity(
    assetId = optLong("assetId"),
    date = Date(optLong("date")),
    value = optMoney("value") ?: BigDecimal.ZERO,
    note = if (isNull("note")) null else optString("note", null),
    id = optLong("id"),
)

private fun SavedTransactionFilter.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("specJson", specJson)
    .put("specVersion", specVersion)
    .put("sortOrder", sortOrder)
    .put("createdAt", createdAt.time)
    .put("updatedAt", updatedAt.time)

private fun JSONObject.toSavedTransactionFilter(): SavedTransactionFilter = SavedTransactionFilter(
    name = optString("name"),
    specJson = optString("specJson", "{}"),
    specVersion = optInt("specVersion", 1),
    sortOrder = optInt("sortOrder", 0),
    createdAt = Date(optLong("createdAt")),
    updatedAt = Date(optLong("updatedAt")),
    id = optLong("id"),
)

private fun SavingsGoal.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("targetAmount", targetAmount.toPlainString())
    .put("currentAmount", currentAmount.toPlainString())
    .put("deadline", deadline?.time ?: JSONObject.NULL)
    .put("createdAt", createdAt.time)
    .put("completed", completed)

private fun JSONObject.toSavingsGoal(): SavingsGoal = SavingsGoal(
    name = optString("name"),
    targetAmount = BigDecimal(optString("targetAmount", "0")),
    currentAmount = BigDecimal(optString("currentAmount", "0")),
    deadline = if (isNull("deadline")) null else Date(optLong("deadline")),
    createdAt = Date(optLong("createdAt")),
    completed = optBoolean("completed"),
    id = optLong("id"),
)

private fun Account.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("type", type.name)
    .put("currencyCode", currencyCode)
    .put("last4Digits", last4Digits)
    .put("bankGroup", bankGroup)
    .put("defaultMethod", defaultMethod)
    .put("debitCards", debitCards)
    .put("initialBalance", initialBalance.toPlainString())
    .put("creditLimit", creditLimit.toPlainString())
    .put("icon", icon)
    .put("color", color)
    .put("isDefault", isDefault)
    .put("archived", archived)
    .put("createdAt", createdAt.time)

private fun JSONObject.toAccount(): Account {
    val account = Account(
        name = optString("name"),
        type = AccountType.valueOf(optString("type", AccountType.OTHER.name)),
        currencyCode = optString("currencyCode"),
        last4Digits = optString("last4Digits"),
        bankGroup = optString("bankGroup"),
        defaultMethod = optString("defaultMethod"),
        debitCards = optString("debitCards"),
        initialBalance = BigDecimal(optString("initialBalance", "0")),
        creditLimit = BigDecimal(optString("creditLimit", "0")),
        icon = optString("icon"),
        color = optInt("color", -1),
        isDefault = optBoolean("isDefault"),
        archived = optBoolean("archived"),
        createdAt = Date(optLong("createdAt")),
    )
    account.id = optLong("id")
    return account
}

private fun BillDetail.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("parentTransactionId", parentTransactionId)
    .put("merchantName", merchantName ?: JSONObject.NULL)
    .put("billDate", billDate.time)
    .put("receiptImagePath", receiptImagePath ?: JSONObject.NULL)
    .put("ocrStatus", ocrStatus)
    .put("verificationStatus", verificationStatus)
    .put("subtotal", subtotal?.toPlainString() ?: JSONObject.NULL)
    .put("taxTotal", taxTotal?.toPlainString() ?: JSONObject.NULL)
    .put("discountTotal", discountTotal?.toPlainString() ?: JSONObject.NULL)
    .put("extractedTotal", extractedTotal?.toPlainString() ?: JSONObject.NULL)
    .put("createdAt", createdAt.time)
    .put("updatedAt", updatedAt.time)

// Strict on purpose: a present but unparseable money field is a corrupt row, not a
// value to silently replace with zero.
private fun JSONObject.optMoney(name: String): BigDecimal? {
    if (!has(name) || isNull(name)) return null
    return optString(name).toBigDecimalOrNull()
        ?: throw IllegalArgumentException("$name is not a valid amount")
}

private fun JSONObject.toBillDetail(): BillDetail {
    val ocrStatus = optString("ocrStatus", BillOcrStatus.MANUAL.name)
    val verificationStatus =
        optString("verificationStatus", BillVerificationStatus.UNVERIFIED.name)
    require(ocrStatus in billOcrStatusNames) { "unknown ocrStatus $ocrStatus" }
    require(verificationStatus in billVerificationStatusNames) {
        "unknown verificationStatus $verificationStatus"
    }
    // A receipt path is a relative name inside filesDir/bills. Backups are untrusted
    // input: anything else ("../databases/buckwheat.db", an absolute path) would later
    // be opened as the receipt and deleted with the bill, so it is dropped here.
    val receiptImagePath = if (isNull("receiptImagePath")) {
        null
    } else {
        optString("receiptImagePath", null)?.takeIf { RECEIPT_IMAGE_PATH.matches(it) }
    }
    return BillDetail(
        id = optLong("id"),
        parentTransactionId = optInt("parentTransactionId"),
        merchantName = if (isNull("merchantName")) null else optString("merchantName", null),
        billDate = Date(optLong("billDate")),
        receiptImagePath = receiptImagePath,
        ocrStatus = ocrStatus,
        verificationStatus = verificationStatus,
        subtotal = optMoney("subtotal"),
        taxTotal = optMoney("taxTotal"),
        discountTotal = optMoney("discountTotal"),
        extractedTotal = optMoney("extractedTotal"),
        createdAt = Date(optLong("createdAt")),
        updatedAt = Date(optLong("updatedAt")),
    )
}

private val billOcrStatusNames = BillOcrStatus.entries.mapTo(HashSet()) { it.name }
private val billVerificationStatusNames = BillVerificationStatus.entries.mapTo(HashSet()) { it.name }

// The only receipt path shape BillImageStore writes: bills/<file>. No separators
// inside the file name, so ".." can never be a path segment.
private val RECEIPT_IMAGE_PATH = Regex("""bills/[A-Za-z0-9._-]+""")

private fun BillItem.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("billDetailId", billDetailId)
    .put("itemName", itemName)
    .put("category", category ?: JSONObject.NULL)
    .put("quantity", quantity.toPlainString())
    .put("unitPrice", unitPrice.toPlainString())
    .put("lineTotal", lineTotal.toPlainString())
    .put("confidenceScore", confidenceScore)
    .put("isEdited", isEdited)
    .put("position", position)
    .put("createdAt", createdAt.time)

private fun JSONObject.toBillItem(): BillItem = BillItem(
    id = optLong("id"),
    billDetailId = optLong("billDetailId"),
    itemName = optString("itemName"),
    category = if (isNull("category")) null else optString("category", null),
    quantity = optMoney("quantity") ?: BigDecimal.ONE,
    unitPrice = optMoney("unitPrice") ?: BigDecimal.ZERO,
    lineTotal = optMoney("lineTotal") ?: BigDecimal.ZERO,
    confidenceScore = optDouble("confidenceScore", 1.0),
    isEdited = optBoolean("isEdited"),
    position = optInt("position"),
    createdAt = Date(optLong("createdAt")),
)

private fun TransactionRule.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("description", description)
    .put("priority", priority)
    .put("isActive", isActive)
    .put("isTemplate", isTemplate)
    .put("conditionsJson", conditionsJson)
    .put("actionsJson", actionsJson)
    .put("createdAt", createdAt.time)
    .put("updatedAt", updatedAt.time)

private fun JSONObject.toRule(): TransactionRule {
    val rule = TransactionRule(
        name = optString("name"),
        description = optString("description"),
        priority = optInt("priority", 100),
        isActive = optBoolean("isActive", true),
        isTemplate = optBoolean("isTemplate"),
        // Empty JSON is a safe no-op: the engine skips rules without conditions/actions.
        conditionsJson = optString("conditionsJson", "[]"),
        actionsJson = optString("actionsJson", "[]"),
        createdAt = Date(optLong("createdAt")),
        updatedAt = Date(optLong("updatedAt")),
    )
    rule.id = optLong("id")
    return rule
}

private fun BalanceSnapshot.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("accountId", accountId)
    .put("balance", balance.toPlainString())
    .put("date", date.time)
    .put("note", note)
    .put("createdAt", createdAt.time)

private fun JSONObject.toBalanceSnapshot(): BalanceSnapshot = BalanceSnapshot(
    accountId = optLong("accountId"),
    balance = optMoney("balance") ?: BigDecimal.ZERO,
    date = Date(optLong("date")),
    note = optString("note"),
    createdAt = Date(optLong("createdAt")),
).also { it.id = optLong("id") }

private fun AgentConversation.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("title", title)
    .put("createdAt", createdAt.time)
    .put("updatedAt", updatedAt.time)
    .put("pinned", pinned)
    .put("archived", archived)
    .put("modelId", modelId ?: JSONObject.NULL)

private fun JSONObject.toAgentConversation(): AgentConversation = AgentConversation(
    id = optLong("id"),
    title = optString("title"),
    createdAt = Date(optLong("createdAt")),
    updatedAt = Date(optLong("updatedAt")),
    pinned = optBoolean("pinned"),
    archived = optBoolean("archived"),
    modelId = if (isNull("modelId")) null else optString("modelId", null),
)

private fun AgentMessage.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("conversationId", conversationId)
    .put("role", role.name)
    .put("content", content)
    .put("createdAt", createdAt.time)
    .put("status", status.name)
    .put("toolTrace", toolTrace ?: JSONObject.NULL)
    .put("tokenCount", tokenCount ?: JSONObject.NULL)

private fun JSONObject.toAgentMessage(): AgentMessage = AgentMessage(
    id = optLong("id"),
    conversationId = optLong("conversationId"),
    role = runCatching { AgentMessageRole.valueOf(optString("role").trim().uppercase()) }
        .getOrDefault(AgentMessageRole.ASSISTANT),
    content = optString("content"),
    createdAt = Date(optLong("createdAt")),
    status = runCatching { AgentMessageStatus.valueOf(optString("status").trim().uppercase()) }
        .getOrDefault(AgentMessageStatus.DONE),
    toolTrace = if (isNull("toolTrace")) null else optString("toolTrace", null),
    tokenCount = if (isNull("tokenCount")) null else optInt("tokenCount"),
)

private fun AgentArtifact.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("messageId", messageId)
    .put("kind", kind.name)
    .put("specJson", specJson)
    .put("createdAt", createdAt.time)

private fun JSONObject.toAgentArtifact(): AgentArtifact = AgentArtifact(
    id = optLong("id"),
    messageId = optLong("messageId"),
    kind = runCatching { AgentArtifactKind.valueOf(optString("kind").trim().uppercase()) }
        .getOrDefault(AgentArtifactKind.CHART),
    specJson = optString("specJson"),
    createdAt = Date(optLong("createdAt")),
)

private fun stringMapToJson(map: Map<String, String>): JSONObject {
    val obj = JSONObject()
    map.forEach { (key, value) -> obj.put(key, value) }
    return obj
}

private fun stringMapFromJson(obj: JSONObject): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    obj.keys().forEach { name ->
        if (!obj.isNull(name)) {
            obj.optString(name, null)?.let { result[name] = it }
        }
    }
    return result
}

// ---------- Preferences codecs ----------

private fun preferencesToJson(prefs: Map<String, BackupValue>): JSONObject {
    val obj = JSONObject()
    prefs.forEach { (name, value) -> obj.put(name, value.toJson()) }
    return obj
}

private fun preferencesFromJson(obj: JSONObject): Map<String, BackupValue> {
    val result = LinkedHashMap<String, BackupValue>()
    obj.keys().forEach { name ->
        obj.optJSONObject(name)?.let { value ->
            BackupValue.fromJson(value)?.let { result[name] = it }
        }
    }
    return result
}

// ---------- Cross-table validation ----------

private fun validateBackup(backup: BackupData): List<BackupValidationIssue> = buildList {
    fun issue(table: BackupTable, index: Int, reason: String) {
        add(BackupValidationIssue(table, index, reason))
    }

    fun checkIds(table: BackupTable, ids: List<Any?>) {
        val seen = HashMap<Any?, Int>()
        ids.forEachIndexed { index, id ->
            val negative = (id is Long && id < 0) || (id is Int && id < 0)
            if (negative) issue(table, index, "negative id $id")
            val first = seen.put(id, index)
            if (first != null) issue(table, index, "duplicate id $id (first at $first)")
        }
    }

    checkIds(BackupTable.ACCOUNTS, backup.accounts.map { it.id })
    checkIds(BackupTable.BUDGET_PERIODS, backup.budgetPeriods.map { it.id })
    checkIds(BackupTable.ARCHIVED_TRANSACTIONS, backup.archivedTransactions.map { it.uid })
    checkIds(BackupTable.TRANSACTIONS, backup.transactions.map { it.uid })
    checkIds(BackupTable.BILL_DETAILS, backup.billDetails.map { it.id })
    checkIds(BackupTable.BILL_ITEMS, backup.billItems.map { it.id })
    checkIds(BackupTable.SAVED_TAGS, backup.savedTags.map { it.id })
    checkIds(BackupTable.SAVED_CATEGORIES, backup.savedCategories.map { it.id })
    checkIds(BackupTable.MERCHANT_RULES, backup.merchantRules.map { it.id })
    checkIds(BackupTable.CATEGORY_KEYWORD_RULES, backup.categoryKeywordRules.map { it.id })
    checkIds(BackupTable.RECURRING_TEMPLATES, backup.recurringTemplates.map { it.id })
    checkIds(BackupTable.SAVINGS_GOALS, backup.savingsGoals.map { it.id })
    checkIds(BackupTable.RULES, backup.rules.map { it.id })
    checkIds(BackupTable.BALANCE_SNAPSHOTS, backup.balanceSnapshots.map { it.id })
    checkIds(BackupTable.AGENT_CONVERSATIONS, backup.agentConversations.map { it.id })
    checkIds(BackupTable.AGENT_MESSAGES, backup.agentMessages.map { it.id })
    checkIds(BackupTable.AGENT_ARTIFACTS, backup.agentArtifacts.map { it.id })
    checkIds(BackupTable.RULE_APPLICATIONS, backup.ruleApplications.map { it.id })

    val accountIds = backup.accounts.mapTo(HashSet<Long>()) { it.id }
    val periodIds = backup.budgetPeriods.mapTo(HashSet<Int>()) { it.id }
    val transactionIds = buildSet {
        backup.transactions.forEach { add(it.uid) }
        backup.archivedTransactions.forEach { add(it.uid) }
    }
    val billIds = backup.billDetails.mapTo(HashSet<Long>()) { it.id }

    backup.transactions.forEachIndexed { index, row ->
        if (row.accountId != null && row.accountId !in accountIds) {
            issue(BackupTable.TRANSACTIONS, index, "unknown accountId ${row.accountId}")
        }
        if (row.toAccountId != null && row.toAccountId !in accountIds) {
            issue(BackupTable.TRANSACTIONS, index, "unknown toAccountId ${row.toAccountId}")
        }
    }
    backup.archivedTransactions.forEachIndexed { index, row ->
        if (row.periodId !in periodIds) {
            issue(BackupTable.ARCHIVED_TRANSACTIONS, index, "unknown periodId ${row.periodId}")
        }
        if (row.accountId != null && row.accountId !in accountIds) {
            issue(BackupTable.ARCHIVED_TRANSACTIONS, index, "unknown accountId ${row.accountId}")
        }
        if (row.toAccountId != null && row.toAccountId !in accountIds) {
            issue(
                BackupTable.ARCHIVED_TRANSACTIONS,
                index,
                "unknown toAccountId ${row.toAccountId}",
            )
        }
    }
    val billParents = HashMap<Int, Int>()
    backup.billDetails.forEachIndexed { index, row ->
        if (row.parentTransactionId !in transactionIds) {
            issue(
                BackupTable.BILL_DETAILS,
                index,
                "unknown parentTransactionId ${row.parentTransactionId}",
            )
        }
        val first = billParents.put(row.parentTransactionId, index)
        if (first != null) {
            issue(
                BackupTable.BILL_DETAILS,
                index,
                "duplicate parentTransactionId ${row.parentTransactionId} (first at $first)",
            )
        }
    }
    backup.billItems.forEachIndexed { index, row ->
        if (row.billDetailId !in billIds) {
            issue(BackupTable.BILL_ITEMS, index, "unknown billDetailId ${row.billDetailId}")
        }
    }

    val tagNames = HashMap<String, Int>()
    backup.savedTags.forEachIndexed { index, row ->
        val first = tagNames.put(row.name, index)
        if (first != null) issue(BackupTable.SAVED_TAGS, index, "duplicate name ${row.name}")
    }
    val categoryNames = HashMap<String, Int>()
    backup.savedCategories.forEachIndexed { index, row ->
        val first = categoryNames.put(row.name, index)
        if (first != null) {
            issue(BackupTable.SAVED_CATEGORIES, index, "duplicate name ${row.name}")
        }
    }

    // pattern is a unique index in the database: a duplicate would abort the restore.
    val merchantPatterns = HashMap<String, Int>()
    backup.merchantRules.forEachIndexed { index, row ->
        val first = merchantPatterns.put(row.pattern, index)
        if (row.pattern.isBlank()) {
            issue(BackupTable.MERCHANT_RULES, index, "blank pattern")
        } else if (first != null) {
            issue(BackupTable.MERCHANT_RULES, index, "duplicate pattern ${row.pattern} (first at $first)")
        }
    }
    backup.categoryKeywordRules.forEachIndexed { index, row ->
        if (row.category.isBlank() || row.keyword.isBlank()) {
            issue(BackupTable.CATEGORY_KEYWORD_RULES, index, "blank category or keyword")
        }
    }

    backup.balanceSnapshots.forEachIndexed { index, row ->
        if (row.accountId !in accountIds) {
            issue(BackupTable.BALANCE_SNAPSHOTS, index, "unknown accountId ${row.accountId}")
        }
    }

    val conversationIds = backup.agentConversations.mapTo(HashSet<Long>()) { it.id }
    backup.agentMessages.forEachIndexed { index, row ->
        if (row.conversationId !in conversationIds) {
            issue(BackupTable.AGENT_MESSAGES, index, "unknown conversationId ${row.conversationId}")
        }
    }
    val messageIds = backup.agentMessages.mapTo(HashSet<Long>()) { it.id }
    backup.agentArtifacts.forEachIndexed { index, row ->
        if (row.messageId !in messageIds) {
            issue(BackupTable.AGENT_ARTIFACTS, index, "unknown messageId ${row.messageId}")
        }
    }

    // Widget layout keys are "KIND:<tileId>" (see WidgetKind.TileOptions storage).
    backup.widgetLayouts.keys.forEachIndexed { index, key ->
        if (!WIDGET_LAYOUT_KEY.matches(key)) {
            issue(BackupTable.WIDGET_LAYOUTS, index, "bad widget layout key $key")
        }
    }
}

private val WIDGET_LAYOUT_KEY = Regex("""[A-Z_]+:\d+""")
