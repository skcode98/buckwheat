package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface AgentMessageDao {
    @Query("SELECT * FROM agent_messages WHERE conversation_id = :conversationId ORDER BY created_at ASC, id ASC")
    fun observeForConversation(conversationId: Long): Flow<List<AgentMessage>>

    @Query("SELECT * FROM agent_messages WHERE conversation_id = :conversationId ORDER BY created_at ASC, id ASC")
    suspend fun getForConversation(conversationId: Long): List<AgentMessage>

    @Query("SELECT * FROM agent_messages WHERE id = :id")
    suspend fun getByIdNow(id: Long): AgentMessage?

    @Query("SELECT COUNT(*) FROM agent_messages WHERE conversation_id = :conversationId")
    suspend fun countForConversation(conversationId: Long): Int

    @Query("SELECT * FROM agent_messages ORDER BY id ASC")
    suspend fun getAllNow(): List<AgentMessage>

    @Insert
    suspend fun insert(message: AgentMessage): Long

    @Insert
    suspend fun insertAll(messages: List<AgentMessage>)

    @Update
    suspend fun update(message: AgentMessage)

    @Query("UPDATE agent_messages SET status = :status, content = :content WHERE id = :id")
    suspend fun updateStatusAndContent(id: Long, status: AgentMessageStatus, content: String)

    @Query("UPDATE agent_messages SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: AgentMessageStatus)

    @Query("DELETE FROM agent_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    // Regenerate/edit-resend deletes exactly the planned rows; the artifact
    // foreign key cascades so charts never outlive their answer.
    @Query("DELETE FROM agent_messages WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("UPDATE agent_messages SET content = :content WHERE id = :id")
    suspend fun updateContent(id: Long, content: String)

    @Query("DELETE FROM agent_messages WHERE conversation_id = :conversationId")
    suspend fun deleteForConversation(conversationId: Long)

    @Query("DELETE FROM agent_messages")
    suspend fun deleteAll()
}
