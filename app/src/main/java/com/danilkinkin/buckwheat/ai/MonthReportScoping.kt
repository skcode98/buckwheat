package com.danilkinkin.buckwheat.ai

import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.util.toLocalDate
import java.time.YearMonth
import java.util.Date

// Every monthly-report section is fed from one window: [start..finish] (inclusive) of the
// selected budget period. The transactions table also keeps rows of earlier periods and
// out-of-period imports, so without this filter the charts mixed all-time history into one
// month (trend total far above Spent, merchants plus a huge Rest, duplicated categories).
fun periodTransactions(
    transactions: List<Transaction>,
    start: Date,
    finish: Date,
): List<Transaction> = transactions.filter { !it.date.before(start) && !it.date.after(finish) }

// Account scope of the plan the window belongs to: an empty scope keeps every row; rows
// without an account (legacy data) resolve to the default account exactly like the budget
// counters do, and are kept when that is unknown.
fun filterByAccountScope(
    transactions: List<Transaction>,
    accountIds: String?,
    defaultAccountId: Long? = null,
): List<Transaction> {
    val scope = parseAccountIds(accountIds)
    if (scope.isEmpty()) return transactions
    return transactions.filter { isAccountInBudgetScope(it.accountId, scope, defaultAccountId) }
}

// One entry point for the report: the selected period's date window AND account scope.
fun scopeToPeriod(
    transactions: List<Transaction>,
    start: Date,
    finish: Date,
    accountIds: String? = null,
    defaultAccountId: Long? = null,
): List<Transaction> = filterByAccountScope(
    periodTransactions(transactions, start, finish),
    accountIds,
    defaultAccountId,
)

// Month options of the report selector, newest first: one chip per calendar month. A real
// period wins over a CSV month bucket of the same month, and the latest period of a month
// represents it. Pure so the selector logic is unit-testable.
fun selectableReportPeriods(periods: List<BudgetPeriod>): List<BudgetPeriod> =
    periods
        .groupBy { YearMonth.from(it.startDate.toLocalDate()) }
        .mapNotNull { (_, rows) ->
            rows.filterNot { it.isImported }.maxByOrNull { it.startDate }
                ?: rows.maxByOrNull { it.startDate }
        }
        .sortedByDescending { it.startDate }
