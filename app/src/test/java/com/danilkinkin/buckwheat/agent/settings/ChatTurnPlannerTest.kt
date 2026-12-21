package com.danilkinkin.buckwheat.agent.settings

import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import com.danilkinkin.buckwheat.data.entities.AgentMessageStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTurnPlannerTest {

    private fun message(
        id: Long,
        role: AgentMessageRole,
        status: AgentMessageStatus = AgentMessageStatus.DONE,
    ) = AgentMessage(
        id = id,
        conversationId = 1,
        role = role,
        content = "message $id",
        status = status,
    )

    @Test
    fun regenerateReplacesTheAnswerAndNeverDuplicatesTheUserBubble() {
        val messages = listOf(
            message(1, AgentMessageRole.USER),
            message(2, AgentMessageRole.ASSISTANT),
            message(3, AgentMessageRole.USER),
            message(4, AgentMessageRole.ASSISTANT),
        )
        val plan = ChatTurnPlanner.planRegenerate(messages)!!
        assertEquals(3L, plan.userMessage.id)
        assertEquals(listOf(1L, 2L), plan.history.map { it.id })
        assertEquals(listOf(4L), plan.messagesToDelete.map { it.id })
    }

    @Test
    fun regenerateFailsWithoutAUserTurn() {
        assertNull(ChatTurnPlanner.planRegenerate(emptyList()))
        assertNull(ChatTurnPlanner.planRegenerate(listOf(message(1, AgentMessageRole.ASSISTANT))))
    }

    @Test
    fun editDeletesOnlyWhatFollowsTheEditedMessage() {
        val messages = listOf(
            message(1, AgentMessageRole.USER),
            message(2, AgentMessageRole.ASSISTANT),
            message(3, AgentMessageRole.USER),
            message(4, AgentMessageRole.ASSISTANT),
        )
        val plan = ChatTurnPlanner.planEdit(messages, 3)!!
        assertEquals(3L, plan.userMessage.id)
        assertEquals(listOf(1L, 2L), plan.history.map { it.id })
        assertEquals(listOf(4L), plan.messagesToDelete.map { it.id })
    }

    @Test
    fun editRejectsAssistantTargetsAndUnknownIds() {
        val messages = listOf(
            message(1, AgentMessageRole.USER),
            message(2, AgentMessageRole.ASSISTANT),
        )
        assertNull(ChatTurnPlanner.planEdit(messages, 2))
        assertNull(ChatTurnPlanner.planEdit(messages, 99))
    }

    @Test
    fun retryKeepsACancelledPartialButDropsFailedRows() {
        val messages = listOf(
            message(1, AgentMessageRole.USER),
            message(2, AgentMessageRole.ASSISTANT, AgentMessageStatus.CANCELLED),
            message(3, AgentMessageRole.ASSISTANT, AgentMessageStatus.FAILED),
        )
        val plan = ChatTurnPlanner.planRetry(messages)!!
        assertEquals(listOf(3L), plan.messagesToDelete.map { it.id })
    }

    @Test
    fun retryAfterARejectedAnswerHasNothingToDelete() {
        val plan = ChatTurnPlanner.planRetry(listOf(message(1, AgentMessageRole.USER)))!!
        assertTrue(plan.messagesToDelete.isEmpty())
        assertEquals(1L, plan.userMessage.id)
    }
}
