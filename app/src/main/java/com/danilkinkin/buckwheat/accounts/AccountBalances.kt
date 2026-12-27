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
import java.util.Currency
import java.util.Locale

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
    // A transfer stores one value for both legs. It cannot represent an exchange rate.
    fun canTransfer(from: Account?, to: Account?, displayCurrency: String): Boolean {
        if (from == null || to == null || from.archived || to.archived || from.id == to.id) return false
        return sameCurrency(
            resolveCurrencyCode(from.currencyCode, displayCurrency),
            resolveCurrencyCode(to.currencyCode, displayCurrency),
        )
    }

    fun transferValue(amount: BigDecimal): BigDecimal? =
        amount.takeIf { it.signum() > 0 && it.stripTrailingZeros().scale() <= 2 }
            ?.setScale(2, RoundingMode.UNNECESSARY)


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

        transactions.filter { !it.isBudgetMarker && !it.isDeleted }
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
    // Assets and liabilities of one currency. Only credit accounts (cards now; a future
    // loan type belongs here too) can be liabilities: a negative bank/cash balance is an
    // overdraft, so it reduces assets and is exposed separately as `overdrawn` instead
    // of being mislabelled as debt. net = assets - liabilities = the plain sum.
    data class CurrencyBalance(
        val currencyCode: String,
        val assets: BigDecimal,
        val liabilities: BigDecimal,
        val overdrawn: BigDecimal = BigDecimal.ZERO,
    ) {
        val net: BigDecimal get() = assets.subtract(liabilities)
        val hasOverdrawn: Boolean get() = overdrawn.signum() != 0
    }

    // Net worth split by currency: accounts in the display currency (or with no currency)
    // are summed in `converted`; every other currency stays in `excluded` with its own
    // totals - no FX rate is ever guessed.
    data class NetWorth(
        val displayCurrency: String,
        val converted: CurrencyBalance,
        val excluded: List<CurrencyBalance>,
    )

    private data class CurrencyTotals(
        var assets: BigDecimal = BigDecimal.ZERO,
        var liabilities: BigDecimal = BigDecimal.ZERO,
        var overdrawn: BigDecimal = BigDecimal.ZERO,
    )

    // A blank account currency means "the app's currency". The same currency written in
    // another spelling ("inr", "₹" for INR) is folded into the display code instead of
    // pretending a foreign amount exists - but a genuinely foreign code is never
    // relabelled with the display currency.
    fun resolveCurrencyCode(currencyCode: String, displayCurrency: String): String {
        val display = canonicalCurrencyCode(displayCurrency)
        val code = canonicalCurrencyCode(currencyCode)
        return when {
            code.isEmpty() -> display
            display.isEmpty() -> code
            sameCurrency(code, display) -> display
            else -> code
        }
    }

    fun netWorth(
        accounts: List<Account>,
        balances: Map<Long, BigDecimal>,
        displayCurrency: String,
    ): NetWorth {
        val display = canonicalCurrencyCode(displayCurrency)
        val buckets = mutableMapOf<String, CurrencyTotals>()
        accounts.forEach { account ->
            val balance = balances[account.id] ?: account.initialBalance
            val currency = resolveCurrencyCode(account.currencyCode, display)
            val bucket = buckets.getOrPut(currency) { CurrencyTotals() }
            if (isCreditAccount(account) && balance.signum() < 0) {
                bucket.liabilities = bucket.liabilities.subtract(balance)
            } else {
                bucket.assets = bucket.assets.add(balance)
                if (!isCreditAccount(account) && balance.signum() < 0) {
                    bucket.overdrawn = bucket.overdrawn.subtract(balance)
                }
            }
        }
        val perCurrency = buckets.map { (code, bucket) ->
            CurrencyBalance(code, bucket.assets, bucket.liabilities, bucket.overdrawn)
        }.sortedBy { it.currencyCode }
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

    private fun isCreditAccount(account: Account): Boolean = account.type == AccountType.CARD

    // ISO codes are uppercase; a custom token (a symbol or a user label) is kept as typed.
    private fun canonicalCurrencyCode(currencyCode: String): String {
        val trimmed = currencyCode.trim()
        if (trimmed.isEmpty()) return ""
        val upper = trimmed.uppercase(Locale.ROOT)
        return if (isoCurrency(upper) != null) upper else trimmed
    }

    private fun sameCurrency(first: String, second: String): Boolean {
        if (first.equals(second, ignoreCase = true)) return true
        val firstIso = isoCurrency(first)
        val secondIso = isoCurrency(second)
        return when {
            // Two ISO codes only match when they ARE the same code: USD and CAD both
            // use "$", so comparing their symbols would merge different currencies.
            firstIso != null && secondIso != null ->
                firstIso.currencyCode == secondIso.currencyCode
            firstIso != null -> symbolMatches(firstIso, second)
            secondIso != null -> symbolMatches(secondIso, first)
            else -> false
        }
    }

    private fun symbolMatches(currency: Currency, token: String): Boolean =
        listOf(Locale.ROOT, Locale.ENGLISH).any { currency.getSymbol(it) == token }

    private fun isoCurrency(code: String): Currency? =
        runCatching { Currency.getInstance(code.uppercase(Locale.ROOT)) }.getOrNull()

    // One money value with its own currency code. A foreign amount keeps its code; the
    // display currency is never substituted for it.
    fun formatAmount(amount: BigDecimal?, currencyCode: String): String {
        val value = (amount ?: BigDecimal.ZERO).toPlainString()
        val code = currencyCode.trim()
        return if (code.isEmpty()) value else "$value $code"
    }
}
