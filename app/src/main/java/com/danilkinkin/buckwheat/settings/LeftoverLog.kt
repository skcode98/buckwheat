package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.util.Date

data class LeftoverDay(
    val date: Date,
    val spent: BigDecimal,
    val leftover: BigDecimal,
)

data class LeftoverLog(
    val days: List<LeftoverDay>,
    val total: BigDecimal,
)

// One entry per day from the period start up to today: leftover = daily budget minus
// that day's spend, floored at zero - an overspent day logs nothing (zero), never a
// negative. Overspend debt carries forward: it reduces the next days' leftover until
// it is repaid by under-spending, so the total never exceeds the cumulative daily
// allowance minus the cumulative spend. Days without spending log the full daily
// budget (minus any carried debt). Future days are skipped.
fun buildLeftoverLog(
    dailyBudget: BigDecimal,
    spends: List<Transaction>,
    startDate: Date,
    today: Date = Date(),
): LeftoverLog {
    val start = startDate.toLocalDate()
    val end = today.toLocalDate()
    if (end.isBefore(start)) return LeftoverLog(emptyList(), BigDecimal.ZERO)

    val spentByDay = spends
        .asSequence()
        .filter { it.type == TransactionType.SPENT && !it.isBudgetMarker }
        .groupBy { it.date.toLocalDate() }
        .mapValues { (_, list) -> list.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value } }

    val days = mutableListOf<LeftoverDay>()
    var date = start
    var carryDebt = BigDecimal.ZERO
    while (!date.isAfter(end)) {
        val spent = spentByDay[date] ?: BigDecimal.ZERO
        val due = spent.add(carryDebt)
        val leftover = dailyBudget.subtract(due).max(BigDecimal.ZERO)
        carryDebt = due.subtract(dailyBudget).max(BigDecimal.ZERO)
        days += LeftoverDay(
            date = date.toDate(),
            spent = spent,
            leftover = leftover,
        )
        date = date.plusDays(1)
    }
    return LeftoverLog(
        days = days,
        total = days.fold(BigDecimal.ZERO) { acc, day -> acc + day.leftover },
    )
}
