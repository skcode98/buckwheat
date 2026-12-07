package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.danilkinkin.buckwheat.data.entities.Account
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE archived = 0 ORDER BY created_at ASC, id ASC")
    fun getAll(): Flow<List<Account>>

    @Query("SELECT * FROM accounts ORDER BY created_at ASC, id ASC")
    fun getAllIncludingArchived(): Flow<List<Account>>

    @Query("SELECT * FROM accounts ORDER BY created_at ASC, id ASC")
    suspend fun getAllNow(): List<Account>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getById(id: Long): Account?

    @Insert
    suspend fun insert(account: Account): Long

    @Insert
    suspend fun insertAll(accounts: List<Account>)

    @Update
    suspend fun update(account: Account)

    @Query("UPDATE accounts SET archived = 1 WHERE id = :id")
    suspend fun archiveById(id: Long)

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()
}
