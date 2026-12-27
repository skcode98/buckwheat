package com.danilkinkin.buckwheat.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class MoneyInputTest {
    @Test
    fun importedAmountsAllowCurrencyButRejectMixedNumbers() {
        assertEquals(BigDecimal("1234.56"), parseAmountToBigDecimal("₹1,234.56"))
        assertEquals(BigDecimal("150.50"), parseAmountToBigDecimal("150,50 USD"))
        for (raw in listOf("₹-25", "(20)", "12 34", "2e3", "1+5", "12.3456")) {
            assertNull(raw, parseAmountToBigDecimal(raw))
        }
    }

    @Test
    fun expensesRejectRefundsAndZeroInsteadOfDroppingSigns() {
        listOf("-12.50", "(50)", "0", "0.00", "1-2").forEach { assertNull(it, parsePositiveMoney(it)) }
        assertEquals(BigDecimal("1234.56"), parsePositiveMoney("1.234,56"))
    }

    @Test
    fun manualAmountsKeepSeparatorsAndSigns() {
        listOf("12,50", "12.50", " 12.50 ").forEach {
            assertEquals(BigDecimal("12.50"), parseMoneyInput(it))
        }
        listOf("1,23,456.78", "123,456.78", "123.456,78").forEach {
            assertEquals(BigDecimal("123456.78"), parseMoneyInput(it))
        }
        assertEquals(BigDecimal("-2.50"), parseMoneyInput("-2,50"))
        assertEquals(BigDecimal("0.50"), parseMoneyInput(".50"))
    }

    @Test
    fun manualAmountsDoNotConcatenateNumbersOrRound() {
        for (raw in listOf("", "-", ".", "1..2", "1 2", "2e3", "5+4", "1.234", "4,5,6", "2-3", "0,001")) {
            assertNull(raw, parseMoneyInput(raw))
        }
    }
}
