package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Date

enum class AgentMessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
}

enum class AgentMessageStatus {
    PENDING,
    STREAMING,
    DONE,
    FAILED,
    CANCELLED,
}

// One chat turn (plan §8). `toolTrace` keeps the JSON of the deterministic tools that
// produced the answer so the UI can show which numbers were supplied by Kotlin.
@Entity(
    tableName = "agent_messages",
    foreignKeys = [
        ForeignKey(
            entity = AgentConversation::class,
            parentColumns = ["id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["conversation_id", "created_at"])],
)
data class AgentMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,

    @ColumnInfo(name = "conversation_id")
    val conversationId: Long,

    @ColumnInfo(name = "role")
    val role: AgentMessageRole,

    @ColumnInfo(name = "content")
    val content: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Date = Date(),

    @ColumnInfo(name = "status")
    val status: AgentMessageStatus = AgentMessageStatus.DONE,

    @ColumnInfo(name = "tool_trace")
    val toolTrace: String? = null,

    @ColumnInfo(name = "token_count")
    val tokenCount: Int? = null,
)
