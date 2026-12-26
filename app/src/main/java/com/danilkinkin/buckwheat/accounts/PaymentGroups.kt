package com.danilkinkin.buckwheat.accounts

import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal

enum class PaymentMethod(val label: Int) {
    UPI(R.string.method_upi), CREDIT(R.string.method_credit), DEBIT(R.string.method_debit),
    DIRECT(R.string.method_direct), RUPAY_UPI(R.string.method_rupay),
    CASH(R.string.account_type_cash), LITE(R.string.method_lite), WALLET(R.string.account_type_wallet),
    UNSPECIFIED(R.string.method_unspecified);

    companion object {
        fun from(key: String?) = entries.find { it.name == key?.substringBefore(':') } ?: UNSPECIFIED
    }
}

// A debit card is a route into a bank account, never another balance. Snapshot
// its nickname on the payment so a renamed or retired card retains its history.
fun Account.methodChoices(): List<String> = when (type) {
    AccountType.BANK -> buildList {
        add("UPI")
        val cards = debitCards.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cards.isEmpty()) add("DEBIT") else cards.forEach { add("DEBIT:$it") }
        add("DIRECT")
    }
    AccountType.CARD -> listOf("CREDIT", "RUPAY_UPI")
    AccountType.CASH -> listOf("CASH")
    AccountType.WALLET -> listOf(if (defaultMethod == "LITE") "LITE" else "WALLET")
    AccountType.OTHER -> emptyList()
}

fun Account.preferredMethod(): String? {
    val choices = methodChoices()
    return defaultMethod.takeIf { it in choices } ?: choices.firstOrNull()
}

// No filter means all payments. An empty route targets legacy, unassigned rows.
internal fun matchesPaymentRoute(filter: String?, route: String?) =
    filter == null || filter == route.orEmpty()

internal data class PaymentLine(val account: Account, val key: String?, val amount: BigDecimal) {
    val method = when (val route = PaymentMethod.from(key)) {
        PaymentMethod.RUPAY_UPI -> PaymentMethod.CREDIT
        else -> route
    }
}

internal data class PaymentGroup(val name: String, val currency: String, val lines: List<PaymentLine>) {
    val total = lines.sumOf { it.amount }
}

internal fun paymentGroups(
    accounts: List<Account>, rows: List<Transaction>, defaultId: Long?, currency: String,
): List<PaymentGroup> {
    val amounts = rows.asSequence()
        .filter { it.type == TransactionType.SPENT && !it.isBudgetMarker && !it.isDeleted }
        .groupingBy { (it.accountId ?: defaultId) to it.paymentMethod }
        .fold(BigDecimal.ZERO) { sum, row -> sum + row.value }
    val lines = accounts.flatMap { account ->
        val used = amounts.filterKeys { it.first == account.id }
        val keys = if (account.archived) emptyList() else account.methodChoices().ifEmpty { listOf(null) }
        (keys + used.keys.map { it.second }).distinct().map { key ->
            PaymentLine(account, key, used[account.id to key] ?: BigDecimal.ZERO)
        }
    }
    fun Account.groupName() = bankGroup.trim().ifEmpty { name.trim() }
    return lines.groupBy {
        val a = it.account
        val group = when (a.type) {
            AccountType.CARD, AccountType.BANK -> "bank:${a.groupName().lowercase()}"
            else -> "account:${a.id}"
        }
        group to a.currencyCode.ifBlank { currency }.uppercase()
    }.map { (key, items) -> PaymentGroup(items.first().account.groupName(), key.second, items) }
}
