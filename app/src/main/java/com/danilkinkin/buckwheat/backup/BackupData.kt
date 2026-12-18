package com.danilkinkin.buckwheat.backup

import com.danilkinkin.buckwheat.billbreakdown.data.BillDetail
import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.billbreakdown.data.BillOcrStatus
import com.danilkinkin.buckwheat.billbreakdown.data.BillVerificationStatus
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.SavedCategory
import com.danilkinkin.buckwheat.data.entities.SavedTag
import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.util.Date

const val BACKUP_VERSION = 1

const val BACKUP_APP_TAG = "buckwheat"
const val BACKUP_APP_TAG_KEY = "app"
const val BACKUP_VERSION_KEY = "version"
const val BACKUP_EXPORTED_AT_KEY = "exportedAt"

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
    // no bills, and receipt image bytes are never part of a backup (only the path).
    val billDetails: List<BillDetail> = emptyList(),
    val billItems: List<BillItem> = emptyList(),
)

// ---------- Serialization ----------

fun BackupData.toJsonString(): String {
    val root = JSONObject()
        .put(BACKUP_APP_TAG_KEY, BACKUP_APP_TAG)
        .put(BACKUP_VERSION_KEY, version)
        .put(BACKUP_EXPORTED_AT_KEY, exportedAt)
        .put("transactions", JSONArray(transactions.map { it.toJson() }))
        .put("budgetPeriods", JSONArray(budgetPeriods.map { it.toJson() }))
        .put("archivedTransactions", JSONArray(archivedTransactions.map { it.toJson() }))
        .put("savedTags", JSONArray(savedTags.map { it.toJson() }))
        .put("savedCategories", JSONArray(savedCategories.map { it.toJson() }))
        .put("recurringTemplates", JSONArray(recurringTemplates.map { it.toJson() }))
        .put("savingsGoals", JSONArray(savingsGoals.map { it.toJson() }))
        .put("budgetPreferences", preferencesToJson(budgetPreferences))
        .put("settingsPreferences", preferencesToJson(settingsPreferences))
        .put("accounts", JSONArray(accounts.map { it.toJson() }))
        .put("billDetails", JSONArray(billDetails.map { it.toJson() }))
        .put("billItems", JSONArray(billItems.map { it.toJson() }))
    return root.toString()
}

// ---------- Deserialization ----------

fun parseBackupData(json: String): BackupData? {
    return try {
        val root = JSONObject(json)
        if (root.optString(BACKUP_APP_TAG_KEY) != BACKUP_APP_TAG) return null
        val version = root.optInt(BACKUP_VERSION_KEY)
        if (version != BACKUP_VERSION) return null

        BackupData(
            version = version,
            exportedAt = root.optLong(BACKUP_EXPORTED_AT_KEY),
            transactions = root.optJSONArray("transactions")?.toTransactionList() ?: emptyList(),
            budgetPeriods = root.optJSONArray("budgetPeriods")?.toBudgetPeriodList() ?: emptyList(),
            archivedTransactions = root.optJSONArray("archivedTransactions")
                ?.toArchivedTransactionList() ?: emptyList(),
            savedTags = root.optJSONArray("savedTags")?.toSavedTagList() ?: emptyList(),
            savedCategories = root.optJSONArray("savedCategories")
                ?.toSavedCategoryList() ?: emptyList(),
            recurringTemplates = root.optJSONArray("recurringTemplates")
                ?.toRecurringTemplateList() ?: emptyList(),
            savingsGoals = root.optJSONArray("savingsGoals")?.toSavingsGoalList() ?: emptyList(),
            budgetPreferences = preferencesFromJson(
                root.optJSONObject("budgetPreferences") ?: JSONObject()
            ),
            settingsPreferences = preferencesFromJson(
                root.optJSONObject("settingsPreferences") ?: JSONObject()
            ),
            accounts = root.optJSONArray("accounts")?.toAccountList() ?: emptyList(),
            billDetails = root.optJSONArray("billDetails")?.toBillDetailList() ?: emptyList(),
            billItems = root.optJSONArray("billItems")?.toBillItemList() ?: emptyList(),
        )
    } catch (_: Exception) {
        null
    }
}

// ---------- Entity codecs ----------

private fun Transaction.toJson(): JSONObject = JSONObject()
    .put("uid", uid)
    .put("type", type.name)
    .put("value", value.toPlainString())
    .put("date", date.time)
    .put("comment", comment)
    .put("category", category ?: JSONObject.NULL)
    .put("accountId", accountId ?: JSONObject.NULL)
    .put("toAccountId", toAccountId ?: JSONObject.NULL)
    .put("isBudgetMarker", isBudgetMarker)

private fun JSONObject.toTransaction(): Transaction {
    val transaction = Transaction(
        type = TransactionType.valueOf(optString("type", TransactionType.SPENT.name)),
        value = BigDecimal(optString("value", "0")),
        date = Date(optLong("date")),
        comment = optString("comment"),
        category = if (isNull("category")) null else optString("category", null),
        accountId = if (isNull("accountId")) null else optLong("accountId"),
        toAccountId = if (isNull("toAccountId")) null else optLong("toAccountId"),
        isBudgetMarker = optBoolean("isBudgetMarker"),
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

private fun JSONObject.toBudgetPeriod(): BudgetPeriod {
    val period = BudgetPeriod(
        budget = BigDecimal(optString("budget", "0")),
        startDate = Date(optLong("startDate")),
        finishDate = Date(optLong("finishDate")),
        actualFinishDate = if (isNull("actualFinishDate")) null else Date(optLong("actualFinishDate")),
        currencyCode = optString("currencyCode"),
        totalSpent = BigDecimal(optString("totalSpent", "0")),
        isImported = optBoolean("isImported"),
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
    .put("toAccountId", toAccountId ?: JSONObject.NULL)
    .put("isBudgetMarker", isBudgetMarker)

private fun JSONObject.toArchivedTransaction(): ArchivedTransaction {
    val transaction = ArchivedTransaction(
        periodId = optInt("periodId"),
        type = TransactionType.valueOf(optString("type", TransactionType.SPENT.name)),
        value = BigDecimal(optString("value", "0")),
        date = Date(optLong("date")),
        comment = optString("comment"),
        category = if (isNull("category")) null else optString("category", null),
        accountId = if (isNull("accountId")) null else optLong("accountId"),
        toAccountId = if (isNull("toAccountId")) null else optLong("toAccountId"),
        isBudgetMarker = optBoolean("isBudgetMarker"),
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

private fun JSONObject.toSavedCategory(): SavedCategory {
    val category = SavedCategory(name = optString("name"), emoji = optString("emoji"))
    category.id = optInt("id")
    return category
}

private fun RecurringTemplate.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("amount", amount.toPlainString())
    .put("comment", comment)
    .put("dayOfMonth", dayOfMonth)
    .put("enabled", enabled)

private fun JSONObject.toRecurringTemplate(): RecurringTemplate = RecurringTemplate(
    amount = BigDecimal(optString("amount", "0")),
    comment = optString("comment"),
    dayOfMonth = optInt("dayOfMonth"),
    enabled = optBoolean("enabled"),
    id = optInt("id"),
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
    .put("initialBalance", initialBalance.toPlainString())
    .put("isDefault", isDefault)
    .put("archived", archived)
    .put("createdAt", createdAt.time)

private fun JSONObject.toAccount(): Account {
    val account = Account(
        name = optString("name"),
        type = runCatching { AccountType.valueOf(optString("type")) }
            .getOrDefault(AccountType.OTHER),
        currencyCode = optString("currencyCode"),
        last4Digits = optString("last4Digits"),
        initialBalance = BigDecimal(optString("initialBalance", "0")),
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

private fun JSONObject.optMoney(name: String): BigDecimal? =
    if (isNull(name)) null else optString(name, null)?.toBigDecimalOrNull()

private fun JSONObject.toBillDetail(): BillDetail = BillDetail(
    id = optLong("id"),
    parentTransactionId = optInt("parentTransactionId"),
    merchantName = if (isNull("merchantName")) null else optString("merchantName", null),
    billDate = Date(optLong("billDate")),
    receiptImagePath = if (isNull("receiptImagePath")) null else optString("receiptImagePath", null),
    ocrStatus = optString("ocrStatus", BillOcrStatus.MANUAL.name),
    verificationStatus = optString("verificationStatus", BillVerificationStatus.UNVERIFIED.name),
    subtotal = optMoney("subtotal"),
    taxTotal = optMoney("taxTotal"),
    discountTotal = optMoney("discountTotal"),
    extractedTotal = optMoney("extractedTotal"),
    createdAt = Date(optLong("createdAt")),
    updatedAt = Date(optLong("updatedAt")),
)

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
    quantity = optString("quantity", "1").toBigDecimalOrNull() ?: BigDecimal.ONE,
    unitPrice = optString("unitPrice", "0").toBigDecimalOrNull() ?: BigDecimal.ZERO,
    lineTotal = optString("lineTotal", "0").toBigDecimalOrNull() ?: BigDecimal.ZERO,
    confidenceScore = optDouble("confidenceScore", 1.0),
    isEdited = optBoolean("isEdited"),
    position = optInt("position"),
    createdAt = Date(optLong("createdAt")),
)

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

// ---------- Array helpers ----------

private fun JSONArray.toTransactionList(): List<Transaction> = buildList {
    for (i in 0 until length()) {
        optJSONObject(i)?.let { add(it.toTransaction()) }
    }
}

private fun JSONArray.toBudgetPeriodList(): List<BudgetPeriod> = buildList {
    for (i in 0 until length()) {
        optJSONObject(i)?.let { add(it.toBudgetPeriod()) }
    }
}

private fun JSONArray.toArchivedTransactionList(): List<ArchivedTransaction> = buildList {
    for (i in 0 until length()) {
        optJSONObject(i)?.let { add(it.toArchivedTransaction()) }
    }
}

private fun JSONArray.toSavedTagList(): List<SavedTag> = buildList {
    for (i in 0 until length()) {
        optJSONObject(i)?.let { add(it.toSavedTag()) }
    }
}

private fun JSONArray.toSavedCategoryList(): List<SavedCategory> = buildList {
    for (i in 0 until length()) {
        optJSONObject(i)?.let { add(it.toSavedCategory()) }
    }
}

private fun JSONArray.toRecurringTemplateList(): List<RecurringTemplate> = buildList {
    for (i in 0 until length()) {
        optJSONObject(i)?.let { add(it.toRecurringTemplate()) }
    }
}

private fun JSONArray.toSavingsGoalList(): List<SavingsGoal> = buildList {
    for (i in 0 until length()) {
        optJSONObject(i)?.let { add(it.toSavingsGoal()) }
    }
}

private fun JSONArray.toAccountList(): List<Account> = buildList {
    for (i in 0 until length()) {
        optJSONObject(i)?.let { add(it.toAccount()) }
    }
}

private fun JSONArray.toBillDetailList(): List<BillDetail> = buildList {
    for (i in 0 until length()) {
        optJSONObject(i)?.let { add(it.toBillDetail()) }
    }
}

private fun JSONArray.toBillItemList(): List<BillItem> = buildList {
    for (i in 0 until length()) {
        optJSONObject(i)?.let { add(it.toBillItem()) }
    }
}
