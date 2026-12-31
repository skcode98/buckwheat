package com.danilkinkin.buckwheat.wealth

import java.time.LocalDate
import java.time.YearMonth

internal enum class Group {
    INCOME, HOME, PERSONAL, SAVING, INVEST, INSURANCE, LOAN, ACCOUNT, GOAL, TRANSFER;

    val allocation get() = this in setOf(HOME, PERSONAL, SAVING, INVEST, INSURANCE, LOAN)
}

// Monthly flows and end-of-month snapshots are independent. All money is in paise.
internal data class Entry(
    val month: YearMonth,
    val group: Group,
    val id: Long = 0,
    val name: String = "",
    val owner: String = "",
    val plan: Long = 0,
    val actual: Long = 0,
    val balance: Long = 0,
    val basis: Long = 0,
    val day: Int = 0,
    val end: LocalDate? = null,
    val months: Int = 0,
    val origin: Long = 0,
    // Links identify a series, resolved only within this month's snapshots.
    val account: Long = 0,
    val destination: Long = 0,
    val statementDay: Int = 0
) {
    val due get() = if (day == 0) null else month.atDay(minOf(day, month.lengthOfMonth()))
    fun next() = copy(id = 0, month = month.plusMonths(1), actual = 0, origin = series,
        plan = if (group == Group.LOAN) minOf(plan, balance) else plan)
}

internal data class CalendarEvent(val date: LocalDate, val row: Entry, val maturity: Boolean)

internal fun calendar(rows: List<Entry>, month: YearMonth): List<CalendarEvent> {
    val latest = rows.filter { it.month <= month }.sortedBy { it.month }
        .associateBy { if (it.origin == 0L) it.id else it.origin }.values
    return buildList {
        for (row in latest) {
            if (row.month == month) row.due?.let { add(CalendarEvent(it, row, false)) }
            row.end?.takeIf { YearMonth.from(it) == month }?.let { add(CalendarEvent(it, row, true)) }
        }
    }.sortedBy { it.date }
}

internal class Totals(rows: List<Entry>) {
    private val allocations = rows.filter { it.group.allocation }
    private val incomes = rows.filter { it.group == Group.INCOME }
    val income = incomes.sumOf { it.actual }
    val left = income - allocations.sumOf { it.actual }
    val plannedLeft = incomes.sumOf { it.plan } - allocations.sumOf { it.plan }
    val saved = rows.filter { it.group == Group.SAVING || it.group == Group.INVEST }.sumOf { it.actual }
    val rate = if (income == 0L) null else saved * 100.0 / income
    val worth = rows.sumOf {
        when (it.group) {
            Group.ACCOUNT, Group.INVEST -> it.balance
            Group.LOAN -> -it.balance
            else -> 0L
        }
    }
}

private val amountPattern = Regex("""(?:[0-9]{1,12}(?:\.[0-9]{0,2})?|\.[0-9]{1,2})""")
internal fun paise(input: String): Long? =
    input.takeIf(amountPattern::matches)?.toBigDecimal()?.movePointRight(2)?.longValueExact()
