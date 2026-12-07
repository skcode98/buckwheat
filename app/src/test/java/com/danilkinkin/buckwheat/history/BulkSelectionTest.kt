package com.danilkinkin.buckwheat.history

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class BulkSelectionTest {

    private fun tx(uid: Int, amount: String): Transaction =
        Transaction(
            type = TransactionType.SPENT,
            value = BigDecimal(amount),
            date = Date(1700000000000L + uid),
            comment = "tx$uid",
        ).also { it.uid = uid }

    private val transactions = listOf(tx(1, "10.00"), tx(2, "25.50"), tx(3, "4.50"))

    @Test
    fun toggleAddsAndRemoves() {
        val selected = BulkSelection.toggle(emptySet(), 2)
        assertEquals(setOf(2), selected)
        assertTrue(BulkSelection.toggle(selected, 2).isEmpty())
    }

    @Test
    fun selectAllUnionsVisibleUids() {
        assertEquals(
            setOf(1, 2, 3),
            BulkSelection.selectAll(setOf(3), listOf(1, 2)),
        )
    }

    @Test
    fun pruneDropsMissingUids() {
        assertEquals(
            setOf(2),
            BulkSelection.prune(setOf(1, 2, 99), setOf(2, 3)),
        )
    }

    @Test
    fun selectedTransactionsAndTotalFollowSelection() {
        val selected = setOf(1, 3)
        assertEquals(
            listOf(1, 3),
            BulkSelection.selectedTransactions(transactions, selected).map { it.uid },
        )
        assertEquals(0, BigDecimal("14.50").compareTo(BulkSelection.total(transactions, selected)))
    }

    @Test
    fun emptySelectionHasZeroTotal() {
        assertEquals(0, BigDecimal.ZERO.compareTo(BulkSelection.total(transactions, emptySet())))
        assertTrue(BulkSelection.selectedTransactions(transactions, emptySet()).isEmpty())
    }
}
