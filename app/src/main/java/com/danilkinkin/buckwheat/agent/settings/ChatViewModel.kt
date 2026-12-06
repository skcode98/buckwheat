package com.danilkinkin.buckwheat.agent.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.agent.AgentEvent
import com.danilkinkin.buckwheat.agent.AgentOrchestrator
import com.danilkinkin.buckwheat.agent.engine.AgentBackend
import com.danilkinkin.buckwheat.agent.engine.EngineState
import com.danilkinkin.buckwheat.agent.engine.LocalLlmEngine
import com.danilkinkin.buckwheat.agent.model.ModelCatalog
import com.danilkinkin.buckwheat.agent.model.ModelStore
import com.danilkinkin.buckwheat.data.dao.AgentArtifactDao
import com.danilkinkin.buckwheat.data.dao.AgentConversationDao
import com.danilkinkin.buckwheat.data.dao.AgentMessageDao
import com.danilkinkin.buckwheat.data.entities.AgentArtifact
import com.danilkinkin.buckwheat.data.entities.AgentArtifactKind
import com.danilkinkin.buckwheat.data.entities.AgentConversation
import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import com.danilkinkin.buckwheat.data.entities.AgentMessageStatus
import com.danilkinkin.buckwheat.di.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Date
import javax.inject.Inject

// Streaming text belongs to exactly one conversation; switching chats must not show
// another chat's in-progress answer.
data class StreamingUiState(val conversationId: Long? = null, val text: String = "")

// Chat state for the on-device agent (plan §8/§13). Messages come from Room as Flows,
// generation streams through AgentOrchestrator, and the final guarded answer (plus any
// Kotlin-built chart spec) is persisted before it is shown as complete.
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val conversationDao: AgentConversationDao,
    private val messageDao: AgentMessageDao,
    private val artifactDao: AgentArtifactDao,
    private val orchestrator: AgentOrchestrator,
    private val engine: LocalLlmEngine,
    private val settingsRepository: SettingsRepository,
    private val modelStore: ModelStore,
) : ViewModel() {

    val conversations: StateFlow<List<AgentConversation>> = conversationDao.observeActive()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val archivedConversations: StateFlow<List<AgentConversation>> = conversationDao.observeArchived()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val selectedId = MutableStateFlow<Long?>(null)
    val selectedConversationId: StateFlow<Long?> = selectedId

    private val roleFilterState = MutableStateFlow(ROLE_ALL)
    val roleFilter: StateFlow<String> = roleFilterState

    val messages: StateFlow<List<AgentMessage>> = selectedId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else messageDao.observeForConversation(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredMessages: StateFlow<List<AgentMessage>> = combine(messages, roleFilterState) { list, filter ->
        when (filter) {
            ROLE_USER -> list.filter { it.role == AgentMessageRole.USER }
            ROLE_ASSISTANT -> list.filter { it.role == AgentMessageRole.ASSISTANT }
            else -> list
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val artifactsState = MutableStateFlow<Map<Long, List<AgentArtifact>>>(emptyMap())
    val artifactsByMessage: StateFlow<Map<Long, List<AgentArtifact>>> = artifactsState

    private val streamingState = MutableStateFlow(StreamingUiState())
    val streaming: StateFlow<StreamingUiState> = streamingState

    private val generatingState = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = generatingState

    // Whether the model (not just the deterministic templates) is allowed to narrate.
    val localAiEnabled: StateFlow<Boolean> = settingsRepository.isLocalAiEnabled()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private var generationJob: Job? = null

    init {
        viewModelScope.launch {
            val recent = conversationDao.getMostRecentNow()
            if (recent != null && !recent.archived) {
                selectedId.value = recent.id
                refreshArtifacts(recent.id)
            }
        }
        viewModelScope.launch {
            selectedId.collect { id ->
                artifactsState.value = emptyMap()
                if (id != null) refreshArtifacts(id)
            }
        }
    }

    fun setRoleFilter(filter: String) {
        roleFilterState.value = if (filter in ROLE_FILTERS) filter else ROLE_ALL
    }

    fun selectConversation(id: Long) {
        selectedId.value = id
    }

    fun createConversation() {
        viewModelScope.launch {
            val id = conversationDao.insert(AgentConversation(title = NEW_CHAT_TITLE))
            selectedId.value = id
        }
    }

    fun renameConversation(id: Long, title: String) {
        val trimmed = title.trim().take(MAX_TITLE_CHARS)
        if (trimmed.isBlank()) return
        viewModelScope.launch { conversationDao.rename(id, trimmed, Date()) }
    }

    fun togglePin(id: Long) {
        val current = conversations.value.firstOrNull { it.id == id } ?: return
        viewModelScope.launch { conversationDao.setPinned(id, !current.pinned) }
    }

    fun toggleArchive(id: Long) {
        val current = conversations.value.firstOrNull { it.id == id }
            ?: archivedConversations.value.firstOrNull { it.id == id }
            ?: return
        viewModelScope.launch {
            conversationDao.setArchived(id, !current.archived, Date())
            if (selectedId.value == id && !current.archived) selectedId.value = null
        }
    }

    fun deleteConversation(id: Long) {
        viewModelScope.launch {
            conversationDao.deleteById(id)
            if (selectedId.value == id) selectedId.value = null
        }
    }

    fun deleteAllConversations() {
        viewModelScope.launch {
            conversationDao.deleteAll()
            selectedId.value = null
        }
    }

    suspend fun exportMarkdown(conversationId: Long): String {
        val conversation = conversationDao.getByIdNow(conversationId)
        val messages = messageDao.getForConversation(conversationId)
        val artifacts = artifactDao.getForConversation(conversationId)
        val artifactsByMessage = artifacts.groupBy { it.messageId }
        return buildString {
            append("# ").append(conversation?.title ?: NEW_CHAT_TITLE).append('\n')
            messages.forEach { message ->
                val who = when (message.role) {
                    AgentMessageRole.USER -> "User"
                    AgentMessageRole.ASSISTANT -> "Assistant"
                    AgentMessageRole.SYSTEM -> "System"
                }
                append("\n## ").append(who).append('\n')
                append(message.content).append('\n')
                artifactsByMessage[message.id].orEmpty().forEach { artifact ->
                    append("\n```json\n").append(artifact.specJson).append("\n```\n")
                }
            }
        }
    }

    fun send(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || generatingState.value || generationJob?.isActive == true) return
        // Claim the generation slot synchronously, before any suspension point, so a
        // fast double-tap cannot launch a second job and overwrite generationJob.
        generatingState.value = true

        generationJob = viewModelScope.launch {
            var conversationId: Long? = null
            var assistantInserted = false
            var lastDelta = ""
            try {
                val existingId = selectedId.value
                val id = existingId ?: conversationDao.insert(
                    AgentConversation(title = text.take(MAX_TITLE_CHARS))
                ).also { selectedId.value = it }
                conversationId = id

                val history = messageDao.getForConversation(id)
                val isFirstMessage = history.isEmpty()

                messageDao.insert(
                    AgentMessage(
                        conversationId = id,
                        role = AgentMessageRole.USER,
                        content = text,
                        status = AgentMessageStatus.DONE,
                    )
                )
                conversationDao.touch(id, Date())
                if (isFirstMessage) {
                    conversationDao.rename(id, text.take(MAX_TITLE_CHARS), Date())
                }

                streamingState.value = StreamingUiState(id)
                loadEngineIfNeeded()

                var finalText: String? = null
                orchestrator.answerFlow(text, history).collect { event ->
                    when (event) {
                        is AgentEvent.Thinking -> Unit
                        is AgentEvent.Delta -> {
                            lastDelta = event.full
                            streamingState.value = StreamingUiState(id, event.full)
                        }
                        is AgentEvent.Final -> {
                            finalText = event.answer.text
                            val assistantId = messageDao.insert(
                                AgentMessage(
                                    conversationId = id,
                                    role = AgentMessageRole.ASSISTANT,
                                    content = event.answer.text,
                                    status = AgentMessageStatus.DONE,
                                    toolTrace = event.answer.toolTrace,
                                )
                            )
                            assistantInserted = true
                            event.answer.chartSpecJson?.let { specJson ->
                                artifactDao.insert(
                                    AgentArtifact(
                                        messageId = assistantId,
                                        kind = AgentArtifactKind.CHART,
                                        specJson = specJson,
                                    )
                                )
                            }
                            if (event.answer.usedModel) {
                                val modelId = settingsRepository.getLocalAiModelId().first()
                                conversationDao.setModelId(id, ModelCatalog.byId(modelId).id)
                            }
                        }
                    }
                }
                if (!assistantInserted && finalText == null) {
                    // Flow ended without a Final (should not happen); show the partial text.
                    val partial = lastDelta
                    if (partial.isNotBlank()) {
                        messageDao.insert(
                            AgentMessage(
                                conversationId = id,
                                role = AgentMessageRole.ASSISTANT,
                                content = partial,
                                status = AgentMessageStatus.DONE,
                            )
                        )
                    }
                }
                refreshArtifacts(id)
            } catch (e: CancellationException) {
                val partial = lastDelta
                if (partial.isNotBlank() && conversationId != null) {
                    messageDao.insert(
                        AgentMessage(
                            conversationId = conversationId,
                            role = AgentMessageRole.ASSISTANT,
                            content = partial,
                            status = AgentMessageStatus.CANCELLED,
                        )
                    )
                }
                // Cancellation is how Stop works; swallow it after recording the partial.
            } catch (e: Exception) {
                val id = conversationId
                if (id != null) {
                    messageDao.insert(
                        AgentMessage(
                            conversationId = id,
                            role = AgentMessageRole.ASSISTANT,
                            content = e.message ?: "Something went wrong.",
                            status = AgentMessageStatus.FAILED,
                        )
                    )
                }
            } finally {
                generatingState.value = false
                streamingState.value = StreamingUiState()
                generationJob = null
            }
        }
    }

    fun stopGeneration() {
        engine.cancel()
        generationJob?.cancel()
    }

    private suspend fun loadEngineIfNeeded() {
        if (!settingsRepository.isLocalAiEnabled().first()) return
        if (engine.state.value is EngineState.Ready) return
        val model = ModelCatalog.byId(settingsRepository.getLocalAiModelId().first())
        if (!modelStore.isInstalled(model)) return
        val backend = runCatching {
            AgentBackend.valueOf(settingsRepository.getLocalAiBackend().first())
        }.getOrDefault(AgentBackend.AUTO)
        engine.load(model, backend)
    }

    private suspend fun refreshArtifacts(conversationId: Long) {
        val artifacts = artifactDao.getForConversation(conversationId)
        artifactsState.value = artifacts.groupBy { it.messageId }
    }

    companion object {
        const val ROLE_ALL = "All"
        const val ROLE_USER = "User"
        const val ROLE_ASSISTANT = "Assistant"
        val ROLE_FILTERS = listOf(ROLE_ALL, ROLE_USER, ROLE_ASSISTANT)

        private const val NEW_CHAT_TITLE = "New chat"
        private const val MAX_TITLE_CHARS = 40
    }
}
