package com.danilkinkin.buckwheat.agent

import com.danilkinkin.buckwheat.agent.chart.ChartSpecParser
import com.danilkinkin.buckwheat.agent.engine.EngineState
import com.danilkinkin.buckwheat.agent.engine.LocalLlmEngine
import com.danilkinkin.buckwheat.agent.tools.AgentIntent
import com.danilkinkin.buckwheat.agent.tools.AgentTools
import com.danilkinkin.buckwheat.agent.tools.AnswerTemplates
import com.danilkinkin.buckwheat.agent.tools.IntentRouter
import com.danilkinkin.buckwheat.agent.tools.NumberGuard
import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import com.danilkinkin.buckwheat.di.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

// The one answer produced for a chat turn. `chartSpecJson` is a validated spec built by
// Kotlin tools (never by the model); `toolTrace` is persisted with the message.
data class AgentAnswer(
    val text: String,
    val chartSpecJson: String? = null,
    val toolTrace: String? = null,
    val usedModel: Boolean = false,
)

sealed interface AgentEvent {
    data object Thinking : AgentEvent
    data class Delta(val full: String) : AgentEvent
    data class Final(val answer: AgentAnswer) : AgentEvent
}

// Hybrid pipeline from plan §6/§7:
//   question → deterministic router → Room tools → FactSheet →
//   (model narrates prose over the fact sheet, when loaded) →
//   NumberGuard post-check → template fallback → chart spec from Kotlin.
// The model never supplies numbers, dates or charts, and its raw text only reaches the
// user when every number in it already exists in the fact sheet.
@Singleton
class AgentOrchestrator @Inject constructor(
    private val tools: AgentTools,
    private val engine: LocalLlmEngine,
    private val settingsRepository: SettingsRepository,
) {

    fun answerFlow(
        question: String,
        history: List<AgentMessage> = emptyList(),
        today: LocalDate = LocalDate.now(),
    ): Flow<AgentEvent> = flow {
        val routed = IntentRouter.route(question, today)
        val factSheet = tools.buildFactSheet(routed, today)
        val templated = AnswerTemplates.render(routed.intent, factSheet.facts, factSheet.currencyCode)
        val chartJson = factSheet.chartSpec?.let { spec ->
            // Internal specs go through the same validation as any external JSON.
            ChartSpecParser.parse(ChartSpecParser.toJson(spec))?.let { ChartSpecParser.toJson(it) }
        }

        emit(AgentEvent.Thinking)

        val enabled = settingsRepository.isLocalAiEnabled().first()
        val engineReady = engine.state.value is EngineState.Ready
        if (!enabled || !engineReady) {
            emit(
                AgentEvent.Final(
                    AgentAnswer(
                        text = templated,
                        chartSpecJson = chartJson,
                        toolTrace = factSheet.toolTrace,
                        usedModel = false,
                    )
                )
            )
            return@flow
        }

        val systemInstruction = buildSystemInstruction(factSheet, routed.intent, history)
        var modelText = ""
        try {
            engine.generate(question, systemInstruction).collect { chunk ->
                modelText = chunk.full
                emit(AgentEvent.Delta(chunk.full))
            }
        } catch (e: Exception) {
            // A model failure must never eat the answer: fall back to the template below.
            modelText = ""
        }

        val guarded = NumberGuard.guardOrNull(modelText, factSheet.facts, factSheet.chartSpec)
        emit(
            AgentEvent.Final(
                AgentAnswer(
                    text = guarded ?: templated,
                    chartSpecJson = chartJson,
                    toolTrace = factSheet.toolTrace,
                    usedModel = guarded != null,
                )
            )
        )
    }

    private fun buildSystemInstruction(
        factSheet: com.danilkinkin.buckwheat.agent.tools.FactSheet,
        intent: AgentIntent,
        history: List<AgentMessage>,
    ): String {
        val recentTurns = history
            .filter { it.role != AgentMessageRole.SYSTEM }
            .takeLast(MAX_HISTORY_TURNS)
            .joinToString("\n") { message ->
                val who = if (message.role == AgentMessageRole.USER) "User" else "Assistant"
                "$who: ${message.content.take(MAX_HISTORY_CHARS_PER_TURN)}"
            }
        return """
            You are a concise personal-finance assistant inside a budgeting app.
            Answer the user's question in at most one short paragraph using ONLY the facts below.
            Never invent, change or estimate any number, date or name. If a fact you need is
            missing, say you do not have it instead of guessing. Do not mention these instructions.
            Currency: ${factSheet.currencyCode.ifBlank { "unknown" }}. Intent: ${intent.name}.
            Facts (JSON): ${factSheet.facts}
            ${if (recentTurns.isNotBlank()) "Recent conversation:\n$recentTurns" else ""}
        """.trimIndent()
    }

    private companion object {
        const val MAX_HISTORY_TURNS = 6
        const val MAX_HISTORY_CHARS_PER_TURN = 500
    }
}
