package com.danilkinkin.buckwheat.accounts

import com.danilkinkin.buckwheat.data.dao.AccountMoneyTotal
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BalanceSnapshot
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.math.RoundingMode

// Pure balance math for multi-account support (Item 2). Lifetime balance per account:
// initial balance + every INCOME − every SPENT across current and archived transactions,
// unless the account has a balance checkpoint (BalanceSnapshot): then the latest
// snapshot's balance is the starting point and only movements strictly AFTER the
// snapshot date are applied - everything at or before it is already absorbed into the
// snapshot's number. SET_DAILY_BUDGET rows and synthetic budget-marker rows are not
// money movement, so they never count. Transactions with a null accountId belong to the
// default account. The single default-resolution rule used everywhere: pinned default
// (non-archived), else lowest-id non-archived account, else lowest id overall.
object AccountBalances {

    // The initial balance that makes the account's computed balance equal targetBalance.
    // The user edits an account by entering their REAL current balance (e.g. 0 to reset a
    // negative cash account), not the opening balance: initial' = target - (current - initial).
    fun initialForTargetBalance(
        targetBalance: BigDecimal,
        currentBalance: BigDecimal,
        currentInitial: BigDecimal,
    ): BigDecimal = targetBalance.subtract(currentBalance).add(currentInitial)

    fun defaultAccountId(accounts: List<Account>): Long? =
        accounts.firstOrNull { it.isDefault && !it.archived }?.id
            ?: accounts.filter { !it.archived }.minByOrNull { it.id }?.id
            ?: accounts.minByOrNull { it.id }?.id

    fun calculate(
        accounts: List<Account>,
        transactions: List<Transaction>,
        archivedTransactions: List<ArchivedTransaction> = emptyList(),
        snapshots: List<BalanceSnapshot> = emptyList(),
    ): Map<Long, BigDecimal> {
        if (accounts.isEmpty()) return emptyMap()
        val defaultId = defaultAccountId(accounts) ?: return emptyMap()

        // Latest checkpoint per account (snapshot_date, then id as tie-breaker - same
        // order as the DAO query).
        val latestSnapshot = snapshots
            .sortedWith(compareBy({ it.date.time }, { it.id }))
            .groupBy { it.accountId }
            .mapValues { (_, list) -> list.last() }

        val balances = accounts.associate { account ->
            account.id to (latestSnapshot[account.id]?.balance ?: account.initialBalance)
        }.toMutableMap()

        // Movements at or before an account's checkpoint are already inside it.
        fun isAbsorbed(accountKey: Long, dateTime: Long): Boolean {
            val snapshot = latestSnapshot[accountKey] ?: return false
            return dateTime <= snapshot.date.time
        }

        fun apply(
            type: TransactionType,
            value: BigDecimal,
            accountId: Long?,
            toAccountId: Long? = null,
            dateTime: Long = Long.MIN_VALUE,
        ) {
            fun add(key: Long, delta: BigDecimal) {
                if (isAbsorbed(key, dateTime)) return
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
            .forEach { apply(it.type, it.value, it.accountId, it.toAccountId, it.date.time) }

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
                apply(archived.type, archived.value, archived.accountId, archived.toAccountId, archived.date.time)
            }
        }

        return balances
    }

    // Same math as calculate(), but over SQL GROUP BY totals (already budget-marker
    // free) so callers never load full history just to get balances. NOTE: aggregated
    // totals carry no dates, so balance checkpoints (BalanceSnapshot) cannot be applied
    // here - callers must use calculate() when snapshots may exist.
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

    // ── Credit cards ────────────────────────────────────────────────────────────────
    // Outstanding debt and remaining headroom of a card. A negative balance is money
    // owed, so outstanding = max(0, -balance); a positive (overpaid) balance carries no
    // debt and raises available above the limit instead of being clamped. utilisation is
    // outstanding / limit, or null when no limit is set (never divide by zero).
    data class CreditCardState(
        val outstanding: BigDecimal,
        val available: BigDecimal,
        val utilisation: BigDecimal?,
        val overpaid: Boolean,
    )

    fun creditCardState(balance: BigDecimal, creditLimit: BigDecimal): CreditCardState {
        val outstanding = balance.negate().max(BigDecimal.ZERO)
        val utilisation = if (creditLimit.signum() > 0) {
            outstanding.divide(creditLimit, 4, RoundingMode.HALF_EVEN)
        } else {
            null
        }
        return CreditCardState(
            outstanding = outstanding,
            available = creditLimit.add(balance),
            utilisation = utilisation,
            overpaid = balance.signum() > 0,
        )
    }

    // Card state for an account, or null when it is not a credit card with a limit.
    // CARD is the codebase's credit type (only CARD accounts carry a credit limit).
    fun creditCardState(account: Account, balance: BigDecimal): CreditCardState? =
        if (account.type == AccountType.CARD && account.creditLimit.signum() > 0) {
            creditCardState(balance, account.creditLimit)
        } else {
            null
        }

    // ── Net worth ───────────────────────────────────────────────────────────────────
    // Assets and liabilities of one currency. liabilities is the positive magnitude of
    // negative balances, so net = assets - liabilities = the plain sum of balances.
    data class CurrencyBalance(
        val currencyCode: String,
        val assets: BigDecimal,
        val liabilities: BigDecimal,
    ) {
        val net: BigDecimal get() = assets.subtract(liabilities)
    }

    // Net worth split by currency: accounts in the display currency (or with no currency)
    // are summed in `converted`; every other currency stays in `excluded` with its own
    // totals - no FX rate is ever guessed.
    data class NetWorth(
        val displayCurrency: String,
        val converted: CurrencyBalance,
        val excluded: List<CurrencyBalance>,
    )

    fun netWorth(
        accounts: List<Account>,
        balances: Map<Long, BigDecimal>,
        displayCurrency: String,
    ): NetWorth {
        val display = displayCurrency.trim()
        val assets = mutableMapOf<String, BigDecimal>()
        val liabilities = mutableMapOf<String, BigDecimal>()
        accounts.forEach { account ->
            val balance = balances[account.id] ?: account.initialBalance
            val currency = account.currencyCode.trim().ifEmpty { display }
            if (balance.signum() >= 0) {
                assets[currency] = (assets[currency] ?: BigDecimal.ZERO) + balance
            } else {
                liabilities[currency] = (liabilities[currency] ?: BigDecimal.ZERO) - balance
            }
        }
        val currencies = (assets.keys + liabilities.keys).sorted()
        val perCurrency = currencies.map { code ->
            CurrencyBalance(
                currencyCode = code,
                assets = assets[code] ?: BigDecimal.ZERO,
                liabilities = liabilities[code] ?: BigDecimal.ZERO,
            )
        }
        return NetWorth(
            displayCurrency = display,
            converted = perCurrency.firstOrNull { it.currencyCode == display }
                ?: CurrencyBalance(display, BigDecimal.ZERO, BigDecimal.ZERO),
            // Zero-balance foreign accounts have nothing to convert: keep the note clean.
            excluded = perCurrency.filter {
                it.currencyCode != display && it.net.signum() != 0
            },
        )
    }
}
