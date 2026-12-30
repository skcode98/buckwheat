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
            Entry(month, Group.INCOME, actual = 1000),
            Entry(month, Group.HOME, actual = 200),
            Entry(month, Group.SAVING, actual = 120),
            Entry(month, Group.TRANSFER, actual = 300),
            Entry(month, Group.LOAN, plan = 200, actual = 100, balance = 900),
            Entry(month, Group.INVEST, actual = 150, balance = 1200),
            Entry(month, Group.INSURANCE, actual = 50, balance = 50000)
        ), month)
        assertEquals(1000L, review.expectedCash)
        assertEquals(20L, review.difference)
        assertEquals(820L, review.worthChange)
        assertEquals(100L, review.emiLeft)
        assertEquals(900L, review.debt)
    }

    @Test fun missingOrChangedAccountsSuppressReconciliation() {
        assertNull(MonthlyReview(listOf(bank), month).difference)
        assertNull(MonthlyReview(listOf(bank, bank.copy(month = month, id = 2)), month).difference)
        assertNull(MonthlyReview(listOf(bank.next()), month).worthChange)
    }
}
