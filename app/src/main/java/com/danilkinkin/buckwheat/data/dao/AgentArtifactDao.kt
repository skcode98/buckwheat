package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.danilkinkin.buckwheat.data.entities.AgentArtifact
import kotlinx.coroutines.flow.Flow

@Dao
interface AgentArtifactDao {
    @Query("SELECT * FROM agent_artifacts WHERE message_id = :messageId ORDER BY id ASC")
    fun observeForMessage(messageId: Long): Flow<List<AgentArtifact>>

    @Query("SELECT * FROM agent_artifacts WHERE message_id = :messageId ORDER BY id ASC")
    suspend fun getForMessage(messageId: Long): List<AgentArtifact>

    @Query(
        "SELECT * FROM agent_artifacts WHERE message_id IN " +
            "(SELECT id FROM agent_messages WHERE conversation_id = :conversationId) ORDER BY id ASC"
    )
    suspend fun getForConversation(conversationId: Long): List<AgentArtifact>

    @Query("SELECT * FROM agent_artifacts WHERE id = :id")
    suspend fun getByIdNow(id: Long): AgentArtifact?

    @Query("SELECT * FROM agent_artifacts ORDER BY id ASC")
    suspend fun getAllNow(): List<AgentArtifact>

    @Insert
    suspend fun insert(artifact: AgentArtifact): Long

    @Insert
    suspend fun insertAll(artifacts: List<AgentArtifact>)

    @Query("DELETE FROM agent_artifacts WHERE message_id = :messageId")
    suspend fun deleteForMessage(messageId: Long)

    @Query("DELETE FROM agent_artifacts")
    suspend fun deleteAll()
}
