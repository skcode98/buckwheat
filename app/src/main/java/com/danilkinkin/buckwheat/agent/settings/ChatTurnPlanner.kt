package com.danilkinkin.buckwheat.agent.settings

import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import com.danilkinkin.buckwheat.data.entities.AgentMessageStatus

// What a regenerate/edit/retry tap must do: which user turn to re-run, the
// history to send with it (everything BEFORE that turn, so the question is not
// duplicated in the prompt), and exactly which messages to delete first.
data class TurnRerunPlan(
    val userMessage: AgentMessage,
    val history: List<AgentMessage>,
    val messagesToDelete: List<AgentMessage>,
)

// Pure planning for FR-1/FR-2 so the ordering rules (no duplicate user bubble,
// no orphan assistant rows, no chart outliving its answer) are unit-tested on
// the JVM instead of only through the ViewModel.
object ChatTurnPlanner {

    // Regenerate: re-run the last user question and replace everything after it.
    fun planRegenerate(messages: List<AgentMessage>): TurnRerunPlan? {
        val index = messages.indexOfLast { it.role == AgentMessageRole.USER }
        if (index < 0) return null
        return TurnRerunPlan(
            userMessage = messages[index],
            history = messages.take(index),
            messagesToDelete = messages.drop(index + 1),
        )
    }

    // Edit/resend: the edited user message stays (its text is updated by the
    // caller), everything after it is deleted and re-asked.
    fun planEdit(messages: List<AgentMessage>, messageId: Long): TurnRerunPlan? {
        val index = messages.indexOfFirst {
            it.id == messageId && it.role == AgentMessageRole.USER
        }
        if (index < 0) return null
        return TurnRerunPlan(
            userMessage = messages[index],
            history = messages.take(index),
            messagesToDelete = messages.drop(index + 1),
        )
    }

    // Retry: like regenerate, but a cancelled run's partial answer is kept
    // (Stop already promised the user that partial stays). Failed partials are
    // replaced so the retry cannot stack a second bubble on the same turn.
    fun planRetry(messages: List<AgentMessage>): TurnRerunPlan? =
        planRegenerate(messages)?.let { plan ->
            plan.copy(
                messagesToDelete = plan.messagesToDelete
                    .filterNot { it.status == AgentMessageStatus.CANCELLED },
            )
        }
}
