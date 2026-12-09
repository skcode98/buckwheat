package com.danilkinkin.buckwheat.accounts

import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal

// Pure balance math for multi-account support (Item 2). Lifetime balance per account:
// initial balance + every INCOME − every SPENT across current and archived transactions.
// SET_DAILY_BUDGET rows and synthetic budget-marker rows are not money movement, so
// they never count. Transactions with a null accountId belong to the default account.
// The single default-resolution rule used everywhere: pinned default (non-archived),
// else lowest-id non-archived account, else lowest id overall.
object AccountBalances {

    fun defaultAccountId(accounts: List<Account>): Long? =
        accounts.firstOrNull { it.isDefault && !it.archived }?.id
            ?: accounts.filter { !it.archived }.minByOrNull { it.id }?.id
            ?: accounts.minByOrNull { it.id }?.id

    fun calculate(
        accounts: List<Account>,
        transactions: List<Transaction>,
        archivedTransactions: List<ArchivedTransaction> = emptyList(),
    ): Map<Long, BigDecimal> {
        if (accounts.isEmpty()) return emptyMap()
        val defaultId = defaultAccountId(accounts) ?: return emptyMap()

        val balances = accounts.associate { it.id to it.initialBalance }.toMutableMap()

        fun apply(type: TransactionType, value: BigDecimal, accountId: Long?, toAccountId: Long? = null) {
            fun add(key: Long, delta: BigDecimal) {
                balances[key] = (balances[key] ?: BigDecimal.ZERO) + delta
            }
            when (type) {
                TransactionType.INCOME -> add(accountId ?: defaultId, value)
                TransactionType.SPENT -> add(accountId ?: defaultId, -value)
                TransactionType.SET_DAILY_BUDGET -> return
                // Money leaving one account into another: source decreases, destination
                // increases. Transfers never count as budget spend/income.
                TransactionType.TRANSFER -> {
                    add(accountId ?: defaultId, -value)
                    add(toAccountId ?: defaultId, value)
                }
            }
        }

        transactions.filter { !it.isBudgetMarker }
            .forEach { apply(it.type, it.value, it.accountId, it.toAccountId) }
        archivedTransactions.filter { !it.isBudgetMarker }
            .forEach { apply(it.type, it.value, it.accountId, it.toAccountId) }

        return balances
    }
}
