package com.danilkinkin.buckwheat.home

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.time.LocalDate

internal data class SpendingSummary(
    val total: BigDecimal,
    val days: List<BigDecimal>,
    val recent: List<Transaction>,
    val expenses: List<Transaction>,
)

internal fun spendingSummary(rows: List<Transaction>, today: LocalDate): SpendingSummary {
    val days = MutableList(7) { BigDecimal.ZERO }
    var total = BigDecimal.ZERO
    val recent = mutableListOf<Transaction>()
    val expenses = mutableListOf<Transaction>()
    for (row in rows) {
        if (row.type != TransactionType.SPENT || row.isDeleted) continue
        val age = today.toEpochDay() - row.date.toLocalDate().toEpochDay()
        if (age < 0) continue
        expenses.add(row)
        if (age < days.size) {
            val index = days.lastIndex - age.toInt()
            days[index] += row.value
        }
        total += row.value
        val position = recent.indexOfFirst { it.date < row.date }
        if (position >= 0) recent.add(position, row) else recent.add(row)
        if (recent.size > 3) recent.removeAt(3)
    }
    return SpendingSummary(total, days, recent, expenses)
}
