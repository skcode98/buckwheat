package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.danilkinkin.buckwheat.data.entities.AgentConversation
import kotlinx.coroutines.flow.Flow
import java.util.Date

// Conversation list queries for the agent chat (plan §8): pinned first, then most recent.
@Dao
interface AgentConversationDao {
    @Query("SELECT * FROM agent_conversations WHERE archived = 0 ORDER BY pinned DESC, updated_at DESC, id DESC")
    fun observeActive(): Flow<List<AgentConversation>>

    @Query("SELECT * FROM agent_conversations WHERE archived = 1 ORDER BY updated_at DESC, id DESC")
    fun observeArchived(): Flow<List<AgentConversation>>

    @Query("SELECT * FROM agent_conversations WHERE id = :id")
    fun observeById(id: Long): Flow<AgentConversation?>

    @Query("SELECT * FROM agent_conversations WHERE id = :id")
    suspend fun getByIdNow(id: Long): AgentConversation?

    @Query("SELECT * FROM agent_conversations ORDER BY updated_at DESC, id DESC LIMIT 1")
    suspend fun getMostRecentNow(): AgentConversation?

    @Query("SELECT * FROM agent_conversations ORDER BY id ASC")
    suspend fun getAllNow(): List<AgentConversation>

    @Insert
    suspend fun insert(conversation: AgentConversation): Long

    @Insert
    suspend fun insertAll(conversations: List<AgentConversation>)

    @Update
    suspend fun update(conversation: AgentConversation)

    @Query("UPDATE agent_conversations SET title = :title, updated_at = :now WHERE id = :id")
    suspend fun rename(id: Long, title: String, now: Date = Date())

    @Query("UPDATE agent_conversations SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("UPDATE agent_conversations SET archived = :archived, updated_at = :now WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean, now: Date = Date())

    @Query("UPDATE agent_conversations SET updated_at = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Date = Date())

    @Query("UPDATE agent_conversations SET model_id = :modelId WHERE id = :id")
    suspend fun setModelId(id: Long, modelId: String?)

    @Query("DELETE FROM agent_conversations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM agent_conversations")
    suspend fun deleteAll()
}
