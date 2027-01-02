package com.danilkinkin.buckwheat.backup

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

// Container format written by this build. The legacy "version" key stays at
// BACKUP_VERSION (1) so an older build can still read a new file; "formatVersion" is
// the authoritative shape marker for this build. Legacy files without a header are
// treated as format 1 and schema 1 (permissive).
const val BACKUP_FORMAT_VERSION = 2

const val BACKUP_FORMAT_VERSION_KEY = "formatVersion"
const val BACKUP_SCHEMA_VERSION_KEY = "schemaVersion"
const val BACKUP_APP_VERSION_KEY = "appVersion"
const val BACKUP_CHECKSUM_KEY = "checksum"
const val BACKUP_MODE_KEY = "mode"
const val BACKUP_CHECKSUM_PREFIX = "sha256:"

// FULL keeps every field. MASKED keeps amounts/dates/types but hides free text and
// device-local paths. ANONYMOUS also replaces the names that identify the user's
// accounts/categories/tags with placeholders. Neither mode pretends to be k-anonymous.
enum class BackupMode {
    FULL,
    MASKED,
    ANONYMOUS,
    ;

    companion object {
        // Today's export dialog starts in FULL; the stored default only overrides it.
        val DEFAULT = FULL

        /**
         * Tolerant read of the stored preference: a missing, blank, unknown or legacy
         * value falls back to [DEFAULT] instead of failing.
         */
        fun parse(raw: String?): BackupMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: DEFAULT
    }
}

enum class RestoreMode { REPLACE, MERGE, SELECTIVE }

// One addressable backup section. jsonKey matches the top-level array/object name.
// dependencies are auto-included in a selective restore so the merge remapping can
// always resolve foreign ids.
enum class BackupTable(
    val jsonKey: String,
    val dependencies: Set<BackupTable> = emptySet(),
) {
    ACCOUNTS("accounts"),
    BUDGET_PERIODS("budgetPeriods"),
    ARCHIVED_TRANSACTIONS("archivedTransactions", setOf(BUDGET_PERIODS, ACCOUNTS)),
    TRANSACTIONS("transactions", setOf(ACCOUNTS)),
    BILL_DETAILS("billDetails", setOf(TRANSACTIONS, ARCHIVED_TRANSACTIONS)),
    BILL_ITEMS("billItems", setOf(BILL_DETAILS)),
    SAVED_TAGS("savedTags"),
    SAVED_CATEGORIES("savedCategories"),
    // Added after format 2 shipped (F10): older format-2 files legitimately lack them.
    MERCHANT_RULES("merchantRules"),
    CATEGORY_KEYWORD_RULES("categoryKeywordRules"),
    RECURRING_TEMPLATES("recurringTemplates"),
    SAVINGS_GOALS("savingsGoals"),
    // Added after format 2 shipped: a format-2 file written by an older build
    // legitimately has no "rules" section, so the MISSING_TABLE check treats it
    // as optional (see parseBackupData).
    RULES("rules"),
    BUDGET_PREFERENCES("budgetPreferences"),
    SETTINGS_PREFERENCES("settingsPreferences"),
    // Added after format 2 shipped (everything-is-backed-up slice): balance
    // checkpoints, AI chat rows, receipt image bytes and widget layouts. Optional
    // for older v2 files (see OPTIONAL_TABLES in BackupData).
    BALANCE_SNAPSHOTS("balanceSnapshots", setOf(ACCOUNTS)),
    AGENT_CONVERSATIONS("agentConversations"),
    AGENT_MESSAGES("agentMessages", setOf(AGENT_CONVERSATIONS)),
    AGENT_ARTIFACTS("agentArtifacts", setOf(AGENT_MESSAGES)),
    RULE_APPLICATIONS("ruleApplications", setOf(RULES, TRANSACTIONS)),
    BILL_IMAGES("billImages", setOf(BILL_DETAILS)),
    WIDGET_LAYOUTS("widgetLayouts"),
    // Added in schema 38 (borrow plan P2/P3): optional so older v2 backups still parse.
    DEBTS("debts"),
    ASSETS("assets", setOf(DEBTS)),
    ASSET_VALUATIONS("assetValuations", setOf(ASSETS)),
    SAVED_TRANSACTION_FILTERS("savedTransactionFilters"),
    ;

    companion object {
        fun fromJsonKey(key: String): BackupTable? =
            BackupTable.entries.firstOrNull { it.jsonKey == key }
    }
}

// Closes a selection over its dependencies (transitively).
fun Set<BackupTable>.withDependencies(): Set<BackupTable> {
    val result = toMutableSet()
    var changed = true
    while (changed) {
        changed = false
        for (table in result.toList()) {
            for (dependency in table.dependencies) {
                if (result.add(dependency)) changed = true
            }
        }
    }
    return result
}

data class BackupHeader(
    val formatVersion: Int,
    val schemaVersion: Int,
    val appVersion: String,
    val exportedAt: Long,
    val mode: BackupMode,
    val checksum: String?,
)

// Built while parsing so the UI can show what is inside before anything is written.
data class BackupSummary(
    val tableCounts: Map<BackupTable, Int>,
    val accountNames: List<String>,
    val firstTransactionAt: Long?,
    val lastTransactionAt: Long?,
    val firstPeriodStart: Long?,
    val lastPeriodFinish: Long?,
    val exportedAt: Long,
    val formatVersion: Int,
    val schemaVersion: Int,
    val mode: BackupMode,
)

enum class BackupFailureReason {
    NOT_BUCKWHEAT,
    FORMAT_TOO_NEW,
    SCHEMA_TOO_NEW,
    CHECKSUM_MISMATCH,
    MALFORMED_JSON,
    MISSING_TABLE,
    INVALID_ROW,
}

data class BackupValidationIssue(
    val table: BackupTable,
    val index: Int,
    val reason: String,
)

sealed interface BackupParseResult {
    data class Success(
        val data: BackupData,
        val header: BackupHeader,
        val summary: BackupSummary,
    ) : BackupParseResult

    data class Failure(
        val reason: BackupFailureReason,
        val detail: String? = null,
        val issues: List<BackupValidationIssue> = emptyList(),
    ) : BackupParseResult
}

enum class RestoreFailureReason {
    NOT_BUCKWHEAT,
    FORMAT_TOO_NEW,
    SCHEMA_TOO_NEW,
    CHECKSUM_MISMATCH,
    MALFORMED_JSON,
    MISSING_TABLE,
    INVALID_ROW,
    PREFERENCES_FAILED,
    DATABASE_FAILED,
}

sealed interface RestoreResult {
    data class Success(
        val mode: RestoreMode,
        val restored: Map<BackupTable, Int>,
    ) : RestoreResult

    // Restore completed, but some rows were already present locally and were kept.
    data class Partial(
        val mode: RestoreMode,
        val restored: Map<BackupTable, Int>,
        val skipped: Map<BackupTable, Int>,
    ) : RestoreResult

    data class Failure(
        val reason: RestoreFailureReason,
        val detail: String? = null,
    ) : RestoreResult
}

fun BackupParseResult.Failure.toRestoreFailure(): RestoreResult.Failure = RestoreResult.Failure(
    reason = when (reason) {
        BackupFailureReason.NOT_BUCKWHEAT -> RestoreFailureReason.NOT_BUCKWHEAT
        BackupFailureReason.FORMAT_TOO_NEW -> RestoreFailureReason.FORMAT_TOO_NEW
        BackupFailureReason.SCHEMA_TOO_NEW -> RestoreFailureReason.SCHEMA_TOO_NEW
        BackupFailureReason.CHECKSUM_MISMATCH -> RestoreFailureReason.CHECKSUM_MISMATCH
        BackupFailureReason.MALFORMED_JSON -> RestoreFailureReason.MALFORMED_JSON
        BackupFailureReason.MISSING_TABLE -> RestoreFailureReason.MISSING_TABLE
        BackupFailureReason.INVALID_ROW -> RestoreFailureReason.INVALID_ROW
    },
    detail = detail,
)

// ---------- Canonical JSON + checksum ----------

// Stable text form: object keys sorted, arrays in order, no whitespace. Numbers go
// through org.json's own number formatting, so a value survives a JSON text round-trip
// (e.g. Long 5 and Integer 5 both canonicalize to "5").
fun canonicalJson(value: Any?): String = when (value) {
    null, JSONObject.NULL -> "null"
    is JSONObject -> {
        val keys = value.keys()
        buildList { while (keys.hasNext()) add(keys.next()) }
            .sorted()
            .joinToString(separator = ",", prefix = "{", postfix = "}") { key ->
                JSONObject.quote(key) + ":" + canonicalJson(value.opt(key))
            }
    }
    is JSONArray -> (0 until value.length()).joinToString(separator = ",", prefix = "[", postfix = "]") { index ->
        canonicalJson(value.opt(index))
    }
    is String -> JSONObject.quote(value)
    is Boolean -> value.toString()
    is Number -> JSONObject.numberToString(value)
    else -> JSONObject.quote(value.toString())
}

fun sha256Hex(text: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    return buildString(digest.size * 2) {
        digest.forEach { byte ->
            val value = byte.toInt() and 0xff
            append(HEX_DIGITS[value ushr 4])
            append(HEX_DIGITS[value and 0x0f])
        }
    }
}

private const val HEX_DIGITS = "0123456789abcdef"

// Checksum covers every key except the checksum itself.
fun computeBackupChecksum(root: JSONObject): String {
    val payload = JSONObject(root.toString())
    payload.remove(BACKUP_CHECKSUM_KEY)
    return BACKUP_CHECKSUM_PREFIX + sha256Hex(canonicalJson(payload))
}

// A missing checksum is a legacy file, not a failure. A present but malformed one fails.
fun verifyBackupChecksum(root: JSONObject): Boolean {
    if (!root.has(BACKUP_CHECKSUM_KEY)) return true
    val stored = root.optString(BACKUP_CHECKSUM_KEY, "")
    if (stored.isEmpty()) return false
    return stored.equals(computeBackupChecksum(root), ignoreCase = true)
}

// ---------- Summary ----------

fun BackupData.toSummary(header: BackupHeader): BackupSummary {
    val transactionDates = (transactions.map { it.date.time } + archivedTransactions.map { it.date.time })
    return BackupSummary(
        tableCounts = linkedMapOf(
            BackupTable.ACCOUNTS to accounts.size,
            BackupTable.BUDGET_PERIODS to budgetPeriods.size,
            BackupTable.ARCHIVED_TRANSACTIONS to archivedTransactions.size,
            BackupTable.TRANSACTIONS to transactions.size,
            BackupTable.BILL_DETAILS to billDetails.size,
            BackupTable.BILL_ITEMS to billItems.size,
            BackupTable.SAVED_TAGS to savedTags.size,
            BackupTable.SAVED_CATEGORIES to savedCategories.size,
            BackupTable.MERCHANT_RULES to merchantRules.size,
            BackupTable.CATEGORY_KEYWORD_RULES to categoryKeywordRules.size,
            BackupTable.RECURRING_TEMPLATES to recurringTemplates.size,
            BackupTable.SAVINGS_GOALS to savingsGoals.size,
            BackupTable.RULES to rules.size,
            BackupTable.BUDGET_PREFERENCES to budgetPreferences.size,
            BackupTable.SETTINGS_PREFERENCES to settingsPreferences.size,
            BackupTable.BALANCE_SNAPSHOTS to balanceSnapshots.size,
            BackupTable.AGENT_CONVERSATIONS to agentConversations.size,
            BackupTable.AGENT_MESSAGES to agentMessages.size,
            BackupTable.AGENT_ARTIFACTS to agentArtifacts.size,
            BackupTable.RULE_APPLICATIONS to ruleApplications.size,
            BackupTable.BILL_IMAGES to billImages.size,
            BackupTable.WIDGET_LAYOUTS to widgetLayouts.size,
        ),
        accountNames = accounts.map { it.name },
        firstTransactionAt = transactionDates.minOrNull(),
        lastTransactionAt = transactionDates.maxOrNull(),
        firstPeriodStart = budgetPeriods.minOfOrNull { it.startDate.time },
        lastPeriodFinish = budgetPeriods.maxOfOrNull { it.finishDate.time },
        exportedAt = header.exportedAt,
        formatVersion = header.formatVersion,
        schemaVersion = header.schemaVersion,
        mode = header.mode,
    )
}
