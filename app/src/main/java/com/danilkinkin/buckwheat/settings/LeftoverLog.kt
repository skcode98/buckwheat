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
    val allowance: BigDecimal,
    val debtIn: BigDecimal,
    val debtOut: BigDecimal,
)

data class LeftoverLog(
    val days: List<LeftoverDay>,
    val total: BigDecimal,
)

// Closed days only. Debt can consume later allowances, never earlier savings.
fun buildLeftoverLog(
    dailyBudget: BigDecimal,
    spends: List<Transaction>,
    startDate: Date,
    today: Date = Date(),
    finishDate: Date? = null,
    extraPennies: Long = 0,
): LeftoverLog {
    val start = startDate.toLocalDate()
    val yesterday = today.toLocalDate().minusDays(1)
    val end = minOf(yesterday, finishDate?.toLocalDate() ?: yesterday)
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
        val debtIn = carryDebt
        val due = spent.add(debtIn)
        // Daily snapshots can already include redistributed savings. Use the
        // original plan, distributing indivisible cents to the earliest days.
        val allowance = if (days.size < extraPennies) dailyBudget + BigDecimal("0.01") else dailyBudget
        val leftover = allowance.subtract(due).max(BigDecimal.ZERO)
        carryDebt = due.subtract(allowance).max(BigDecimal.ZERO)
        days += LeftoverDay(
            date = date.toDate(),
            spent = spent,
            leftover = leftover,
            allowance = allowance,
            debtIn = debtIn,
            debtOut = carryDebt,
        )
        date = date.plusDays(1)
    }
    return LeftoverLog(
        days = days,
        total = days.fold(BigDecimal.ZERO) { acc, day -> acc + day.leftover },
    )
}
