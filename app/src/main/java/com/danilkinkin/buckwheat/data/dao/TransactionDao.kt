package com.danilkinkin.buckwheat.data.dao

import kotlinx.coroutines.flow.Flow
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction as RoomTransaction
import androidx.room.Update
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY date ASC")
    fun getAll(): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE type = :type ORDER BY date ASC")
    fun getAll(type: TransactionType): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE type = :type AND date >= :startDate AND date <= :endDate ORDER BY date ASC")
    fun getAll(type: TransactionType, startDate: Long, endDate: Long): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE date >= :startDate AND date <= :endDate ORDER BY date ASC")
    fun getAll(startDate: Long, endDate: Long): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE uid = :uid")
    suspend fun getById(uid: Int): Transaction?

    @Query("SELECT * FROM transactions")
    suspend fun getAllNow(): List<Transaction>

    @Query("SELECT * FROM transactions WHERE type = :type AND date >= :startDate AND date <= :endDate ORDER BY date ASC")
    suspend fun getAllNow(type: TransactionType, startDate: Long, endDate: Long): List<Transaction>

    @Query("SELECT * FROM transactions WHERE date >= :startDate AND date <= :endDate ORDER BY date ASC")
    suspend fun getAllNowInRange(startDate: Long, endDate: Long): List<Transaction>

    @Query("SELECT COUNT(*) FROM transactions WHERE type = 'SPENT' AND (category IS NULL OR category = '')")
    fun getUncategorizedCount(): Flow<Int>

    // Case-insensitive substring search over comments (SQLite LIKE is ASCII-insensitive).
    // Callers must escape %, _ and \ in [query] and the SQL uses ESCAPE '\'.
    @Query("SELECT * FROM transactions WHERE comment LIKE '%' || :query || '%' ESCAPE '\\' ORDER BY date DESC LIMIT :limit")
    suspend fun searchByComment(query: String, limit: Int): List<Transaction>

    @Query("SELECT COUNT(*) FROM transactions WHERE comment LIKE '%' || :query || '%' ESCAPE '\\'")
    suspend fun countByComment(query: String): Int

    // Total spend across ALL matches (the search page itself is capped), so merchant
    // questions ("how much at X?") report the true total, not the first page's sum.
    @Query("SELECT COALESCE(SUM(value), 0) FROM transactions WHERE type = 'SPENT' AND comment LIKE '%' || :query || '%' ESCAPE '\\'")
    suspend fun sumSpentByComment(query: String): BigDecimal

    @Insert
    suspend fun insert(vararg transaction: Transaction)

    @Insert
    suspend fun insertAll(transactions: List<Transaction>)

    @Update(entity = Transaction::class, onConflict = OnConflictStrategy.REPLACE)
    suspend fun update(vararg transaction: Transaction)

    @Query("DELETE FROM transactions WHERE uid = :uid")
    suspend fun deleteById(uid: Int): Int

    @Query("UPDATE transactions SET category = :category WHERE uid = :uid")
    suspend fun updateCategory(uid: Int, category: String?)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()

    @RoomTransaction
    suspend fun deleteAllAndInsert(vararg transaction: Transaction) {
        deleteAll()
        insert(*transaction)
    }

    // Bulk delete in ONE Room transaction: a kill mid-loop can no longer leave a
    // half-deleted selection.
    @RoomTransaction
    suspend fun deleteByUids(uids: List<Int>) {
        uids.forEach { deleteById(it) }
    }

    @RoomTransaction
    suspend fun updateCategoryForUids(uids: List<Int>, category: String?) {
        uids.forEach { updateCategory(it, category) }
    }
}
