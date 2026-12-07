package com.danilkinkin.buckwheat.history

import com.danilkinkin.buckwheat.data.entities.Transaction
import java.math.BigDecimal

/**
 * Pure selection-state helpers for bulk actions in History (Item 4). Selection is keyed by
 * transaction uid; only uids present in the currently selectable set survive a prune, so
 * archived rows (whose uids live in a different table and can collide) are never selected.
 */
object BulkSelection {

    fun toggle(selected: Set<Int>, uid: Int): Set<Int> =
        if (uid in selected) selected - uid else selected + uid

    fun selectAll(selected: Set<Int>, visibleUids: Collection<Int>): Set<Int> =
        selected + visibleUids

    fun clear(): Set<Int> = emptySet()

    /** Drop selected uids that are no longer in [availableUids] (deleted / filtered out). */
    fun prune(selected: Set<Int>, availableUids: Set<Int>): Set<Int> =
        selected.filterTo(mutableSetOf()) { it in availableUids }

    fun selectedTransactions(transactions: List<Transaction>, selected: Set<Int>): List<Transaction> =
        transactions.filter { it.uid in selected }

    fun total(transactions: List<Transaction>, selected: Set<Int>): BigDecimal =
        selectedTransactions(transactions, selected)
            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
}
