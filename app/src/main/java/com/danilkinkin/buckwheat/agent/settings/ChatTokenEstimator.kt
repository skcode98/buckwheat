package com.danilkinkin.buckwheat.agent.settings

import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import kotlin.math.ceil

// FR-3: display-only token estimate for the chat footer. It is explicitly an
// estimate (the real tokenizer lives in the native engine), computed from the
// in-memory message list and never persisted - no prompt or DB text is stored
// for it.
data class ChatTokenEstimate(
    val promptTokens: Int = 0,
    val outputTokens: Int = 0,
    val contextCap: Int = ChatTokenEstimator.DEFAULT_CONTEXT_CAP,
)

object ChatTokenEstimator {
    // Mirrors AgentOrchestrator's history trim so the estimate tracks what is
    // actually sent: 4 turns, 220 chars each.
    const val MAX_HISTORY_TURNS = 4
    const val MAX_HISTORY_CHARS_PER_TURN = 220
    // Common English/code average; deliberately a documented heuristic, not a
    // claim of tokenizer accuracy.
    const val CHARS_PER_TOKEN = 4.0
    const val DEFAULT_CONTEXT_CAP = 2048
    const val BIG_CONTEXT_CAP = 4096

    fun estimateChars(chars: Int): Int =
        if (chars <= 0) 0 else ceil(chars / CHARS_PER_TOKEN).toInt()

    fun estimateTokens(text: String): Int = estimateChars(text.length)

    fun contextCap(bigContext: Boolean): Int =
        if (bigContext) BIG_CONTEXT_CAP else DEFAULT_CONTEXT_CAP

    fun estimate(
        messages: List<AgentMessage>,
        streamingText: String = "",
        bigContext: Boolean = false,
    ): ChatTokenEstimate {
        val cap = contextCap(bigContext)
        val lastUserIndex = messages.indexOfLast { it.role == AgentMessageRole.USER }
        if (lastUserIndex < 0) return ChatTokenEstimate(contextCap = cap)
        val historyChars = messages
            .take(lastUserIndex)
            .filter { it.role != AgentMessageRole.SYSTEM }
            .takeLast(MAX_HISTORY_TURNS)
            .sumOf { it.content.length.coerceAtMost(MAX_HISTORY_CHARS_PER_TURN) }
        val questionChars = messages[lastUserIndex].content.length
        val lastAssistant = messages.lastOrNull { it.role == AgentMessageRole.ASSISTANT }
        val outputText = streamingText.ifBlank { lastAssistant?.content.orEmpty() }
        return ChatTokenEstimate(
            promptTokens = estimateChars(historyChars + questionChars),
            outputTokens = estimateTokens(outputText),
            contextCap = cap,
        )
    }
}
