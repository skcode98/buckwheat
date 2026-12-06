package com.danilkinkin.buckwheat.data.dao

import kotlinx.coroutines.flow.Flow
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.danilkinkin.buckwheat.data.entities.ChatMessage

@Dao
interface ChatDao {
    @Insert
    suspend fun insert(message: ChatMessage)

    @Insert
    suspend fun insertAll(messages: List<ChatMessage>)

    @Query("SELECT * FROM chat_messages ORDER BY date ASC")
    fun getAll(): Flow<List<ChatMessage>>

    @Query("SELECT * FROM chat_messages WHERE role = :role ORDER BY date ASC")
    fun getByRole(role: String): Flow<List<ChatMessage>>

    @Query("DELETE FROM chat_messages")
    suspend fun deleteAll()

    @Query("DELETE FROM chat_messages WHERE id = :id")
    suspend fun deleteById(id: Int)
}