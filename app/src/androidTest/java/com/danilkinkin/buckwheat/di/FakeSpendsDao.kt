package com.danilkinkin.buckwheat.di

import com.danilkinkin.buckwheat.data.dao.AccountMoneyTotal
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class FakeTransactionDao(private val delegate: TransactionDao) : TransactionDao by delegate {
    val spends = mutableListOf<Transaction>()

    override fun getAll(): Flow<List<Transaction>> {
        return flow { emit(spends.toList()) }
    }

    override fun getAll(type: TransactionType): Flow<List<Transaction>> {
        return flow { emit(spends.toList()) }
    }

    override fun getAll(type: TransactionType, startDate: Long, endDate: Long): Flow<List<Transaction>> {
        return flow { emit(spends.toList()) }
    }

    override fun getAll(startDate: Long, endDate: Long): Flow<List<Transaction>> {
        return flow { emit(spends.toList()) }
    }

    override suspend fun getById(uid: Int): Transaction? {
        return spends.firstOrNull { it.uid == uid }
    }

    override suspend fun getAllNow(): List<Transaction> {
        return spends.toList()
    }

    override suspend fun getRecentNow(limit: Int): List<Transaction> {
        return spends.sortedByDescending { it.date.time }.take(limit.coerceAtLeast(0))
    }

    override suspend fun getAllNow(type: TransactionType, startDate: Long, endDate: Long): List<Transaction> {
        return spends.filter {
            it.type == type && it.date.time in startDate..endDate
        }
    }

    override suspend fun getAllNowInRange(startDate: Long, endDate: Long): List<Transaction> {
        return spends.filter { it.date.time in startDate..endDate }
    }

    override fun getUncategorizedCount(): Flow<Int> {
        return flow {
            emit(spends.count { it.type == TransactionType.SPENT && it.category.isNullOrBlank() })
        }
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

    override suspend fun deleteByIdHard(uid: Int): Int {
        val before = spends.size
        spends.removeIf { it.uid == uid }
        return before - spends.size
    }

    override suspend fun updateCategory(uid: Int, category: String?, source: com.danilkinkin.buckwheat.data.entities.CategorySource?) {
        val index = spends.indexOfFirst { it.uid == uid }
        if (index >= 0) {
            spends[index] = spends[index].copy(category = category, categorySource = source)
        }
    }

    override suspend fun deleteAll() {
        spends.clear()
    }

    override suspend fun deleteAllAndInsert(vararg transaction: Transaction) {
        deleteAll()
        insert(*transaction)
    }

    override suspend fun searchByComment(query: String, limit: Int): List<Transaction> =
        spends.filter { it.comment.contains(query, ignoreCase = true) }
            .sortedByDescending { it.date.time }
            .take(limit.coerceAtLeast(0))

    override suspend fun countByComment(query: String): Int =
        spends.count { it.comment.contains(query, ignoreCase = true) }

    override suspend fun sumSpentByComment(query: String): java.math.BigDecimal =
        spends.filter {
            it.type == TransactionType.SPENT && it.comment.contains(query, ignoreCase = true)
        }.fold(java.math.BigDecimal.ZERO) { acc, tx -> acc + tx.value }

    override suspend fun countAllNow(): Int = spends.size 
 
    override suspend fun lastIncomeDateMillis(): Long? = 
        spends.filter { it.type == TransactionType.INCOME && !it.isBudgetMarker } 
            .maxOfOrNull { it.date.time } 
 
    override suspend fun sumByTypeNow(type: TransactionType): java.math.BigDecimal =
        spends.filter { it.type == type && !it.isBudgetMarker }
            .fold(java.math.BigDecimal.ZERO) { acc, tx -> acc + tx.value }

    override suspend fun accountMoneyTotalsNow(): List<AccountMoneyTotal> =
        spends.filter { !it.isBudgetMarker }
            .groupBy { Triple(it.accountId, it.toAccountId, it.type.name) }
            .map { (key, rows) ->
                AccountMoneyTotal(
                    accountId = key.first,
                    toAccountId = key.second,
                    type = key.third,
                    total = rows.fold(java.math.BigDecimal.ZERO) { acc, tx -> acc + tx.value },
                )
            }
}
