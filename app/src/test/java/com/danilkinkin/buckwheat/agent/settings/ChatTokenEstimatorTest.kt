package com.danilkinkin.buckwheat.agent.settings

import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatTokenEstimatorTest {

    private fun message(id: Long, role: AgentMessageRole, text: String) = AgentMessage(
        id = id,
        conversationId = 1,
        role = role,
        content = text,
    )

    @Test
    fun estimatesFourCharsPerTokenRoundingUp() {
        assertEquals(0, ChatTokenEstimator.estimateTokens(""))
        assertEquals(1, ChatTokenEstimator.estimateTokens("abcd"))
        assertEquals(2, ChatTokenEstimator.estimateTokens("abcde"))
    }

    @Test
    fun contextCapFollowsBigContextMode() {
        assertEquals(4096, ChatTokenEstimator.contextCap(false))
        assertEquals(4096, ChatTokenEstimator.contextCap(true))
    }

    @Test
    fun promptCountsTrimmedHistoryAndQuestionButNotTheAnswer() {
        val messages = listOf(
            message(1, AgentMessageRole.USER, "a".repeat(40)),
            message(2, AgentMessageRole.ASSISTANT, "b".repeat(400)),
            message(3, AgentMessageRole.USER, "c".repeat(40)),
        )
        val estimate = ChatTokenEstimator.estimate(messages)
        // 40 + min(400, 400) history + 40 question = 480 chars -> 120 tokens.
        assertEquals(120, estimate.promptTokens)
        assertEquals(100, estimate.outputTokens)
        assertEquals(4096, estimate.contextCap)
    }

    @Test
    fun historyIsTrimmedToTheLastSixTurns() {
        val history = (1L..8L).map { message(it, AgentMessageRole.USER, "x".repeat(40)) }
        val messages = history + message(9, AgentMessageRole.USER, "q".repeat(4))
        // Only the last six turns count: 6 x 40 + 4 = 244 chars -> 61 tokens.
        assertEquals(61, ChatTokenEstimator.estimate(messages).promptTokens)
    }

    @Test
    fun streamingTextWinsOverTheLastAnswer() {
        val messages = listOf(
            message(1, AgentMessageRole.USER, "hi"),
            message(2, AgentMessageRole.ASSISTANT, "x".repeat(40)),
        )
        val estimate = ChatTokenEstimator.estimate(messages, streamingText = "y".repeat(80))
        assertEquals(20, estimate.outputTokens)
    }

    @Test
    fun emptyConversationIsZeroWithTheActiveCap() {
        val estimate = ChatTokenEstimator.estimate(emptyList(), bigContext = true)
        assertEquals(0, estimate.promptTokens)
        assertEquals(0, estimate.outputTokens)
        assertEquals(4096, estimate.contextCap)
    }
}
