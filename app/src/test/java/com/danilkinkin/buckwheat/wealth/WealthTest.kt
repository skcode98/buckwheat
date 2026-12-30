package com.danilkinkin.buckwheat.wealth

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class WealthTest {
    private val jan = YearMonth.of(2027, 1)
    private fun item(group: Group, amount: Long, balance: Long = 0) =
        Entry(month = jan, group = group, actual = amount, balance = balance)

    @Test fun cashFlowExcludesSnapshotsTransfersAndGoals() {
        val totals = Totals(listOf(
            item(Group.INCOME, 80000), item(Group.HOME, 18000), item(Group.PERSONAL, 7000),
            item(Group.SAVING, 10000), item(Group.INVEST, 20000, 50000),
            item(Group.LOAN, 10000, 30000), item(Group.INSURANCE, 3000, 900000),
            item(Group.ACCOUNT, 0, 40000), item(Group.GOAL, 0, 20000), item(Group.TRANSFER, 5000)
        ))
        assertEquals(12000L, totals.left)
        assertEquals(60000L, totals.worth)
        assertEquals(37.5, totals.rate!!, 0.001)
    }

    @Test fun deficitAndZeroIncome() {
        val t = Totals(listOf(item(Group.HOME, 90).copy(plan = 100)))
        assertNull(t.rate)
        assertEquals(-90L, t.left)
        assertEquals(-100L, t.plannedLeft)
    }

    @Test fun copyResetsPaymentsAndClampsDueDayWithoutLosingOriginalDay() {
        val row = item(Group.LOAN, 500, 2000).copy(plan = 600, day = 31, owner = "A")
        val feb = row.next()
        assertEquals(0L, feb.actual)
        assertEquals(600L, feb.plan)
        assertEquals(2000L, feb.balance)
        assertEquals("A", feb.owner)
        assertEquals(28, feb.due?.dayOfMonth)
        assertEquals(31, feb.next().due?.dayOfMonth)
        assertEquals(jan, row.month)
    }

    @Test fun moneyIsExactAndInvalidInputRejected() {
        assertEquals(12345L, paise("123.45"))
        assertEquals(1L, paise(".01"))
        listOf("1.234", "-5", "1e4", ".", "999999999999999999").forEach { assertNull(paise(it)) }
    }
}
