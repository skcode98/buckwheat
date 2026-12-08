package com.danilkinkin.buckwheat.accounts

import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal

// Pure balance math for multi-account support (Item 2). Lifetime balance per account:
// initial balance + every INCOME − every SPENT across current and archived transactions.
// SET_DAILY_BUDGET rows are budget markers, not money movement, so they never count.
// Transactions with a null accountId belong to the default account — the first account
// by id (seeded "Cash" for installs that predate accounts).
object AccountBalances {

    fun defaultAccountId(accounts: List<Account>): Long? =
        accounts.firstOrNull { it.isDefault && !it.archived }?.id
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

        transactions.forEach { apply(it.type, it.value, it.accountId, it.toAccountId) }
        archivedTransactions.forEach { apply(it.type, it.value, it.accountId, it.toAccountId) }

        return balances
    }
}
