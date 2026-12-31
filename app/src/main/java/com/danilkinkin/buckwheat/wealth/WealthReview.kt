package com.danilkinkin.buckwheat.wealth

import java.time.YearMonth

internal val Entry.series get() = if (origin == 0L) id else origin

internal fun carryOptions(records: List<Entry>, month: YearMonth): List<Entry> {
    val existing = records.filter { it.month == month }.map { it.series }.toSet()
    val previous = month.minusMonths(1)
    return records.filter { it.month == previous && it.series !in existing }
}

internal class MonthlyReview(records: List<Entry>, month: YearMonth, household: List<Entry> = records) {
    private val previous = records.filter { it.month == month.minusMonths(1) }
    private val rows = records.filter { it.month == month }
    private val opening = previous.filter { it.group == Group.ACCOUNT }
    private val accounts = rows.filter { it.group == Group.ACCOUNT }
    private val matched = opening.isNotEmpty() &&
        opening.map { it.series }.sorted() == accounts.map { it.series }.sorted()
    private val snapshots = setOf(Group.ACCOUNT, Group.INVEST, Group.LOAN)
    val totals = Totals(rows)
    val loans = rows.filter { it.group == Group.LOAN }.sortedByDescending { it.balance }
    val debt = loans.sumOf { it.balance }
    val emiLeft = loans.sumOf { it.unpaid }
    val expenses = rows.filter { it.group == Group.HOME || it.group == Group.PERSONAL }.sumOf { it.actual }
    val premiums = rows.filter { it.group == Group.INSURANCE }.sumOf { it.actual }
    val installments = loans.sumOf { it.actual }
    val contributions = rows.filter { it.group == Group.INVEST }.sumOf { it.actual }
    val openingCash = opening.sumOf { it.balance }
    val closingCash = accounts.sumOf { it.balance }
    // Savings stay in household accounts. Transfers between those accounts cancel out.
    val cashFlow = totals.income - expenses - premiums - installments - contributions
    // Match account ownership, even when another member entered the payment.
    private val keys = accounts.map { it.series }.toSet()
    val linkedChange = household.sumOf { entry ->
        if (entry.month != month) 0L else {
            val source = if (entry.account in keys) entry.effect(entry.account) else 0L
            val target = if (entry.destination in keys) entry.effect(entry.destination) else 0L
            source + target
        }
    }
    val expectedCash = if (matched) openingCash + linkedChange else null
    val difference = expectedCash?.let { closingCash - it }
    val worthChange = if (previous.any { it.group in snapshots } && rows.any { it.group in snapshots })
        totals.worth - Totals(previous).worth else null
    val outstanding = obligations(rows).sumOf { it.unpaid }
    val unreceived = rows.filter { it.group == Group.INCOME }.sumOf { it.unpaid }
}
