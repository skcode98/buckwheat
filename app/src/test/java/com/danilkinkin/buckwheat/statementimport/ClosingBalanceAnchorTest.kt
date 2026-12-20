package com.danilkinkin.buckwheat.statementimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class ClosingBalanceAnchorTest {

    private val closing = BigDecimal("1234.56")

    @Test
    fun noAnchorWhenOptInIsOff() {
        assertNull(closingBalanceAnchor(optIn = false, closingBalance = closing, accountId = 7L))
    }

    @Test
    fun noAnchorWithoutClosingBalance() {
        assertNull(closingBalanceAnchor(optIn = true, closingBalance = null, accountId = 7L))
    }

    @Test
    fun noAnchorWithoutAccount() {
        assertNull(closingBalanceAnchor(optIn = true, closingBalance = closing, accountId = null))
    }

    @Test
    fun anchorKeepsAccountAndBalanceWhenAllPresent() {
        val anchor = closingBalanceAnchor(optIn = true, closingBalance = closing, accountId = 7L)

        assertEquals(7L, anchor?.accountId)
        assertEquals(closing, anchor?.balance)
    }

    @Test
    fun zeroClosingBalanceIsStillAnAnchor() {
        val anchor = closingBalanceAnchor(optIn = true, closingBalance = BigDecimal.ZERO, accountId = 7L)

        assertEquals(BigDecimal.ZERO, anchor?.balance)
    }
}
