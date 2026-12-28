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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers 
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext 
import kotlinx.coroutines.ensureActive 
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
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

    private val sessions = ModelSessionGate()
    private val stateLock = Any()

    // Idle unload (FR-6): a generation increments the counter, so the timer
    // reschedules instead of closing the engine mid-answer.
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val generationsInFlight = AtomicInteger(0)
    private val idleUnload = IdleModelUnload(
        scope = engineScope,
        idleTimeoutMs = DEFAULT_IDLE_TIMEOUT_MS,
        isBusy = { generationsInFlight.get() > 0 },
        onIdle = { unloadIdle() },
    )

    // Configurable idle period (default 3 min); <= 0 disables automatic unload.
    fun setIdleTimeoutMs(timeoutMs: Long) {
        idleUnload.idleTimeoutMs = timeoutMs
    }

    @Volatile private var engine: Engine? = null
    @Volatile private var loadedModelId: String? = null
    @Volatile private var loadedContextCap: Int = 0
    @Volatile private var loadedBackend: AgentBackend? = null
    @Volatile private var activeConversation: Conversation? = null

    suspend fun load(
        model: LocalModel,
        backendPreference: AgentBackend = AgentBackend.AUTO,
        bigContext: Boolean = false,
    ): EngineState = withContext(Dispatchers.Default) {
        sessions.exclusive { loadLocked(model, backendPreference, bigContext) }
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
        // Use the model's full advertised window (up to 4096). bigContext is kept
        // for API compatibility; newer catalog models all advertise 4096.
        val contextCap = minOf(model.contextTokens, 4096)
        if (!modelStore.isInstalled(model) && modelStore.keepModelAfterUninstall) {
            runCatching { modelStore.restoreKeptModels() }
        }
        if (!modelStore.isInstalled(model)) {
            unloadLocked()
            return EngineState.NotDownloaded.also { _state.value = it }
        }

        val alreadyLoaded = synchronized(stateLock) {
            engine != null && loadedModelId == model.id &&
                loadedContextCap == contextCap &&
                // A GPU preference already served by a CPU fallback stays loaded:
                // retrying the failed GPU path on every message would stall chat.
                (loadedBackend == backendPreference ||
                    (backendPreference == AgentBackend.GPU && loadedBackend == AgentBackend.CPU))
        }
        if (alreadyLoaded) {
            idleUnload.markActivity()
            return _state.value
        }

        unloadLocked()
        _state.value = EngineState.Loading(model.id)

        val started = System.currentTimeMillis()
        return try {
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
            fun buildEngine(backend: AgentBackend): Engine {
                val config = EngineConfig(
                    modelPath = modelStore.fileFor(model).absolutePath,
                    backend = backend.toBackend(),
                    // Cap the runtime context (plan §5: 2048 by default, 4096 only when the
                    // user enables bigger-context mode on a larger device) even for models
                    // that advertise more: the chat trims history to the last 6 turns, and a
                    // smaller KV cache keeps memory/latency safe on 6 GB devices.
                    maxNumTokens = contextCap,
                    cacheDir = cacheDir.absolutePath,
                )
                val newEngine = Engine(config)
                try {
                    newEngine.initialize()
                } catch (e: Throwable) {
                    runCatching { newEngine.close() }
                    throw e
                }
                return newEngine
            }
            // GPU is an explicit opt-in and its init/JNI failures are recoverable by
            // loading the same model on CPU. A GPU *driver crash* kills the process and
            // cannot be caught here.
            val (newEngine, actualBackend) = try {
                buildEngine(backendPreference) to backendPreference
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (backendPreference != AgentBackend.GPU) throw e
                Log.w(TAG, "GPU load failed for ${model.id}; retrying on CPU", e)
                buildEngine(AgentBackend.CPU) to AgentBackend.CPU
            }

            synchronized(stateLock) {
                engine = newEngine
                loadedModelId = model.id
                loadedContextCap = contextCap
                loadedBackend = actualBackend
            }
            EngineState.Ready(
                modelId = model.id,
                loadMillis = System.currentTimeMillis() - started,
                backend = actualBackend,
            ).also {
                _state.value = it
                idleUnload.markActivity()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            unloadLocked()
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Engine failed to load ${model.id}", e)
            unloadLocked()
            EngineState.Error(e.message ?: e::class.java.simpleName).also { _state.value = it }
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
        // Factual answers use a tighter nucleus (10-20) so the model repeats the
        // computed facts instead of sampling alternatives; classify keeps the default.
        topK: Int = 40,
        expectedModelId: String? = (state.value as? EngineState.Ready)?.modelId,
    ): Flow<GenerationChunk> = flow {
        val safeQuestion = question.take(MAX_QUESTION_CHARS)
        generationsInFlight.incrementAndGet()
        idleUnload.cancel()
        try {
        sessions.generate(expectedModelId, { loadedModelId }) {
            val eng = synchronized(stateLock) { engine } ?: throw IllegalStateException("Model is not loaded")
            val safeSystem = systemInstruction.take(MAX_SYSTEM_CHARS)
            val conversation = eng.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(safeSystem),
                    samplerConfig = SamplerConfig(topK = topK, topP = 0.95, temperature = temperature),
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
        } finally {
            generationsInFlight.decrementAndGet()
            if (engine != null) idleUnload.markActivity()
        }
    }.flowOn(Dispatchers.Default)

    suspend fun unload() = withContext(Dispatchers.Default) {
        idleUnload.cancel()
        // Only an explicit unload interrupts other clients. The collecting
        // coroutine owns close(), including cancellation and timeout paths.
        synchronized(stateLock) { activeConversation }?.let { runCatching { it.cancelProcess() } }
        sessions.exclusive { unloadLocked() }
    }

    // Idle path: never interrupts a generation. If one starts between the timer
    // and the slot, the unload waits for it to finish instead of closing under it.
    private suspend fun unloadIdle() {
        if (generationsInFlight.get() > 0) return
        sessions.exclusive {
            if (generationsInFlight.get() == 0 && engine != null) {
                Log.i(TAG, "Unloading model after idle timeout")
                unloadLocked()
            }
        }
    }

    // Caller holds the exclusive session slot.
    private fun unloadLocked() {
        val engineToClose: Engine?
        synchronized(stateLock) {
            engineToClose = engine
            activeConversation = null
            engine = null
            loadedModelId = null
            loadedContextCap = 0
            loadedBackend = null
        }
        runCatching { engineToClose?.close() }
        _state.value = EngineState.Idle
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
        const val MAX_QUESTION_CHARS = 4_000
        const val MAX_SYSTEM_CHARS = 12_000
        // FR-6: free the model after three minutes without a load or generation.
        const val DEFAULT_IDLE_TIMEOUT_MS = 180_000L
    }
}
