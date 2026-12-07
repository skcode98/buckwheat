package com.danilkinkin.buckwheat.accounts

import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class AccountBalancesTest {

    private fun account(id: Long, initial: String = "0", archived: Boolean = false): Account =
        Account(
            name = "Acc$id",
            type = AccountType.CASH,
            initialBalance = BigDecimal(initial),
            archived = archived,
        ).also { it.id = id }

    private fun tx(
        type: TransactionType,
        value: String,
        accountId: Long? = null,
    ): Transaction = Transaction(
        type = type,
        value = BigDecimal(value),
        date = Date(1_700_000_000_000L),
        accountId = accountId,
    )

    private fun archivedTx(
        type: TransactionType,
        value: String,
        accountId: Long? = null,
    ): ArchivedTransaction = ArchivedTransaction(
        periodId = 1,
        type = type,
        value = BigDecimal(value),
        date = Date(1_700_000_000_000L),
        comment = "",
        accountId = accountId,
    )

    private fun assertAmount(expected: String, actual: BigDecimal?) {
        assertEquals(0, BigDecimal(expected).compareTo(actual ?: BigDecimal.ZERO))
    }

    @Test
    fun balanceIsInitialPlusIncomeMinusSpent() {
        val cash = account(1, "100")
        val bank = account(2, "1000")

        val balances = AccountBalances.calculate(
            accounts = listOf(cash, bank),
            transactions = listOf(
                tx(TransactionType.INCOME, "50", accountId = 1),
                tx(TransactionType.SPENT, "30", accountId = 1),
                tx(TransactionType.SPENT, "200", accountId = 2),
            ),
        )

        assertAmount("120", balances[1])
        assertAmount("800", balances[2])
    }

    @Test
    fun nullAccountIdFallsBackToDefaultAccount() {
        val cash = account(5, "0")
        val bank = account(9, "0")

        val balances = AccountBalances.calculate(
            accounts = listOf(bank, cash),
            transactions = listOf(tx(TransactionType.SPENT, "42")),
        )

        // Default = lowest id (5), regardless of list order.
        assertAmount("-42", balances[5])
        assertAmount("0", balances[9])
    }

    @Test
    fun dailyBudgetMarkersNeverCount() {
        val balances = AccountBalances.calculate(
            accounts = listOf(account(1, "10")),
            transactions = listOf(tx(TransactionType.SET_DAILY_BUDGET, "999")),
        )

        assertAmount("10", balances[1])
    }

    @Test
    fun archivedTransactionsCountTowardLifetimeBalance() {
        val balances = AccountBalances.calculate(
            accounts = listOf(account(1, "100")),
            transactions = emptyList(),
            archivedTransactions = listOf(
                archivedTx(TransactionType.SPENT, "40"),
                archivedTx(TransactionType.INCOME, "10", accountId = 1),
            ),
        )

        assertAmount("70", balances[1])
    }

    @Test
    fun archivedAccountKeepsItsBalance() {
        val balances = AccountBalances.calculate(
            accounts = listOf(account(1, "0"), account(2, "70", archived = true)),
            transactions = listOf(tx(TransactionType.SPENT, "20", accountId = 2)),
        )

        assertAmount("50", balances[2])
    }

    @Test
    fun noAccountsMeansNoBalances() {
        val balances = AccountBalances.calculate(
            accounts = emptyList(),
            transactions = listOf(tx(TransactionType.SPENT, "10")),
        )

        assertTrue(balances.isEmpty())
    }
}
