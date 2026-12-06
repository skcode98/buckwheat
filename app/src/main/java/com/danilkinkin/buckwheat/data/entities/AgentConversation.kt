package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.Date

// One agent chat thread (plan §8). Messages hang off it with a cascading foreign key, so
// deleting a conversation removes its messages and chart artifacts in one statement.
@Entity(tableName = "agent_conversations")
data class AgentConversation(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Date = Date(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Date = Date(),

    @ColumnInfo(name = "pinned")
    val pinned: Boolean = false,

    @ColumnInfo(name = "archived")
    val archived: Boolean = false,

    // Model that produced the answers in this thread; null for deterministic-only answers.
    @ColumnInfo(name = "model_id")
    val modelId: String? = null,
)
