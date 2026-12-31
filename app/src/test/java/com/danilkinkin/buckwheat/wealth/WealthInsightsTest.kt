package com.danilkinkin.buckwheat.wealth

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class WealthInsightsTest {
    private val m = YearMonth.of(2026, 1)

    @Test fun ratiosNeedEvidence() {
        assertNull(FinancialHealth(emptyList()).score)
        val health = FinancialHealth(listOf(Entry(m, Group.INCOME, actual = 1000),
            Entry(m, Group.LOAN, plan = 200), Entry(m, Group.HOME, actual = 300),
            Entry(m, Group.ACCOUNT, balance = 1500), Entry(m, Group.SAVING, actual = 200)))
        assertEquals(3.0, health.cover!!, .001)
        assertEquals(20.0, health.dti!!, .001)
        assertEquals(100, health.score)
    }

    @Test fun returnsRequireDatedContributions() {
        val first = m.atDay(1)
        assertEquals(10.0, xirr(listOf(first to 1000L), first.plusDays(365), 1100)!!, .001)
        assertNull(xirr(listOf(first to 1000L), first, 1100))
        assertEquals(-10.0, xirr(listOf(first to 1000L), first.plusDays(365), 900)!!, .001)
    }

    @Test fun earlyRepaymentKeepsInstalmentAndReducesInterest() {
        assertEquals(6, prepay(120000, 0, 12, 60000)!!.months)
        assertTrue(prepay(120000, 1200, 12, 60000)!!.saved > 0)
        assertNull(prepay(120000, 1200, 12, 120001))
    }
}
