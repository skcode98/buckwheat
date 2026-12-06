package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Date

enum class AgentArtifactKind {
    CHART,
    TABLE,
}

// A chart/table attached to an assistant message (plan §8/§9). Only the validated spec JSON
// is persisted; PNGs are rendered on demand and shared through the cache, never stored here.
@Entity(
    tableName = "agent_artifacts",
    foreignKeys = [
        ForeignKey(
            entity = AgentMessage::class,
            parentColumns = ["id"],
            childColumns = ["message_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["message_id"])],
)
data class AgentArtifact(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,

    @ColumnInfo(name = "message_id")
    val messageId: Long,

    @ColumnInfo(name = "kind")
    val kind: AgentArtifactKind,

    @ColumnInfo(name = "spec_json")
    val specJson: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Date = Date(),
)
