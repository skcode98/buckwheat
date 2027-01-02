package com.danilkinkin.buckwheat.di

import com.danilkinkin.buckwheat.data.dao.AccountMoneyTotal
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.math.BigDecimal
import java.util.Date

// Mirrors TransactionDao's soft-delete contract: raw rows (incl. tombstones) live in
// `spends`, while every normal read returns only live rows.
class FakeTransactionDao : TransactionDao {
    val spends = mutableListOf<Transaction>()

    private fun live(): List<Transaction> = spends.filter { !it.isDeleted }

    override fun getAll(): Flow<List<Transaction>> = flow { emit(live()) }

    override fun getAll(type: TransactionType): Flow<List<Transaction>> =
        flow { emit(live().filter { it.type == type }) }

    override fun getAll(type: TransactionType, startDate: Long, endDate: Long): Flow<List<Transaction>> =
        flow {
            emit(live().filter { it.type == type && it.date.time in startDate..endDate })
        }

    override fun getAll(startDate: Long, endDate: Long): Flow<List<Transaction>> =
        flow { emit(live().filter { it.date.time in startDate..endDate }) }

    override suspend fun getById(uid: Int): Transaction? =
        spends.firstOrNull { it.uid == uid }

    override suspend fun getAllNow(): List<Transaction> = live()

    override suspend fun getAllNowIncludingHidden(): List<Transaction> = spends.filter { !it.isDeleted }

    override suspend fun getRecentNow(limit: Int): List<Transaction> =
        live().sortedByDescending { it.date.time }.take(limit.coerceAtLeast(0))

    override suspend fun getAllNow(type: TransactionType, startDate: Long, endDate: Long): List<Transaction> =
        live().filter { it.type == type && it.date.time in startDate..endDate }

    override suspend fun getAllNowInRange(startDate: Long, endDate: Long): List<Transaction> =
        live().filter { it.date.time in startDate..endDate }

    override fun getUncategorizedCount(): Flow<Int> = flow {
        emit(live().count { it.type == TransactionType.SPENT && it.category.isNullOrBlank() })
    }

    override suspend fun insert(vararg transaction: Transaction) {
        spends.addAll(transaction)
    }

    override suspend fun insertConfirmed(transaction: Transaction): Long {
        val id = (spends.maxOfOrNull { it.uid } ?: 0) + 1
        spends.add(transaction.copy().also { it.uid = id })
        return id.toLong()
    }

    override suspend fun insertAll(transactions: List<Transaction>) {
        spends.addAll(transactions)
    }

    override suspend fun update(vararg transaction: Transaction) {
        transaction.forEach { incoming ->
            val index = spends.indexOfFirst { it.uid == incoming.uid }
            if (index >= 0) {
                spends[index] = incoming
            }
        }
    }

    override suspend fun markDeletedById(uid: Int, deletedAt: Long): Int {
        val index = spends.indexOfFirst { it.uid == uid && !it.isDeleted }
        if (index < 0) return 0
        spends[index] = spends[index].copy(isDeleted = true, deletedAt = Date(deletedAt))
            .also { it.uid = uid }
        return 1
    }

    override suspend fun markDeletedByUids(uids: List<Int>, deletedAt: Long): Int {
        var marked = 0
        uids.forEach { marked += markDeletedById(it, deletedAt) }
        return marked
    }

    override suspend fun restoreById(uid: Int): Int {
        val index = spends.indexOfFirst { it.uid == uid && it.isDeleted }
        if (index < 0) return 0
        spends[index] = spends[index].copy(isDeleted = false, deletedAt = null)
            .also { it.uid = uid }
        return 1
    }

    override suspend fun deleteByIdHard(uid: Int): Int {
        val before = spends.size
        spends.removeIf { it.uid == uid }
        return before - spends.size
    }

    override suspend fun getAllDeletedNow(): List<Transaction> = spends.filter { it.isDeleted }

    override suspend fun getDeletedBefore(cutoff: Long): List<Transaction> =
        spends.filter { it.isDeleted && it.deletedAt != null && it.deletedAt!!.time < cutoff }

    override suspend fun purgeByUids(uids: List<Int>): Int {
        val targets = uids.toSet()
        val before = spends.size
        spends.removeIf { it.uid in targets && it.isDeleted }
        return before - spends.size
    }

    override suspend fun setPaymentMethod(uid: Int, method: String?) {
        val i = spends.indexOfFirst { it.uid == uid && !it.isDeleted && it.type.name == "SPENT" }
        if (i >= 0) spends[i] = spends[i].copy(paymentMethod = method).also { it.uid = uid }
    }

    override suspend fun updateCategory(uid: Int, category: String?, source: CategorySource?) {
        val index = spends.indexOfFirst { it.uid == uid && !it.isDeleted }
        if (index >= 0) {
            spends[index] = spends[index].copy(category = category, categorySource = source)
                .also { it.uid = uid }
        }
    }

    override suspend fun updateCategoryIfUnlocked(
        uid: Int,
        category: String?,
        source: CategorySource?,
    ): Int {
        val index = spends.indexOfFirst { it.uid == uid && !it.isDeleted && !it.categoryLocked }
        if (index < 0) return 0
        spends[index] = spends[index].copy(category = category, categorySource = source)
            .also { it.uid = uid }
        return 1
    }

    override suspend fun updateCategoryAndLock(
        uid: Int,
        category: String?,
        locked: Boolean,
        source: CategorySource?,
    ): Int {
        val index = spends.indexOfFirst { it.uid == uid && !it.isDeleted }
        if (index < 0) return 0
        spends[index] = spends[index]
            .copy(category = category, categoryLocked = locked, categorySource = source)
            .also { it.uid = uid }
        return 1
    }

    override suspend fun getSpendsForMoodNow(): List<Transaction> =
        live().filter { it.type == TransactionType.SPENT && !it.isBudgetMarker }
            .sortedBy { it.date.time }

    override suspend fun updateMoodIfUnlocked(uid: Int, score: Int?, source: String): Int {
        val index = spends.indexOfFirst {
            it.uid == uid && it.type == TransactionType.SPENT && !it.isDeleted &&
                it.moodSource?.name != "MANUAL"
        }
        if (index < 0) return 0
        val row = spends[index]
        spends[index] = row.copy(
            moodScore = score,
            moodSource = com.danilkinkin.buckwheat.data.entities.MoodSource.fromStored(source),
        ).also { it.uid = row.uid }
        return 1
    }

    override suspend fun clearTransactionMoods(): Int {
        var updated = 0
        spends.forEachIndexed { index, row ->
            if (row.moodScore != null || row.moodSource != null) {
                spends[index] = row.copy(moodScore = null, moodSource = null).also { it.uid = row.uid }
                updated++
            }
        }
        return updated
    }

    override suspend fun clearArchivedMoods(): Int = 0

    override suspend fun getUnlockedForBackfill(): List<Transaction> =
        live().filter { !it.categoryLocked }

    override suspend fun backfillCategory(
        uids: List<Int>,
        category: String,
        source: CategorySource?,
    ): Int {
        var updated = 0
        uids.forEach { uid ->
            val index = spends.indexOfFirst { it.uid == uid && !it.isDeleted && !it.categoryLocked }
            if (index >= 0) {
                spends[index] = spends[index]
                    .copy(category = category, categorySource = source)
                    .also { it.uid = uid }
                updated++
            }
        }
        return updated
    }

    override suspend fun renameCategory(oldCategory: String, newCategory: String): Int {
        var updated = 0
        spends.forEachIndexed { index, row ->
            if (row.category == oldCategory) {
                spends[index] = row.copy(category = newCategory).also { it.uid = row.uid }
                updated++
            }
        }
        return updated
    }

    override suspend fun countByCategory(category: String): Int =
        spends.count { it.category == category }

    override suspend fun deleteAll() {
        spends.clear()
    }

    override suspend fun deleteAllAndInsert(vararg transaction: Transaction) {
        deleteAll()
        insert(*transaction)
    }

    override suspend fun searchByComment(query: String, limit: Int): List<Transaction> =
        live().filter { it.comment.contains(query, ignoreCase = true) }
            .sortedByDescending { it.date.time }
            .take(limit.coerceAtLeast(0))

    override suspend fun countByComment(query: String): Int =
        live().count { it.comment.contains(query, ignoreCase = true) }

    override suspend fun sumSpentByComment(query: String): BigDecimal =
        live().filter {
            it.type == TransactionType.SPENT && it.comment.contains(query, ignoreCase = true)
        }.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }

    override suspend fun searchByCommentInRange(
        query: String,
        startDate: Long,
        endDate: Long,
        limit: Int,
    ): List<Transaction> =
        live().filter {
            it.comment.contains(query, ignoreCase = true) && it.date.time in startDate..endDate
        }.sortedByDescending { it.date.time }
            .take(limit.coerceAtLeast(0))

    override suspend fun countByCommentInRange(
        query: String,
        startDate: Long,
        endDate: Long,
    ): Int =
        live().count {
            it.comment.contains(query, ignoreCase = true) && it.date.time in startDate..endDate
        }

    override suspend fun sumSpentByCommentInRange(
        query: String,
        startDate: Long,
        endDate: Long,
    ): BigDecimal =
        live().filter {
            it.type == TransactionType.SPENT &&
                it.comment.contains(query, ignoreCase = true) && it.date.time in startDate..endDate
        }.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }

    override suspend fun countAllNow(): Int = live().size

    override suspend fun lastIncomeDateMillis(): Long? =
        live().filter { it.type == TransactionType.INCOME && !it.isBudgetMarker }
            .maxOfOrNull { it.date.time }

    override suspend fun sumByTypeNow(type: TransactionType): BigDecimal =
        live().filter { it.type == type && !it.isBudgetMarker }
            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }

    override suspend fun accountMoneyTotalsNow(): List<AccountMoneyTotal> =
        live().filter { !it.isBudgetMarker }
            .groupBy { Triple(it.accountId, it.toAccountId, it.type.name) }
            .map { (key, rows) ->
                AccountMoneyTotal(
                    accountId = key.first,
                    toAccountId = key.second,
                    type = key.third,
                    total = rows.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value },
                )
            }
}
