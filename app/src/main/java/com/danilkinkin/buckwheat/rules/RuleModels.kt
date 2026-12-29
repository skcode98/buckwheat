package com.danilkinkin.buckwheat.rules

import com.danilkinkin.buckwheat.data.categories.MerchantCategoryMemory
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.ZoneId
import java.util.Date

// Fields a rule can inspect. Deliberately only what a Buckwheat transaction has:
// no SMS body, bank narration or subcategory (see F9 in FEATURE_INTEGRATION_PLAN.md).
enum class RuleField {
    AMOUNT,
    TYPE,
    CATEGORY,
    MERCHANT,
    COMMENT,
    ACCOUNT,
    DAY_OF_WEEK,
}

// REGEX_MATCHES is intentionally absent: ReDoS risk and user confusion, and
// CONTAINS covers the practical cases.
enum class RuleOperator {
    EQUALS,
    NOT_EQUALS,
    CONTAINS,
    NOT_CONTAINS,
    STARTS_WITH,
    ENDS_WITH,
    LESS_THAN,
    GREATER_THAN,
    LESS_OR_EQUAL,
    GREATER_OR_EQUAL,
    IN,
    NOT_IN,
    IS_EMPTY,
    IS_NOT_EMPTY,
}

enum class RuleActionType {
    SET_CATEGORY,
    APPEND_TAG,
    REMOVE_TAG,
    SET_ACCOUNT,
    BLOCK,
}

data class RuleCondition(
    val field: RuleField,
    val operator: RuleOperator,
    val value: String = "",
)

data class RuleAction(
    val type: RuleActionType,
    val value: String = "",
)

// The mutable view of a transaction a rule is evaluated against. Actions edit
// this copy; the caller writes the final values back into the real transaction.
data class RuleTx(
    val type: TransactionType,
    val value: BigDecimal,
    val date: Date,
    val category: String? = null,
    val comment: String = "",
    val accountId: Long? = null,
    // Provenance of the current category (F13), carried so a rule that does not touch
    // the category keeps the row's existing source.
    val categorySource: CategorySource? = null,
) {
    val merchant: String get() = MerchantCategoryMemory.normalizeMerchant(comment)

    // 1 = Monday ... 7 = Sunday, same numbering as java.time.DayOfWeek.
    val dayOfWeek: Int
        get() = date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().dayOfWeek.value

    fun stringValue(field: RuleField): String = when (field) {
        RuleField.AMOUNT -> value.stripTrailingZeros().toPlainString()
        RuleField.TYPE -> type.name
        RuleField.CATEGORY -> category.orEmpty()
        RuleField.MERCHANT -> merchant
        RuleField.COMMENT -> comment
        RuleField.ACCOUNT -> accountId?.toString().orEmpty()
        RuleField.DAY_OF_WEEK -> dayName(dayOfWeek)
    }

    fun numericValue(field: RuleField): BigDecimal? = when (field) {
        RuleField.AMOUNT -> value
        RuleField.ACCOUNT -> accountId?.let { BigDecimal.valueOf(it) }
        RuleField.DAY_OF_WEEK -> BigDecimal.valueOf(dayOfWeek.toLong())
        else -> stringValue(field).toBigDecimalOrNull()
    }

    // Identity of the row's user-visible content. Transaction uids are regenerated
    // on edit, so the audit stores this signature instead of trusting the uid.
    fun signature(): String =
        "${type.name}|${value.stripTrailingZeros().toPlainString()}|${date.time}|$merchant"

    // Writes the (possibly rule-modified) fields back onto a transaction copy.
    // uid is a body property, so copy() resets it - carry it over explicitly.
    fun applyTo(transaction: Transaction): Transaction = transaction.copy(
        type = type,
        value = value,
        date = date,
        category = category,
        comment = comment,
        accountId = accountId,
        paymentMethod = transaction.paymentMethod.takeIf { accountId == transaction.accountId },
        categorySource = categorySource,
    ).also { it.uid = transaction.uid }

    companion object {
        fun from(transaction: Transaction): RuleTx = RuleTx(
            type = transaction.type,
            value = transaction.value,
            date = transaction.date,
            category = transaction.category,
            comment = transaction.comment,
            accountId = transaction.accountId,
            categorySource = transaction.categorySource,
        )

        fun dayName(dayOfWeek: Int): String = when (dayOfWeek) {
            1 -> "MONDAY"
            2 -> "TUESDAY"
            3 -> "WEDNESDAY"
            4 -> "THURSDAY"
            5 -> "FRIDAY"
            6 -> "SATURDAY"
            else -> "SUNDAY"
        }
    }
}

// Result of running rules over one transaction, returned by the repository so
// callers (editor, imports) can react to a BLOCK without guessing.
data class RuleApplyResult(
    val blockedByRuleName: String? = null,
    val appliedRuleNames: List<String> = emptyList(),
    // true when rules passed but nothing was persisted (missing budget dates/counters,
    // DataStore write failure, or a blocked rollover). Callers must not report SAVE_SUCCESS.
    val saveFailed: Boolean = false,
    // true when the spend was saved but attaching its pending bill/receipt failed;
    // keep the editor/draft open so the user can retry the attachment.
    val attachmentFailed: Boolean = false,
) {
    val blocked: Boolean get() = blockedByRuleName != null

    companion object {
        val None = RuleApplyResult()
    }
}

// One field an action changed, in before/after form for the audit row.
data class RuleFieldChange(
    val field: String,
    val before: String?,
    val after: String?,
)

// org.json codecs for the two TEXT columns on rules and the audit snapshot.
// Unknown fields/operators are skipped on decode: a rule written by a newer
// build must never crash an older one.
object RuleJson {

    fun encodeConditions(conditions: List<RuleCondition>): String {
        val array = JSONArray()
        conditions.forEach { condition ->
            array.put(
                JSONObject()
                    .put("field", condition.field.name)
                    .put("operator", condition.operator.name)
                    .put("value", condition.value),
            )
        }
        return array.toString()
    }

    fun decodeConditions(json: String?): List<RuleCondition> {
        if (json.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val row = array.optJSONObject(index) ?: continue
                val field = RuleField.entries.firstOrNull { it.name == row.optString("field") }
                    ?: continue
                val operator = RuleOperator.entries.firstOrNull { it.name == row.optString("operator") }
                    ?: continue
                add(RuleCondition(field, operator, row.optString("value", "")))
            }
        }
    }

    fun encodeActions(actions: List<RuleAction>): String {
        val array = JSONArray()
        actions.forEach { action ->
            array.put(
                JSONObject()
                    .put("type", action.type.name)
                    .put("value", action.value),
            )
        }
        return array.toString()
    }

    fun decodeActions(json: String?): List<RuleAction> {
        if (json.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val row = array.optJSONObject(index) ?: continue
                val type = RuleActionType.entries.firstOrNull { it.name == row.optString("type") }
                    ?: continue
                add(RuleAction(type, row.optString("value", "")))
            }
        }
    }

    fun encodeChanges(changes: List<RuleFieldChange>): String {
        val array = JSONArray()
        changes.forEach { change ->
            array.put(
                JSONObject()
                    .put("field", change.field)
                    .put("before", change.before ?: JSONObject.NULL)
                    .put("after", change.after ?: JSONObject.NULL),
            )
        }
        return array.toString()
    }

    fun decodeChanges(json: String?): List<RuleFieldChange> {
        if (json.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val row = array.optJSONObject(index) ?: continue
                val field = row.optString("field").takeIf { it.isNotBlank() } ?: continue
                add(
                    RuleFieldChange(
                        field = field,
                        before = if (row.isNull("before")) null else row.optString("before", null),
                        after = if (row.isNull("after")) null else row.optString("after", null),
                    ),
                )
            }
        }
    }
}

// ---------- Condition matching ----------

fun RuleCondition.matches(tx: RuleTx): Boolean {
    val actual = tx.stringValue(field)
    val expected = value.trim()
    return when (operator) {
        RuleOperator.EQUALS -> actual.equalsValue(expected)
        RuleOperator.NOT_EQUALS -> !actual.equalsValue(expected)
        RuleOperator.CONTAINS -> actual.contains(expected, ignoreCase = true)
        RuleOperator.NOT_CONTAINS -> !actual.contains(expected, ignoreCase = true)
        RuleOperator.STARTS_WITH -> actual.startsWith(expected, ignoreCase = true)
        RuleOperator.ENDS_WITH -> actual.endsWith(expected, ignoreCase = true)
        RuleOperator.LESS_THAN -> compareNumbers(tx, field, expected) { it < 0 }
        RuleOperator.GREATER_THAN -> compareNumbers(tx, field, expected) { it > 0 }
        RuleOperator.LESS_OR_EQUAL -> compareNumbers(tx, field, expected) { it <= 0 }
        RuleOperator.GREATER_OR_EQUAL -> compareNumbers(tx, field, expected) { it >= 0 }
        RuleOperator.IN -> expected.split(",").any { actual.equalsValue(it.trim()) }
        RuleOperator.NOT_IN -> expected.split(",").none { actual.equalsValue(it.trim()) }
        RuleOperator.IS_EMPTY -> actual.isBlank()
        RuleOperator.IS_NOT_EMPTY -> actual.isNotBlank()
    }
}

private fun String.equalsValue(expected: String): Boolean {
    if (equals(expected, ignoreCase = true)) return true
    val left = toBigDecimalOrNull() ?: return false
    val right = expected.toBigDecimalOrNull() ?: return false
    return left.compareTo(right) == 0
}

private inline fun compareNumbers(
    tx: RuleTx,
    field: RuleField,
    expected: String,
    predicate: (Int) -> Boolean,
): Boolean {
    val left = tx.numericValue(field) ?: return false
    val right = expected.toBigDecimalOrNull() ?: return false
    return predicate(left.compareTo(right))
}

// ---------- Action helpers ----------

// Comment is the tag store in Buckwheat: tags are whitespace-separated tokens.
fun appendTag(comment: String, tag: String): String {
    val trimmed = tag.trim()
    if (trimmed.isEmpty()) return comment
    val tokens = comment.split(WHITESPACE).filter { it.isNotBlank() }
    if (tokens.any { it.equals(trimmed, ignoreCase = true) }) return comment
    return (tokens + trimmed).joinToString(" ")
}

fun removeTag(comment: String, tag: String): String {
    val trimmed = tag.trim()
    if (trimmed.isEmpty()) return comment
    return comment.split(WHITESPACE)
        .filter { it.isNotBlank() && !it.equals(trimmed, ignoreCase = true) }
        .joinToString(" ")
}

private val WHITESPACE = Regex("\\s+")

// Money display rounding used by the editor and by rule snapshots.
fun BigDecimal.moneyScale(): BigDecimal = setScale(2, RoundingMode.HALF_EVEN)
