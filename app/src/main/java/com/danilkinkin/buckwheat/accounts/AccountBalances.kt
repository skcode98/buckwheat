package com.danilkinkin.buckwheat.accounts

import com.danilkinkin.buckwheat.data.dao.AccountMoneyTotal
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

        // archiveCurrentPeriod() copies in-period rows into the archived table but
        // leaves the active rows in place (they are period-scope-guarded elsewhere),
        // so an archived row that still has an exact active counterpart is the SAME
        // money movement, not a second one. Skip those copies (multiset match: each
        // active row can absorb one archived copy) or every archived spend/income
        // would be counted twice in lifetime balances.
        fun txKey(
            type: TransactionType,
            value: BigDecimal,
            dateTime: Long,
            comment: String,
            accountId: Long?,
            toAccountId: Long?,
        ) = listOf(type.name, value.stripTrailingZeros().toPlainString(), dateTime, comment, accountId, toAccountId)

        val activeCounts = transactions
            .filter { !it.isBudgetMarker }
            .groupingBy { txKey(it.type, it.value, it.date.time, it.comment, it.accountId, it.toAccountId) }
            .eachCount()
            .toMutableMap()
        archivedTransactions.filter { !it.isBudgetMarker }.forEach { archived ->
            val key = txKey(
                archived.type, archived.value, archived.date.time,
                archived.comment, archived.accountId, archived.toAccountId,
            )
            val remaining = activeCounts[key] ?: 0
            if (remaining > 0) {
                activeCounts[key] = remaining - 1
            } else {
                apply(archived.type, archived.value, archived.accountId, archived.toAccountId)
            }
        }

        return balances
    }

    // Same math as calculate(), but over SQL GROUP BY totals (already budget-marker
    // free) so callers never load full history just to get balances.
    fun calculateFromTotals(
        accounts: List<Account>,
        totals: List<AccountMoneyTotal>,
    ): Map<Long, BigDecimal> {
        if (accounts.isEmpty()) return emptyMap()
        val defaultId = defaultAccountId(accounts) ?: return emptyMap()
        val balances = accounts.associate { it.id to it.initialBalance }.toMutableMap()
        fun add(key: Long, delta: BigDecimal) {
            balances[key] = (balances[key] ?: BigDecimal.ZERO) + delta
        }
        totals.forEach { total ->
            val type = runCatching { TransactionType.valueOf(total.type) }.getOrNull() ?: return@forEach
            when (type) {
                TransactionType.INCOME -> add(total.accountId ?: defaultId, total.total)
                TransactionType.SPENT -> add(total.accountId ?: defaultId, -total.total)
                TransactionType.SET_DAILY_BUDGET -> return@forEach
                TransactionType.TRANSFER -> {
                    add(total.accountId ?: defaultId, -total.total)
                    add(total.toAccountId ?: defaultId, total.total)
                }
            }
        }
        return balances
    }
}
