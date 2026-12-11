package com.danilkinkin.buckwheat.agent.engine

import android.content.Context
import android.util.Log
import com.danilkinkin.buckwheat.agent.model.DeviceSupport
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
import kotlinx.coroutines.currentCoroutineContext 
import kotlinx.coroutines.ensureActive 
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    // Serializes load/unload lifecycle transitions. Generation itself does not hold
    // this lock (it would deadlock with cancel), but engine/conversation references
    // are only swapped under stateLock, and unload cancels any active conversation
    // before closing the engine — no native engine is closed under a live section
    // without first cancelling it, and two loads can never leak a second engine.
    private val lifecycleLock = Mutex()
    // Serializes generations: one native conversation at a time on the engine.
    // Overlapping sendMessageAsync calls (chat + screenshot, or a retry racing a
    // timeout) can crash the LiteRT-LM native layer and take the process down.
    private val generationMutex = Mutex()
    private val stateLock = Any()

    @Volatile private var engine: Engine? = null
    @Volatile private var loadedModelId: String? = null
    @Volatile private var loadedContextCap: Int = 0
    @Volatile private var loadedBackend: AgentBackend? = null
    @Volatile private var activeConversation: Conversation? = null

    suspend fun load(
        model: LocalModel,
        backendPreference: AgentBackend = AgentBackend.AUTO,
        bigContext: Boolean = false,
    ): EngineState = lifecycleLock.withLock {
        loadLocked(model, backendPreference, bigContext)
    }

    private suspend fun loadLocked(
        model: LocalModel,
        backendPreference: AgentBackend,
        bigContext: Boolean,
    ): EngineState {
        val support = DeviceSupport.check(context)
        if (!support.supported) {
            unloadLocked()
            return EngineState.Error(
                "This device does not meet the minimum requirements for on-device AI (Android 11+, enough RAM and free storage)."
            ).also { _state.value = it }
        }
        val contextCap = if (bigContext) {
            minOf(model.contextTokens, 4096)
        } else {
            minOf(model.contextTokens, 2048)
        }
        if (!modelStore.isInstalled(model)) {
            unloadLocked()
            return EngineState.NotDownloaded.also { _state.value = it }
        }

        val alreadyLoaded = synchronized(stateLock) {
            engine != null && loadedModelId == model.id &&
                loadedContextCap == contextCap && loadedBackend == backendPreference
        }
        if (alreadyLoaded) return _state.value

        unloadLocked()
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

                synchronized(stateLock) {
                    engine = newEngine
                    loadedModelId = model.id
                    loadedContextCap = contextCap
                    loadedBackend = backendPreference
                }
                EngineState.Ready(
                    modelId = model.id,
                    loadMillis = System.currentTimeMillis() - started,
                    backend = backendPreference,
                ).also { _state.value = it }
            } catch (e: Throwable) {
                Log.e(TAG, "Engine failed to load ${model.id}", e)
                unloadLocked()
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
        temperature: Double = 0.3,
    ): Flow<GenerationChunk> = flow {
        val safeQuestion = question.take(MAX_QUESTION_CHARS)
        generationMutex.withLock {
        val eng = synchronized(stateLock) { engine } ?: throw IllegalStateException("Model is not loaded")
        val safeSystem = systemInstruction.take(MAX_SYSTEM_CHARS)
        val conversation = eng.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(safeSystem),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = temperature),
                maxOutputToken = maxOutputTokens,
                thinkingConfig = ThinkingConfig(
                    enableThinking = enableThinking,
                    thinkingTokenBudget = if (enableThinking) -1 else 0,
                ),
            ),
        )
        synchronized(stateLock) { activeConversation = conversation }
        var completed = false
        try {
            var accumulated = ""
            var seen = 0
            conversation.sendMessageAsync(safeQuestion).collect { message ->
                currentCoroutineContext().ensureActive()
                if (seen++ % 16 == 0) {
                    Log.d(
                        TAG,
                        "msg role=${message.role} parts=${message.contents.contents.size} " +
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
            completed = true
        } finally {
            synchronized(stateLock) {
                if (activeConversation === conversation) activeConversation = null
            }
            // Incomplete (cancel / timeout / Stop): cancel the native generation
            // BEFORE closing, otherwise close races a live generation in JNI.
            if (!completed) runCatching { conversation.cancelProcess() }
            runCatching { conversation.close() }
        }
        }
    }.flowOn(Dispatchers.Default)

    fun cancel() {
        val conversation = synchronized(stateLock) { activeConversation }
        runCatching { conversation?.cancelProcess() }
    }

    suspend fun unload() {
        lifecycleLock.withLock { unloadLocked() }
    }

    // Caller must hold lifecycleLock (load path) or go through unload().
    private fun unloadLocked() {
        val conversationToCancel: Conversation?
        val engineToClose: Engine?
        synchronized(stateLock) {
            conversationToCancel = activeConversation
            engineToClose = engine
            activeConversation = null
            engine = null
            loadedModelId = null
            loadedContextCap = 0
            loadedBackend = null
        }
        // Cancel first so an in-flight generation unwinds before the native engine
        // closes under it.
        runCatching { conversationToCancel?.cancelProcess() }
        runCatching { conversationToCancel?.close() }
        runCatching { engineToClose?.close() }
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
        const val MAX_QUESTION_CHARS = 2_000
        const val MAX_SYSTEM_CHARS = 8_000
    }
}
