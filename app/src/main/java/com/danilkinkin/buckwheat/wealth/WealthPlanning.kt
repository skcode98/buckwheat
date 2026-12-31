package com.danilkinkin.buckwheat.wealth

import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.pow
import kotlin.math.roundToLong

internal val Entry.unpaid get() = (plan - actual).coerceAtLeast(0L)

private fun YearMonth.onDay(day: Int) = atDay(minOf(day, lengthOfMonth()))

internal val Entry.statementDate get() = if (month.onDay(statementDay) <= requireNotNull(due))
    month.onDay(statementDay) else month.minusMonths(1).onDay(statementDay)

internal val Entry.cycleStart get() = YearMonth.from(statementDate).minusMonths(1).onDay(statementDay).plusDays(1)

internal class PaydayPlan(rows: List<Entry>) {
    val salary = rows.filter { it.group == Group.INCOME && it.day > 0 && it.plan > 0 }
        .maxByOrNull { it.plan }
    val beforeSalary = obligations(rows)
        .filter { row ->
            val dueDate = row.due ?: return@filter false
            val salaryDue = salary?.due ?: return@filter false
            dueDate < salaryDue
        }
        .sumOf { it.unpaid }
    val threeMonths = rows.filter { it.group in listOf(Group.HOME, Group.INSURANCE, Group.LOAN) }
        .sumOf { maxOf(it.plan, it.actual) } * 3
    val reserves = rows.filter { it.group == Group.ACCOUNT }.sumOf { it.basis.coerceAtMost(it.balance.coerceAtLeast(0)) }
}

internal fun Entry.settle(principal: Long = 0): Entry {
    require(group.allocation && unpaid > 0)
    return when (group) {
        Group.LOAN -> {
            if (statementDay > 0) {
                require(unpaid <= balance)
                return copy(actual = plan, balance = balance - unpaid)
            }
            require(principal in 0..minOf(balance, unpaid))
            copy(actual = plan, balance = balance - principal,
                months = if (balance == principal && principal > 0) 0 else (months - 1).coerceAtLeast(0))
        }
        Group.INVEST -> copy(actual = plan, basis = Math.addExact(basis, unpaid),
            balance = Math.addExact(balance, unpaid))
        else -> copy(actual = plan)
    }
}

internal fun obligations(rows: List<Entry>) =
    rows.filter { it.group.allocation && it.day > 0 && it.unpaid > 0 }.sortedBy { it.due }

internal class PlanReport(rows: List<Entry>) {
    val allocations = rows.filter { it.group.allocation }
    val pending = allocations.sumOf { it.unpaid }
    val afterPlans = Totals(rows).left - pending
    // Savings remain in bank balances. Protect them once, separately from unpaid plans.
    private val accounts = rows.filter { it.group == Group.ACCOUNT }
    private val liquid = accounts.sumOf { it.balance - it.basis } - pending -
        allocations.filter { it.group == Group.SAVING }.sumOf { it.actual }
    val available = when {
        accounts.isEmpty() -> afterPlans
        rows.none { it.group == Group.INCOME } -> liquid
        else -> minOf(liquid, afterPlans)
    }
    val overBudget = allocations.filter { it.group in listOf(Group.HOME, Group.PERSONAL, Group.INSURANCE, Group.LOAN) }
        .sumOf { (it.actual - it.plan).coerceAtLeast(0L) }
}

internal fun recurring(rows: List<Entry>, next: YearMonth) = rows.mapNotNull { row ->
    val scheduled = row.day > 0 && row.plan > 0 && row.end?.isBefore(next.atDay(1)) != true
    when {
        row.group == Group.ACCOUNT -> row
        row.group == Group.TRANSFER -> null
        row.statementDay > 0 -> row.copy(plan = row.balance)
        row.group == Group.LOAN && row.balance == 0L -> null
        scheduled -> row
        row.group == Group.INVEST || row.group == Group.LOAN -> row.copy(plan = 0, day = 0)
        else -> null
    }
}

internal fun Entry.monthlyTarget(): Long? {
    if (basis <= 0) return null
    if (balance >= basis) return 0
    val count = month.until(YearMonth.from(end ?: return null), ChronoUnit.MONTHS) + 1
    if (count <= 0) return null
    return (basis - balance + count - 1) / count
}

internal data class Projection(val sip: Long, val deposit: Long, val emi: Long, val repayment: Long)

// Nominal annual rate in basis points. Round only the displayed estimates.
internal fun project(amount: Long, rate: Long, months: Int): Projection? {
    if (amount <= 0 || rate !in 0L..5000L || months !in 1..600) return null
    val monthly = rate / 120000.0
    val growth = (1 + monthly).pow(months)
    val factor = if (rate == 0L) months.toDouble() else (growth - 1) / monthly
    val sip = amount * factor
    val deposit = amount * growth
    if (maxOf(sip, deposit) >= Long.MAX_VALUE.toDouble()) return null
    val emi = deposit / factor
    return Projection(sip.roundToLong(), deposit.roundToLong(), emi.roundToLong(), (emi * months).roundToLong())
}
