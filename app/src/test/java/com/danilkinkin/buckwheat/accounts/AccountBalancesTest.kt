package com.danilkinkin.buckwheat.accounts

import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.dao.AccountMoneyTotal
import com.danilkinkin.buckwheat.data.entities.BalanceSnapshot
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class AccountBalancesTest {
    @Test
    fun deletedMovementsDoNotChangeEitherBalance() {
        val accounts = listOf(account(1, "20"), account(2, "10"))
        val deleted = listOf(
            tx(TransactionType.SPENT, "3", 1),
            tx(TransactionType.INCOME, "6", 2),
            tx(TransactionType.TRANSFER, "4", 1, 2),
        ).map { it.copy(isDeleted = true) }
        assertEquals(mapOf(1L to BigDecimal("20"), 2L to BigDecimal("10")),
            AccountBalances.calculate(accounts, deleted))
    }

    @Test
    fun transfersRequireLiveDistinctAccountsAndMatchingUnits() {
        val usd = account(1, currency = "USD")
        fun allowed(target: Account?) = AccountBalances.canTransfer(usd, target, "USD")
        assertTrue(allowed(account(2)))
        assertTrue(allowed(account(2, currency = "usd")))
        assertTrue(allowed(account(2, currency = "$")))
        assertFalse(allowed(account(2, currency = "CAD")))
        assertFalse(allowed(account(2, archived = true)))
        assertFalse(allowed(usd))
        assertFalse(allowed(null))
        assertFalse(AccountBalances.canTransfer(usd, account(2), "INR"))
    }

    @Test
    fun transferValueMustBePositiveAndRepresentableInCents() {
        assertEquals(BigDecimal("1.20"), AccountBalances.transferValue(BigDecimal("1.200")))
        listOf("0", "-1", "0.001", "1.235").forEach {
            assertNull(AccountBalances.transferValue(BigDecimal(it)))
        }
    }

    private fun account(
        id: Long,
        initial: String = "0",
        archived: Boolean = false,
        isDefault: Boolean = false,
        type: AccountType = AccountType.CASH,
        currency: String = "",
        creditLimit: String = "0",
    ): Account =
        Account(
            name = "Acc$id",
            type = type,
            currencyCode = currency,
            initialBalance = BigDecimal(initial),
            creditLimit = BigDecimal(creditLimit),
            archived = archived,
            isDefault = isDefault,
        ).also { it.id = id }

    private fun tx(
        type: TransactionType,
        value: String,
        accountId: Long? = null,
        toAccountId: Long? = null,
        isBudgetMarker: Boolean = false,
        date: Date = Date(1_700_000_000_000L),
    ): Transaction = Transaction(
        type = type,
        value = BigDecimal(value),
        date = date,
        accountId = accountId,
        toAccountId = toAccountId,
        isBudgetMarker = isBudgetMarker,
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

    private fun snapshot(
        accountId: Long,
        balance: String,
        date: Date = Date(1_700_000_000_000L),
        id: Long = 0,
    ): BalanceSnapshot = BalanceSnapshot(
        accountId = accountId,
        balance = BigDecimal(balance),
        date = date,
    ).also { it.id = id }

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
    fun budgetMarkerIncomeIsNotRealMoney() {
        // The synthetic budget-marker INCOME row must never inflate a balance.
        val balances = AccountBalances.calculate(
            accounts = listOf(account(1, "100")),
            transactions = listOf(
                tx(TransactionType.INCOME, "50000", isBudgetMarker = true),
                tx(TransactionType.INCOME, "1000", accountId = 1),
            ),
        )

        assertAmount("1100", balances[1])
    }

    @Test
    fun pinnedDefaultReceivesNullAccountRows() {
        val cash = account(5, "0")
        val bank = account(9, "0", isDefault = true)

        val balances = AccountBalances.calculate(
            accounts = listOf(cash, bank),
            transactions = listOf(
                tx(TransactionType.SPENT, "42"),
                tx(TransactionType.INCOME, "100"),
            ),
        )

        // Pinned default (9), not the lowest id (5).
        assertAmount("58", balances[9])
        assertAmount("0", balances[5])
        assertEquals(9L, AccountBalances.defaultAccountId(listOf(cash, bank)))
    }

    @Test
    fun archivedPinnedDefaultFallsBackToLowestId() {
        val cash = account(5, "0")
        val bank = account(9, "0", archived = true, isDefault = true)

        assertEquals(5L, AccountBalances.defaultAccountId(listOf(cash, bank)))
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

    @Test
    fun transferMovesMoneyBetweenAccounts() {
        val balances = AccountBalances.calculate(
            accounts = listOf(account(1, "1000"), account(2, "100")),
            transactions = listOf(
                tx(TransactionType.TRANSFER, "250", accountId = 1, toAccountId = 2),
            ),
        )

        assertAmount("750", balances[1])
        assertAmount("350", balances[2])
    }

    @Test
    fun transferDoesNotCountAsSpendOrIncome() {
        // A transfer between accounts must be balance-neutral overall and must not
        // touch the other account's spend/income-derived balance beyond the move.
        val balances = AccountBalances.calculate(
            accounts = listOf(account(1, "0"), account(2, "0")),
            transactions = listOf(
                tx(TransactionType.TRANSFER, "100", accountId = 1, toAccountId = 2),
                tx(TransactionType.TRANSFER, "100", accountId = 2, toAccountId = 1),
            ),
        )

        assertAmount("0", balances[1])
        assertAmount("0", balances[2])
    }

    @Test
    fun archivedCopyOfActiveRowIsNotDoubleCounted() {
        // archiveCurrentPeriod() copies active rows into the archived table without
        // deleting the active originals, so the same movement appears in both lists.
        val balances = AccountBalances.calculate(
            accounts = listOf(account(1, "100")),
            transactions = listOf(tx(TransactionType.SPENT, "30", accountId = 1)),
            archivedTransactions = listOf(
                archivedTx(TransactionType.SPENT, "30", accountId = 1), // archived copy of active row
                archivedTx(TransactionType.SPENT, "10", accountId = 1), // genuinely archived-only row
            ),
        )

        assertAmount("60", balances[1])
    }

    @Test
    fun calculateFromTotalsMatchesCalculate() {
        val accounts = listOf(account(1, "100"), account(2, "1000", isDefault = true))
        val txns = listOf(
            tx(TransactionType.INCOME, "50", accountId = 1),
            tx(TransactionType.SPENT, "30", accountId = 1),
            tx(TransactionType.SPENT, "20"), // null account -> default (2)
            tx(TransactionType.TRANSFER, "200", accountId = 2, toAccountId = 1),
            tx(TransactionType.INCOME, "999", isBudgetMarker = true), // excluded in real SQL totals
        )
        val archived = listOf(
            archivedTx(TransactionType.SPENT, "10", accountId = 2),
        )
        val expected = AccountBalances.calculate(accounts, txns, archived)

        // SQL GROUP BY totals mirror (budget-marker rows excluded by WHERE budget_marker=0).
        fun <T> totalsOf(list: List<T>, key: (T) -> Triple<Long?, Long?, TransactionType>, value: (T) -> BigDecimal): List<AccountMoneyTotal> =
            list.groupBy { key(it) }
                .map { (k, group) ->
                    AccountMoneyTotal(
                        accountId = k.first,
                        toAccountId = k.second,
                        type = k.third.name,
                        total = group.fold(BigDecimal.ZERO) { acc, it -> acc + value(it) },
                    )
                }

        val totals = totalsOf(
            txns.filter { !it.isBudgetMarker },
            { (it as Transaction).let { t -> Triple(t.accountId, t.toAccountId, t.type) } },
            { (it as Transaction).value },
        ) + totalsOf(
            archived,
            { (it as ArchivedTransaction).let { t -> Triple(t.accountId, t.toAccountId, t.type) } },
            { (it as ArchivedTransaction).value },
        )
        val actual = AccountBalances.calculateFromTotals(accounts, totals)

        assertEquals(expected.keys, actual.keys)
        expected.forEach { (id, amount) -> assertAmount(amount.toPlainString(), actual[id]) }
    }

    @Test
    fun initialForTargetBalanceMakesBalanceExactlyTheTarget() {
        // Real case: default cash = -4520 after years of spends, user types 0.
        assertEquals(
            BigDecimal("4520"),
            AccountBalances.initialForTargetBalance(
                targetBalance = BigDecimal("0"),
                currentBalance = BigDecimal("-4520"),
                currentInitial = BigDecimal("0"),
            ),
        )
        // With an existing opening balance: target 1000, current 500, initial 200 -> 700.
        assertEquals(
            BigDecimal("700"),
            AccountBalances.initialForTargetBalance(
                targetBalance = BigDecimal("1000"),
                currentBalance = BigDecimal("500"),
                currentInitial = BigDecimal("200"),
            ),
        )
    }

    @Test
    fun initialForTargetBalanceIsNoOpWhenTargetIsCurrent() {
        assertEquals(
            BigDecimal("200"),
            AccountBalances.initialForTargetBalance(
                targetBalance = BigDecimal("500"),
                currentBalance = BigDecimal("500"),
                currentInitial = BigDecimal("200"),
            ),
        )
    }

    @Test
    fun snapshotSupersedesInitialBalanceAndOlderHistory() {
        val cash = account(1, "100")
        val snapshotDate = Date(1_700_000_000_000L)

        val balances = AccountBalances.calculate(
            accounts = listOf(cash),
            transactions = listOf(
                tx(TransactionType.SPENT, "30", accountId = 1, date = Date(snapshotDate.time - 1000)),
                tx(TransactionType.SPENT, "10", accountId = 1, date = Date(snapshotDate.time + 1000)),
            ),
            snapshots = listOf(snapshot(1, "0", date = snapshotDate)),
        )

        // Old spend is absorbed by the checkpoint; only the later one counts.
        assertAmount("-10", balances[1])
    }

    @Test
    fun latestSnapshotWins() {
        val cash = account(1, "100")
        val older = Date(1_700_000_000_000L)
        val newer = Date(1_700_000_100_000L)

        val balances = AccountBalances.calculate(
            accounts = listOf(cash),
            transactions = emptyList(),
            snapshots = listOf(
                snapshot(1, "40", date = older, id = 1),
                snapshot(1, "70", date = newer, id = 2),
            ),
        )

        assertAmount("70", balances[1])
    }

    @Test
    fun transactionExactlyAtSnapshotDateIsAbsorbed() {
        val cash = account(1, "0")
        val date = Date(1_700_000_000_000L)

        val balances = AccountBalances.calculate(
            accounts = listOf(cash),
            transactions = listOf(tx(TransactionType.SPENT, "25", accountId = 1, date = date)),
            snapshots = listOf(snapshot(1, "25", date = date)),
        )

        // The snapshot was taken while that spend was already visible: no double count.
        assertAmount("25", balances[1])
    }

    @Test
    fun archivedMovementsBeforeSnapshotAreAbsorbed() {
        val cash = account(1, "0")
        val snapshotDate = Date(1_700_000_000_000L)

        val balances = AccountBalances.calculate(
            accounts = listOf(cash),
            transactions = emptyList(),
            archivedTransactions = listOf(
                archivedTx(TransactionType.SPENT, "80", accountId = 1),
                archivedTx(TransactionType.INCOME, "50", accountId = 1),
            ),
            snapshots = listOf(snapshot(1, "-30", date = Date(snapshotDate.time + 1))),
        )

        // Both archived rows predate the checkpoint: balance is exactly the snapshot.
        assertAmount("-30", balances[1])
    }

    @Test
    fun snapshotOnlyAffectsItsOwnAccount() {
        val cash = account(1, "100")
        val bank = account(2, "500")

        val balances = AccountBalances.calculate(
            accounts = listOf(cash, bank),
            transactions = listOf(
                tx(TransactionType.SPENT, "30", accountId = 1),
                tx(TransactionType.SPENT, "30", accountId = 2),
            ),
            snapshots = listOf(snapshot(1, "0", date = Date(1_700_000_100_000L))),
        )

        assertAmount("0", balances[1])
        assertAmount("470", balances[2])
    }

    @Test
    fun snapshotTieOnDateUsesHighestId() {
        val date = Date(1_700_000_000_000L)

        val balances = AccountBalances.calculate(
            accounts = listOf(account(1, "0")),
            transactions = emptyList(),
            snapshots = listOf(
                snapshot(1, "70", date = date, id = 3),
                snapshot(1, "40", date = date, id = 7),
            ),
        )

        // Same timestamp: the DAO order (date DESC, id DESC) picks id 7.
        assertAmount("40", balances[1])
    }

    @Test
    fun transferAfterSnapshotCountsAgainstTheSnapshot() {
        val snapshotDate = Date(1_700_000_000_000L)

        val balances = AccountBalances.calculate(
            accounts = listOf(account(1, "0"), account(2, "0")),
            transactions = listOf(
                tx(
                    TransactionType.TRANSFER, "100", accountId = 1, toAccountId = 2,
                    date = Date(snapshotDate.time - 1000),
                ),
                tx(
                    TransactionType.TRANSFER, "40", accountId = 1, toAccountId = 2,
                    date = Date(snapshotDate.time + 1000),
                ),
            ),
            snapshots = listOf(
                snapshot(1, "500", date = snapshotDate),
                snapshot(2, "200", date = snapshotDate),
            ),
        )

        // The older transfer is inside both checkpoints; only the later one moves money.
        assertAmount("460", balances[1])
        assertAmount("240", balances[2])
    }

    // ── Credit cards ────────────────────────────────────────────────────────────────

    @Test
    fun creditCardStateCountsNegativeBalanceAsOutstanding() {
        val state = AccountBalances.creditCardState(BigDecimal("-1500"), BigDecimal("10000"))

        assertAmount("1500", state.outstanding)
        assertAmount("8500", state.available)
        assertAmount("0.15", state.utilisation)
        assertFalse(state.overpaid)
    }

    @Test
    fun creditCardStateOverpaidCardExceedsLimit() {
        val state = AccountBalances.creditCardState(BigDecimal("500"), BigDecimal("10000"))

        assertAmount("0", state.outstanding)
        assertAmount("10500", state.available)
        assertAmount("0", state.utilisation)
        assertTrue(state.overpaid)
    }

    @Test
    fun creditCardStateWithoutLimitHasNoUtilisation() {
        val state = AccountBalances.creditCardState(BigDecimal("-500"), BigDecimal.ZERO)

        assertAmount("500", state.outstanding)
        assertAmount("-500", state.available)
        assertNull(state.utilisation)
    }

    @Test
    fun creditCardStateOnlyForCardAccountsWithLimit() {
        val card = account(1, type = AccountType.CARD, creditLimit = "5000")
        val cash = account(2, type = AccountType.CASH)

        assertNotNull(AccountBalances.creditCardState(card, BigDecimal("-1000")))
        assertNull(AccountBalances.creditCardState(cash, BigDecimal("-1000")))
        assertNull(
            AccountBalances.creditCardState(
                card.copy(creditLimit = BigDecimal.ZERO),
                BigDecimal("-1000"),
            ),
        )
    }

    // ── Net worth ───────────────────────────────────────────────────────────────────

    @Test
    fun netWorthCountsOnlyCreditCardsAsLiabilities() {
        val accounts = listOf(
            account(1, "1000"),
            account(2, "500"),
            account(3, type = AccountType.CARD, creditLimit = "5000"),
        )
        val balances = mapOf(
            1L to BigDecimal("1500"),
            2L to BigDecimal("-400"),
            3L to BigDecimal("-1200"),
        )

        val worth = AccountBalances.netWorth(accounts, balances, "")

        // The bank overdraft reduces assets; only the card debt is a liability.
        assertAmount("1100", worth.converted.assets)
        assertAmount("1200", worth.converted.liabilities)
        assertAmount("-100", worth.converted.net)
        assertAmount("400", worth.converted.overdrawn)
        assertTrue(worth.converted.hasOverdrawn)
        assertTrue(worth.excluded.isEmpty())
    }

    @Test
    fun netWorthExcludesUnconvertedCurrencies() {
        val accounts = listOf(
            account(1, currency = "INR"),
            account(2, currency = "USD"),
            account(3, currency = "INR"),
        )
        val balances = mapOf(
            1L to BigDecimal("1000"),
            2L to BigDecimal("10"),
            3L to BigDecimal("-250"),
        )

        val worth = AccountBalances.netWorth(accounts, balances, "INR")

        assertAmount("750", worth.converted.assets)
        assertAmount("0", worth.converted.liabilities)
        assertAmount("750", worth.converted.net)
        assertAmount("250", worth.converted.overdrawn)
        assertEquals(1, worth.excluded.size)
        assertEquals("USD", worth.excluded[0].currencyCode)
        assertAmount("10", worth.excluded[0].net)
    }

    @Test
    fun netWorthBlankCurrencyCountsAsDisplayCurrency() {
        val accounts = listOf(account(1), account(2, currency = "INR"))
        val balances = mapOf(1L to BigDecimal("100"), 2L to BigDecimal("50"))

        val worth = AccountBalances.netWorth(accounts, balances, "INR")

        assertAmount("150", worth.converted.net)
        assertTrue(worth.excluded.isEmpty())
    }

    @Test
    fun netWorthPositiveCardBalanceIsAnAsset() {
        val card = account(1, type = AccountType.CARD, creditLimit = "5000")

        val worth = AccountBalances.netWorth(
            accounts = listOf(card),
            balances = mapOf(1L to BigDecimal("200")),
            displayCurrency = "INR",
        )

        assertAmount("200", worth.converted.assets)
        assertAmount("0", worth.converted.liabilities)
        assertAmount("200", worth.converted.net)
        assertFalse(worth.converted.hasOverdrawn)
    }

    @Test
    fun netWorthTreatsForeignCardDebtAsLiability() {
        val accounts = listOf(
            account(1, currency = "INR"),
            account(2, currency = "USD", type = AccountType.CARD, creditLimit = "1000"),
        )
        val balances = mapOf(1L to BigDecimal("500"), 2L to BigDecimal("-300"))

        val worth = AccountBalances.netWorth(accounts, balances, "INR")

        assertAmount("500", worth.converted.assets)
        assertAmount("0", worth.converted.liabilities)
        val usd = worth.excluded.single()
        assertEquals("USD", usd.currencyCode)
        assertAmount("0", usd.assets)
        assertAmount("300", usd.liabilities)
        assertAmount("-300", usd.net)
    }

    @Test
    fun netWorthFoldsEquivalentCurrencySpellingsIntoDisplayCurrency() {
        val accounts = listOf(
            account(1, currency = "usd"),
            account(2, currency = "$"),
            account(3), // blank = app currency
            account(4, currency = "INR"),
        )
        val balances = mapOf(
            1L to BigDecimal("100"),
            2L to BigDecimal("50"),
            3L to BigDecimal("25"),
            4L to BigDecimal("10"),
        )

        val worth = AccountBalances.netWorth(accounts, balances, "USD")

        // "usd", "$" and blank all mean the display currency; INR is really foreign.
        assertAmount("175", worth.converted.assets)
        assertEquals("INR", worth.excluded.single().currencyCode)
        assertAmount("10", worth.excluded.single().net)
    }

    @Test
    fun netWorthKeepsGenuinelyForeignCode() {
        val accounts = listOf(account(1, currency = "USD"), account(2, currency = "INR"))
        val balances = mapOf(1L to BigDecimal("-12.5"), 2L to BigDecimal("1000"))

        val worth = AccountBalances.netWorth(accounts, balances, "INR")

        val usd = worth.excluded.single()
        assertEquals("USD", usd.currencyCode)
        assertAmount("-12.5", usd.net)
        assertAmount("12.5", usd.overdrawn)
        assertAmount("1000", worth.converted.net)
    }

    @Test
    fun resolveCurrencyCodeNeverRelabelsForeignAmounts() {
        assertEquals("USD", AccountBalances.resolveCurrencyCode("", "USD"))
        assertEquals("USD", AccountBalances.resolveCurrencyCode("usd", "USD"))
        assertEquals("USD", AccountBalances.resolveCurrencyCode("$", "USD"))
        assertEquals("INR", AccountBalances.resolveCurrencyCode("INR", "USD"))
        assertEquals("₹", AccountBalances.resolveCurrencyCode("₹", "USD"))
    }

    @Test
    fun formatAmountAlwaysUsesTheGivenCurrencyCode() {
        assertEquals("5000 USD", AccountBalances.formatAmount(BigDecimal("5000"), "USD"))
        assertEquals("5000 INR", AccountBalances.formatAmount(BigDecimal("5000"), " INR "))
        assertEquals("5000", AccountBalances.formatAmount(BigDecimal("5000"), " "))
    }

    @Test
    fun netWorthEmptyAccountsIsZero() {
        val worth = AccountBalances.netWorth(emptyList(), emptyMap(), "INR")

        assertAmount("0", worth.converted.assets)
        assertAmount("0", worth.converted.liabilities)
        assertAmount("0", worth.converted.net)
        assertTrue(worth.excluded.isEmpty())
    }
}
