package com.danilkinkin.buckwheat.di

import com.danilkinkin.buckwheat.data.entities.AgentArtifactKind
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import com.danilkinkin.buckwheat.data.entities.AgentMessageStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtifactKindTest {
    @Test
    fun legacyConversationReadsRolesAndCompletedTurns() {
        val converters = RoomConverters()
        for (role in AgentMessageRole.entries) {
            assertEquals(role, converters.stringToMessageRole(role.name.lowercase()))
            assertEquals(role.name, converters.messageRoleToString(role))
        }
        assertEquals(AgentMessageStatus.DONE, converters.stringToMessageStatus("complete"))
        for (status in AgentMessageStatus.entries) {
            assertEquals(status, converters.stringToMessageStatus(status.name.lowercase()))
            assertEquals(status.name, converters.messageStatusToString(status))
        }
    }

    @Test
    fun legacyKindsReadWithoutChangingCanonicalWrites() {
        val converters = RoomConverters()
        for (kind in AgentArtifactKind.entries) {
            assertEquals(kind, converters.stringToArtifactKind(kind.name.lowercase()))
            assertEquals(kind, converters.stringToArtifactKind(kind.name))
            assertEquals(kind.name, converters.artifactKindToString(kind))
        }
    }
}
