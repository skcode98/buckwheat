package com.danilkinkin.buckwheat.wealth

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.pow
import kotlin.math.roundToLong

internal class FinancialHealth(rows: List<Entry>) {
    private val income = rows.filter { it.group == Group.INCOME }.sumOf { it.actual }
    private val debt = rows.filter { it.group == Group.LOAN }.sumOf { it.plan }
    private val spending = rows.filter { it.group in setOf(Group.HOME, Group.PERSONAL, Group.INSURANCE) }
        .sumOf { it.actual } + debt
    private val cash = rows.filter { it.group == Group.ACCOUNT }.sumOf { it.balance }
    private val savings = rows.filter { it.group == Group.SAVING || it.group == Group.INVEST }.sumOf { it.actual }
    val cover = if (spending > 0 && rows.any { it.group == Group.ACCOUNT }) cash.toDouble() / spending else null
    val dti = if (income > 0 && rows.any { it.group == Group.LOAN }) debt * 100.0 / income else null
    val savingsRate = if (income > 0L) savings * 100.0 / income else null
    val noLoanDti = if (!rows.any { it.group == Group.LOAN }) 0.0 else dti?.coerceAtLeast(0.0) ?: 0.0
    val score = if (cover != null && dti != null && income > 0) {
        (if (cover >= 3) 40 else 0) + (if (dti <= 30) 30 else 0) + (if (savings * 100.0 / income >= 20) 30 else 0)
    } else null
}

internal fun xirr(contributions: List<Pair<LocalDate, Long>>, date: LocalDate, value: Long): Double? {
    if (contributions.isEmpty() || value <= 0 || contributions.any { it.second <= 0 || !it.first.isBefore(date) }) return null
    fun npv(rate: Double) = contributions.sumOf { (day, amount) ->
        amount.toDouble() * (1 + rate).pow(ChronoUnit.DAYS.between(day, date) / 365.0)
    } - value
    var low = -0.999999
    var high = 1000.0
    if (npv(low) > 0 || npv(high) < 0) return null
    repeat(120) {
        val mid = (low + high) / 2
        if (npv(mid) > 0) high = mid else low = mid
    }
    return (low + high) * 50
}

internal data class Prepayment(val months: Int, val saved: Long)

internal fun prepay(principal: Long, rate: Long, months: Int, extra: Long): Prepayment? {
    if (extra !in 0..principal || extra == principal) return null
    val projection = project(principal, rate, months) ?: return null
    val payment = projection.emi.toDouble()
    val monthly = rate / 120000.0
    var balance = (principal - extra).toDouble()
    var paid = 0.0
    var count = 0
    while (balance > 0.005 && count < 600) {
        balance *= 1 + monthly
        val installment = minOf(payment, balance)
        if (installment <= 0) return null
        balance -= installment
        paid += installment
        count++
    }
    if (balance > 0.005) return null
    return Prepayment(count, (projection.repayment - extra - paid).roundToLong().coerceAtLeast(0))
}
