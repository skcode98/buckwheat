package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.danilkinkin.buckwheat.data.entities.BalanceSnapshot
import kotlinx.coroutines.flow.Flow

@Dao
interface BalanceSnapshotDao {
    @Query("SELECT * FROM balance_snapshots WHERE account_id = :accountId ORDER BY snapshot_date DESC, id DESC")
    fun forAccount(accountId: Long): Flow<List<BalanceSnapshot>>

    @Query("SELECT * FROM balance_snapshots ORDER BY snapshot_date DESC, id DESC")
    fun getAll(): Flow<List<BalanceSnapshot>>

    @Query("SELECT * FROM balance_snapshots")
    suspend fun getAllNow(): List<BalanceSnapshot>

    @Insert
    suspend fun insert(snapshot: BalanceSnapshot): Long

    @Insert
    suspend fun insertAll(snapshots: List<BalanceSnapshot>)

    @Query("DELETE FROM balance_snapshots WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM balance_snapshots WHERE account_id = :accountId")
    suspend fun deleteForAccount(accountId: Long)

    @Query("DELETE FROM balance_snapshots")
    suspend fun deleteAll()
}
