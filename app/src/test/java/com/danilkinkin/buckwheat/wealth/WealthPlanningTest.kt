package com.danilkinkin.buckwheat.wealth

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class WealthPlanningTest {
    private val month = YearMonth.of(2027, 1)

    @Test fun obligationsExcludeIncomeTransfersAndPaidItems() {
        val rent = Entry(month, Group.HOME, plan = 100, actual = 30, day = 31)
        val due = obligations(listOf(rent, rent.copy(group = Group.INCOME), rent.copy(group = Group.TRANSFER),
            rent.copy(actual = 101), rent.copy(day = 0), rent.copy(group = Group.LOAN, day = 2)))
        assertEquals(listOf(2, 31), due.map { it.day })
        assertEquals(140L, due.sumOf { it.unpaid })
    }

    @Test fun forecastOnlyCountsRemainingPlansAndNeverAssumesMoreIncome() {
        val report = PlanReport(listOf(Entry(month, Group.INCOME, actual = 500, plan = 900),
            Entry(month, Group.INVEST, plan = 200, actual = 100),
            Entry(month, Group.HOME, plan = 50, actual = 100),
            Entry(month, Group.TRANSFER, plan = 600)))
        assertEquals(200L, report.afterPlans)
        assertEquals(50L, report.overBudget)
    }

    @Test fun goalIncludesCurrentMonthRoundsUpAndHandlesPastDates() {
        val goal = Entry(month, Group.GOAL, basis = 101, balance = 1, end = month.plusMonths(2).atDay(10))
        assertEquals(34L, goal.monthlyTarget())
        assertNull(goal.copy(end = month.minusMonths(1).atEndOfMonth()).monthlyTarget())
        assertEquals(0L, goal.copy(balance = 120).monthlyTarget())
    }

    @Test fun projectionsUseEndOfMonthDepositsAndMonthlyReducingBalance() {
        assertEquals(1200L, project(100, 0, 12)?.sip)
        assertEquals(100L, project(1200, 0, 12)?.emi)
        assertEquals(20100L, project(10000, 1200, 2)?.sip)
        assertEquals(10201L, project(10000, 1200, 2)?.deposit)
        assertEquals(10100L, project(10000, 1200, 1)?.emi)
        assertNull(project(1, 100, 0))
        assertNull(project(99999999999999, 5000, 600))
    }
}
