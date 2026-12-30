package com.danilkinkin.buckwheat.wallet

import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

internal fun previewDailyBudget(
    budget: BigDecimal,
    transactions: List<Transaction>,
    start: LocalDate,
    finish: LocalDate,
    days: Int,
    accountIds: Set<Long>,
    defaultAccountId: Long?,
): BigDecimal {
    if (days <= 0) return BigDecimal.ZERO
    val spent = transactions.asSequence()
        .filter { it.type == TransactionType.SPENT && !it.isDeleted }
        .filter { it.date.toLocalDate() in start..finish }
        .filter { isAccountInBudgetScope(it.accountId, accountIds, defaultAccountId) }
        .fold(BigDecimal.ZERO) { total, transaction -> total + transaction.value }
    return (budget - spent).max(BigDecimal.ZERO)
        .divide(days.toBigDecimal(), 0, RoundingMode.FLOOR)
}
