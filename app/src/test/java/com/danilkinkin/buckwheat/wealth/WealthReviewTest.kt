package com.danilkinkin.buckwheat.wealth

import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WealthReviewTest {
    private val month = YearMonth.of(2027, 1)
    private val bank = Entry(month.minusMonths(1), Group.ACCOUNT, id = 1, balance = 500)

    @Test fun cashIncludesRetainedSavingsButExcludesInternalTransfersAndAssetSnapshots() {
        val review = MonthlyReview(listOf(
            bank, bank.next().copy(balance = 1020),
            Entry(month, Group.INCOME, actual = 1000, account = bank.id),
            Entry(month, Group.HOME, actual = 200, account = bank.id),
            Entry(month, Group.SAVING, actual = 120),
            Entry(month, Group.TRANSFER, actual = 300),
            Entry(month, Group.LOAN, plan = 200, actual = 100, balance = 900, account = bank.id),
            Entry(month, Group.INVEST, actual = 150, balance = 1200, account = bank.id),
            Entry(month, Group.INSURANCE, actual = 50, balance = 50000, account = bank.id)
        ), month)
        assertEquals(1000L, review.expectedCash)
        assertEquals(20L, review.difference)
        assertEquals(820L, review.worthChange)
        assertEquals(100L, review.emiLeft)
        assertEquals(900L, review.debt)
    }

    @Test fun manualEntriesAffectBudgetOnly() {
        val review = MonthlyReview(listOf(bank, bank.next().copy(balance = 470),
            Entry(month, Group.INCOME, actual = 200),
            Entry(month, Group.HOME, actual = 50),
            Entry(month, Group.PERSONAL, actual = 30, account = bank.id)), month)
        assertEquals(120L, review.totals.left)
        assertEquals(0L, review.difference)
    }

    @Test fun memberReconciliationIncludesBothSidesOfHouseholdTransfers() {
        val other = bank.copy(id = 2, owner = "B")
        val rows = listOf(bank, other, bank.next().copy(balance = 410), other.next().copy(balance = 550),
            Entry(month, Group.TRANSFER, actual = 50, account = 1, destination = 2),
            Entry(month, Group.HOME, owner = "B", actual = 40, account = 1))
        assertEquals(0L, MonthlyReview(rows, month).difference)
        assertEquals(0L, MonthlyReview(rows.filter { it.owner == "B" }, month, rows).difference)
        assertEquals(0L, MonthlyReview(rows.filter { it.owner.isEmpty() }, month, rows).difference)
        assertEquals(0L, Group.HOME.defaultAccount(rows.filter { it.month == month }))
        assertEquals(1L, Group.HOME.defaultAccount(listOf(bank.next())))
        assertEquals(0L, Group.TRANSFER.defaultAccount(listOf(bank)))
        assertEquals(0L, Group.SAVING.defaultAccount(listOf(bank)))
    }

    @Test fun equalStatementAndDueDatesUseCurrentMonth() {
        val card = Entry(month, Group.LOAN, day = 5, statementDay = 5)
        assertEquals(month.atDay(5), card.statementDate)
        assertEquals(month.minusMonths(1).atDay(6), card.cycleStart)
        val feb = card.copy(month = month.plusMonths(1), day = 30, statementDay = 31)
        assertEquals(feb.month.atEndOfMonth(), feb.statementDate)
    }

    @Test fun partialLoanPaymentLimitsRemainingPlan() {
        val loan = Entry(month, Group.LOAN, plan = 100, actual = 40, balance = 60)
        assertEquals(true, loan.validStatement())
        assertEquals(false, loan.copy(balance = 59).validStatement())
        assertEquals(60L, loan.next().plan)
    }

    @Test fun missingOrChangedAccountsSuppressReconciliation() {
        assertNull(MonthlyReview(listOf(bank), month).difference)
        assertNull(MonthlyReview(listOf(bank, bank.copy(month = month, id = 2)), month).difference)
        assertNull(MonthlyReview(listOf(bank.next()), month).worthChange)
    }
}
