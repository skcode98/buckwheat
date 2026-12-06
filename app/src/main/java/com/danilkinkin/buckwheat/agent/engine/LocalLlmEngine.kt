package com.danilkinkin.buckwheat.agent.engine

import android.content.Context
import android.util.Log
import com.danilkinkin.buckwheat.agent.model.LocalModel
import com.danilkinkin.buckwheat.agent.model.ModelStore
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

// Which LiteRT-LM backend to use. AUTO stays on CPU on purpose: the GPU path is experimental on
// this release and a driver crash takes the whole process down, so GPU is an explicit opt-in.
enum class AgentBackend {
    AUTO,
    CPU,
    GPU,
}

sealed interface EngineState {
    // No model file on disk yet.
    data object NotDownloaded : EngineState

    // Installed but not loaded into memory.
    data object Idle : EngineState

    data class Loading(val modelId: String) : EngineState

    data class Ready(val modelId: String, val loadMillis: Long, val backend: AgentBackend) : EngineState

    data class Error(val message: String) : EngineState
}

// One chunk of a streamed answer. `full` is the answer so far, so the UI can either replace its
// text with it or append `delta`.
data class GenerationChunk(
    val delta: String,
    val full: String,
)

@Singleton
class LocalLlmEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelStore: ModelStore,
) {
    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    val state = _state.asStateFlow()

    private var engine: Engine? = null
    private var loadedModelId: String? = null
    private var loadedContextCap: Int = 0
    private var activeConversation: Conversation? = null

    suspend fun load(
        model: LocalModel,
        backendPreference: AgentBackend = AgentBackend.AUTO,
        bigContext: Boolean = false,
    ): EngineState {
        val contextCap = if (bigContext) {
            minOf(model.contextTokens, 4096)
        } else {
            minOf(model.contextTokens, 2048)
        }
        if (!modelStore.isInstalled(model)) {
            unload()
            return EngineState.NotDownloaded.also { _state.value = it }
        }

        if (engine != null && loadedModelId == model.id && loadedContextCap == contextCap) return _state.value

        unload()
        _state.value = EngineState.Loading(model.id)

        val started = System.currentTimeMillis()
        return withContext(Dispatchers.Default) {
            try {
                Engine.setNativeMinLogSeverity(LogSeverity.ERROR)
                // The native engine rejects the load when the cache directory is missing, and it
                // does not create it itself.
                val cacheDir = modelStore.engineCacheDir
                val cacheReady = cacheDir.isDirectory || cacheDir.mkdirs()
                Log.i(
                    TAG,
                    "cacheDir=${cacheDir.absolutePath} ready=$cacheReady " +
                        "exists=${cacheDir.exists()} writable=${cacheDir.canWrite()}",
                )
                val config = EngineConfig(
                    modelPath = modelStore.fileFor(model).absolutePath,
                    backend = backendPreference.toBackend(),
                    // Cap the runtime context (plan §5: 2048 by default, 4096 only when the
                    // user enables bigger-context mode on a larger device) even for models
                    // that advertise more: the chat trims history to the last 6 turns, and a
                    // smaller KV cache keeps memory/latency safe on 6 GB devices.
                    maxNumTokens = contextCap,
                    cacheDir = cacheDir.absolutePath,
                )
                val newEngine = Engine(config)
                newEngine.initialize()

                engine = newEngine
                loadedModelId = model.id
                loadedContextCap = contextCap
                EngineState.Ready(
                    modelId = model.id,
                    loadMillis = System.currentTimeMillis() - started,
                    backend = backendPreference,
                ).also { _state.value = it }
            } catch (e: Throwable) {
                Log.e(TAG, "Engine failed to load ${model.id}", e)
                unload()
                EngineState.Error(e.message ?: e::class.java.simpleName).also { _state.value = it }
            }
        }
    }

    // Streams one answer. A conversation is created per call and always closed, because reusing
    // one across turns leaks recurrent state on the current LiteRT-LM release.
    fun generate(
        question: String,
        systemInstruction: String,
        maxOutputTokens: Int = DEFAULT_MAX_OUTPUT_TOKENS,
        // Qwen3.5 spends part of a small output budget on reasoning tokens by default. Chat
        // answers here are one short paragraph over an already-computed fact sheet, so
        // thinking is off unless a caller asks for it.
        enableThinking: Boolean = false,
    ): Flow<GenerationChunk> = flow {
        val eng = engine ?: error("Model is not loaded")
        val conversation = eng.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(systemInstruction),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.3),
                maxOutputToken = maxOutputTokens,
                thinkingConfig = ThinkingConfig(
                    enableThinking = enableThinking,
                    thinkingTokenBudget = if (enableThinking) -1 else 0,
                ),
            ),
        )
        activeConversation = conversation
        try {
            var accumulated = ""
            var seen = 0
            conversation.sendMessageAsync(question).collect { message ->
                if (seen++ % 16 == 0) {
                    Log.d(
                        TAG,
                        "msg role=${message.role} " +
                            "contents=${message.contents.contents.map { it::class.java.simpleName }} " +
                            "channels=${message.channels.mapValues { it.value.length }} " +
                            "tools=${message.toolCalls.size}",
                    )
                }
                val text = message.text()
                if (text.isEmpty()) return@collect

                val previous = accumulated
                val delta = when {
                    text == previous -> ""
                    text.startsWith(previous) -> text.substring(previous.length)
                    else -> text
                }
                accumulated = if (text.startsWith(previous)) text else previous + text
                if (delta.isNotEmpty()) emit(GenerationChunk(delta = delta, full = accumulated))
            }
        } finally {
            activeConversation = null
            runCatching { conversation.close() }
        }
    }.flowOn(Dispatchers.Default)

    fun cancel() {
        runCatching { activeConversation?.cancelProcess() }
    }

    fun unload() {
        runCatching { activeConversation?.close() }
        activeConversation = null
        runCatching { engine?.close() }
        engine = null
        loadedModelId = null
        loadedContextCap = 0
        if (_state.value !is EngineState.Error) _state.value = EngineState.Idle
    }

    private fun Message.text(): String = contents.contents
        .filterIsInstance<Content.Text>()
        .joinToString(separator = "") { it.text }

    private fun AgentBackend.toBackend(): Backend = when (this) {
        AgentBackend.AUTO, AgentBackend.CPU -> Backend.CPU()
        AgentBackend.GPU -> Backend.GPU()
    }

    private companion object {
        const val TAG = "LocalLlmEngine"
        const val DEFAULT_MAX_OUTPUT_TOKENS = 512
    }
}
