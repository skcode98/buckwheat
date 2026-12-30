package com.danilkinkin.buckwheat.agent.settings

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.AgentEvent
import com.danilkinkin.buckwheat.agent.AgentOrchestrator
import com.danilkinkin.buckwheat.agent.UnavailableReason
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
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.agent.chart.ChartSeries
import com.danilkinkin.buckwheat.agent.chart.ChartSpec
import com.danilkinkin.buckwheat.agent.chart.ChartSpecParser
import com.danilkinkin.buckwheat.agent.tools.IntentRouter
import com.danilkinkin.buckwheat.agent.tools.SpendAggregator
import com.danilkinkin.buckwheat.agent.tools.toLocalDate
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.archivedWithoutActiveCopies
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.di.RemovedEntry
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.island.DynamicIslandController
import com.danilkinkin.buckwheat.island.DynamicIslandTone
import com.danilkinkin.buckwheat.notifications.LocalAiNotifier
import com.danilkinkin.buckwheat.util.AppFeedback
import com.danilkinkin.buckwheat.util.FeedbackEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import javax.inject.Inject

// Streaming text belongs to exactly one conversation; switching chats must not show
// another chat's in-progress answer.
data class StreamingUiState(val conversationId: Long? = null, val text: String = "")

// Editable transaction parsed from a chat write-action ("add 250 groceries yesterday").
// Nothing is written to Room until the user confirms the card in ChatScreen.
data class PendingTransactionDraft(
    val conversationId: Long,
    val amount: String,
    val comment: String,
    val date: String,
    val category: String,
    val isIncome: Boolean,
)

// Exact transaction targeted by a "delete last spend" request. Nothing is deleted
// until the user confirms the card naming this row (date/amount/comment visible).
data class PendingDeleteDraft(
    val transaction: Transaction,
    val conversationId: Long,
)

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
    private val transactionDao: TransactionDao,
    private val spendsRepository: SpendsRepository,
    @ApplicationContext private val appContext: Context,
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

    // Engine lifecycle for the chat banner: off / not-downloaded / loading / failed
    // must be distinguishable, otherwise every answer silently looks "predefined".
    val engineState: StateFlow<EngineState> = engine.state

    // Last model whose native load failed, with the attempt time. Without this guard
    // EVERY chat message paid a multi-second failed load before the template answer.
    @Volatile private var lastLoadFailureModelId: String? = null
    @Volatile private var lastLoadFailureAtMillis: Long = 0L

    private val pendingDraftState = MutableStateFlow<PendingTransactionDraft?>(null)
    val pendingDraft: StateFlow<PendingTransactionDraft?> = pendingDraftState

    // Shown inside the draft card when confirm is tapped with invalid fields. A typed
    // error (not prose) so the screen owns localization.
    private val draftErrorState = MutableStateFlow<DraftValidationError?>(null)
    val draftError: StateFlow<DraftValidationError?> = draftErrorState

    // Built-in + saved + already-used category names, for validating a draft category
    // against real app data (the chip row only knows the built-in enum).
    private val knownCategoryNames: StateFlow<Set<String>> = spendsRepository.getAllCategories()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val pendingDeleteState = MutableStateFlow<PendingDeleteDraft?>(null)
    val pendingDelete: StateFlow<PendingDeleteDraft?> = pendingDeleteState

    private val undoableUidState = MutableStateFlow<Int?>(null)
    val undoableUid: StateFlow<Int?> = undoableUidState

    // Stack of chat-deleted transactions (newest last). A second delete must never
    // destroy the first one's undo — each Undo tap restores one, newest first.
    // Restored exactly (same row uid + counters) by undoRemove, so an undo cannot be
    // blocked by rules or silently fail like a re-insert through addSpent could.
    private val undoableDeletedStackState = MutableStateFlow<List<RemovedEntry>>(emptyList())
    val undoableDeletedStack: StateFlow<List<RemovedEntry>> = undoableDeletedStackState

    // Why the last turn produced no assistant message (AI off / not downloaded /
    // failed / rejected). Pure-AI chat: the UI shows this only as a transient
    // snackbar outside the chat — never as a chat bubble.
    private val unavailableState = MutableStateFlow<UnavailableReason?>(null)
    val unavailable: StateFlow<UnavailableReason?> = unavailableState

    // FR-4: kept separately from the consumed snackbar so the chat can keep
    // showing a Retry action for retryable failures until the next turn starts.
    private val retryReasonState = MutableStateFlow<UnavailableReason?>(null)
    val retryReason: StateFlow<UnavailableReason?> = retryReasonState

    // FR-3: estimate only, recomputed from the in-memory messages/stream.
    private val tokenEstimateState = MutableStateFlow(ChatTokenEstimate())
    val tokenEstimate: StateFlow<ChatTokenEstimate> = tokenEstimateState

    fun consumeUnavailable() {
        unavailableState.value = null
    }


    private val yearReviewChartState = MutableStateFlow<String?>(null)
    val yearReviewChart: StateFlow<String?> = yearReviewChartState

    private var generationJob: Job? = null

    init {
        viewModelScope.launch {
            val recent = conversationDao.getMostRecentNow()
            if (recent != null && !recent.archived && selectedId.value == null && !generatingState.value) {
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
        viewModelScope.launch {
            combine(
                messages,
                streamingState,
                settingsRepository.isLocalAiBigContext(),
            ) { list, streaming, bigContext ->
                ChatTokenEstimator.estimate(list, streaming.text, bigContext)
            }.collect { tokenEstimateState.value = it }
        }
    }

    fun setRoleFilter(filter: String) {
        roleFilterState.value = if (filter in ROLE_FILTERS) filter else ROLE_ALL
    }

    fun selectConversation(id: Long) {
        // A retry banner belongs to the conversation that failed, not the new one.
        retryReasonState.value = null
        selectedId.value = id
    }

    fun createConversation() {
        retryReasonState.value = null
        viewModelScope.launch {
            // Reuse the currently open empty chat instead of stacking duplicates.
            val currentId = selectedId.value
            if (currentId != null && messageDao.getForConversation(currentId).isEmpty()) {
                return@launch
            }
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
        if (selectedId.value == id) retryReasonState.value = null
        if (pendingDraftState.value?.conversationId == id) {
            pendingDraftState.value = null
            draftErrorState.value = null
        }
        if (pendingDeleteState.value?.conversationId == id) {
            pendingDeleteState.value = null
        }
        viewModelScope.launch {
            conversationDao.deleteById(id)
            if (selectedId.value == id) selectedId.value = null
        }
    }

    fun deleteAllConversations() {
        pendingDraftState.value = null
        draftErrorState.value = null
        pendingDeleteState.value = null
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
        if (text.isEmpty()) return
        launchTurn(TurnRequest.New(text))
    }

    // FR-1: re-runs the last user question and replaces its answer. No second user bubble.
    fun regenerate() = launchTurn(TurnRequest.Regenerate)

    // FR-2: edits a user message, deletes everything that followed it, asks again.
    fun editAndResend(messageId: Long, rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        launchTurn(TurnRequest.Edit(messageId, text))
    }

    // FR-4: only offered by the UI for retryable UnavailableReasons.
    fun retryLast() {
        if (retryReasonState.value == null) return
        launchTurn(TurnRequest.Retry)
    }

    private sealed interface TurnRequest {
        data class New(val text: String) : TurnRequest
        data object Regenerate : TurnRequest
        data class Edit(val messageId: Long, val text: String) : TurnRequest
        data object Retry : TurnRequest
    }

    private fun launchTurn(request: TurnRequest) {
        if (generatingState.value || generationJob?.isActive == true) return
        // Claim the generation slot synchronously, before any suspension point, so a
        // fast double-tap cannot launch a second job and overwrite generationJob.
        generatingState.value = true
        retryReasonState.value = null

        generationJob = viewModelScope.launch {
            var conversationId: Long? = null
            var lastDelta = ""
            var question = ""
            try {
                when (request) {
                    is TurnRequest.New -> {
                        question = request.text
                        val existingId = selectedId.value
                        val id = existingId ?: conversationDao.insert(
                            AgentConversation(title = question.take(MAX_TITLE_CHARS))
                        ).also { selectedId.value = it }
                        conversationId = id

                        val history = messageDao.getForConversation(id)
                        val isFirstMessage = history.isEmpty()

                        messageDao.insert(
                            AgentMessage(
                                conversationId = id,
                                role = AgentMessageRole.USER,
                                content = question,
                                status = AgentMessageStatus.DONE,
                            )
                        )
                        conversationDao.touch(id, Date())
                        if (isFirstMessage) {
                            conversationDao.rename(id, question.take(MAX_TITLE_CHARS), Date())
                        }
                        answer(id, question, history) { lastDelta = it }
                    }

                    else -> {
                        val id = selectedId.value ?: return@launch
                        conversationId = id
                        val messages = messageDao.getForConversation(id)
                        val plan = when (request) {
                            is TurnRequest.Regenerate -> ChatTurnPlanner.planRegenerate(messages)
                            is TurnRequest.Edit -> ChatTurnPlanner.planEdit(messages, request.messageId)
                            TurnRequest.Retry -> ChatTurnPlanner.planRetry(messages)
                            is TurnRequest.New -> null
                        } ?: return@launch
                        val doomed = plan.messagesToDelete.map { it.id }
                        if (doomed.isNotEmpty()) messageDao.deleteByIds(doomed)
                        // A confirm card for a deleted message would be an orphan.
                        clearPendingActions(id)
                        if (request is TurnRequest.Edit) {
                            messageDao.updateContent(plan.userMessage.id, request.text)
                        }
                        question = if (request is TurnRequest.Edit) {
                            request.text
                        } else {
                            plan.userMessage.content
                        }
                        conversationDao.touch(id, Date())
                        answer(id, question, plan.history) { lastDelta = it }
                    }
                }
            } catch (e: CancellationException) {
                val partial = lastDelta
                if (partial.isNotBlank() && conversationId != null) {
                    // Stop pressed: persist the partial even though this coroutine
                    // is cancelled (a plain suspend insert could be cancelled away).
                    withContext(kotlinx.coroutines.NonCancellable) {
                        messageDao.insert(
                            AgentMessage(
                                conversationId = conversationId,
                                role = AgentMessageRole.ASSISTANT,
                                content = partial,
                                status = AgentMessageStatus.CANCELLED,
                            )
                        )
                    }
                }
                // Cancellation is how Stop works; swallow it after recording the partial.
            } catch (e: Throwable) {
                // Error types (native link/OOM) must not crash chat either.
                Log.e(TAG, "Chat turn failed", e)
                val partial = lastDelta
                if (partial.isNotBlank() && conversationId != null) {
                    withContext(kotlinx.coroutines.NonCancellable) {
                        runCatching {
                            messageDao.insert(
                                AgentMessage(
                                    conversationId = conversationId,
                                    role = AgentMessageRole.ASSISTANT,
                                    content = partial,
                                    status = AgentMessageStatus.FAILED,
                                )
                            )
                        }
                    }
                }
                unavailableState.value = UnavailableReason.MODEL_FAILED
                if (question.isNotBlank()) retryReasonState.value = UnavailableReason.MODEL_FAILED
                DynamicIslandController.publish(
                    title = appContext.getString(R.string.chat_reply_failed),
                    tone = DynamicIslandTone.ERROR,
                    iconRes = R.drawable.ic_analytics,
                    actionSheet = AGENT_CHAT_SHEET,
                )
            } finally {
                generatingState.value = false
                streamingState.value = StreamingUiState()
                generationJob = null
            }
        }
    }

    private fun clearPendingActions(conversationId: Long) {
        if (pendingDraftState.value?.conversationId == conversationId) {
            pendingDraftState.value = null
            draftErrorState.value = null
        }
        if (pendingDeleteState.value?.conversationId == conversationId) {
            pendingDeleteState.value = null
        }
    }

    // One answer for an existing user turn: deterministic write/confirm cards first,
    // then the model path. Callers own the user row and the history split.
    private suspend fun answer(
        id: Long,
        question: String,
        history: List<AgentMessage>,
        onDelta: (String) -> Unit,
    ) {
        val draft = IntentRouter.parseAddTransaction(question.lowercase())
        if (draft != null) {
            draftErrorState.value = null
            pendingDraftState.value = PendingTransactionDraft(
                conversationId = id,
                amount = draft.amount.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                comment = draft.comment,
                date = draftDate(question).toString(),
                category = if (draft.isIncome) "" else draft.category?.name ?: "OTHER",
                isIncome = draft.isIncome,
            )
            messageDao.insert(
                AgentMessage(
                    conversationId = id,
                    role = AgentMessageRole.ASSISTANT,
                    content = "I can add that - check the details below and tap Add to confirm. Nothing is saved yet.",
                    status = AgentMessageStatus.DONE,
                )
            )
            refreshArtifacts(id)
            return
        }

        if (IntentRouter.isDeleteLastRequest(question.lowercase())) {
            val last = transactionDao.getAllNow()
                .filter { it.type == TransactionType.SPENT }
                .maxByOrNull { it.date }
            if (last == null) {
                messageDao.insert(
                    AgentMessage(
                        conversationId = id,
                        role = AgentMessageRole.ASSISTANT,
                        content = "There are no spends to delete.",
                        status = AgentMessageStatus.DONE,
                    )
                )
            } else {
                // Never delete implicitly: show the exact row in a confirm
                // card first (the words "that/last" are ambiguous targets).
                pendingDeleteState.value = PendingDeleteDraft(
                    transaction = last,
                    conversationId = id,
                )
                val label = listOf(moneyStr(last.value), last.comment.trim())
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                messageDao.insert(
                    AgentMessage(
                        conversationId = id,
                        role = AgentMessageRole.ASSISTANT,
                        content = "I can delete this spend — check it below and tap Delete to confirm. Nothing is deleted yet: $label.",
                        status = AgentMessageStatus.DONE,
                    )
                )
            }
            refreshArtifacts(id)
            return
        }

        streamingState.value = StreamingUiState(id)
        val answeringModel = loadEngineIfNeeded()
        var islandSettled = false
        DynamicIslandController.publish(
            title = appContext.getString(R.string.island_ai_thinking),
            tone = DynamicIslandTone.INFO,
            iconRes = R.drawable.ic_analytics,
            actionSheet = AGENT_CHAT_SHEET,
        )
        try {
            orchestrator.answerFlow(question, history, expectedModelId = answeringModel).collect { event ->
                when (event) {
                    is AgentEvent.Thinking -> Unit
                    is AgentEvent.Delta -> {
                        onDelta(event.full)
                        streamingState.value = StreamingUiState(id, event.full)
                    }
                    is AgentEvent.Unavailable -> {
                        islandSettled = true
                        unavailableState.value = event.reason
                        val unavailableText = appContext.getString(
                            if (event.reason == UnavailableReason.AI_OFF) {
                                R.string.chat_unavailable_ai_off
                            } else {
                                R.string.chat_unavailable_model_missing
                            }
                        )
                        DynamicIslandController.publish(
                            title = appContext.getString(R.string.island_ai_unavailable_title),
                            text = unavailableText,
                            tone = DynamicIslandTone.ERROR,
                            iconRes = R.drawable.ic_analytics,
                            actionSheet = AGENT_CHAT_SHEET,
                        )
                        if (event.reason.isRetryable) {
                            retryReasonState.value = event.reason
                        } else {
                            // The notice above is consumed immediately, so a non-retryable
                            // reason (AI off, model missing) would leave the user message
                            // without any answer. Leave a permanent explanation instead.
                            messageDao.insert(
                                AgentMessage(
                                    conversationId = id,
                                    role = AgentMessageRole.ASSISTANT,
                                    content = unavailableText,
                                    status = AgentMessageStatus.FAILED,
                                )
                            )
                        }
                    }
                    is AgentEvent.Final -> {
                        islandSettled = true
                        DynamicIslandController.publish(
                            title = appContext.getString(R.string.local_ai_answer_title),
                            text = LocalAiNotifier.notificationPreview(event.answer.text),
                            tone = DynamicIslandTone.SUCCESS,
                            iconRes = R.drawable.ic_analytics,
                            actionSheet = AGENT_CHAT_SHEET,
                        )
                        val assistantId = messageDao.insert(
                            AgentMessage(
                                conversationId = id,
                                role = AgentMessageRole.ASSISTANT,
                                content = event.answer.text,
                                status = AgentMessageStatus.DONE,
                                toolTrace = event.answer.toolTrace,
                            )
                        )
                        event.answer.chartSpecJson?.let { specJson ->
                            artifactDao.insert(
                                AgentArtifact(
                                    messageId = assistantId,
                                    kind = AgentArtifactKind.CHART,
                                    specJson = specJson,
                                )
                            )
                        }
                        if (event.answer.usedModel && answeringModel != null) {
                            conversationDao.setModelId(id, answeringModel)
                        }
                        // Generation outlives the chat sheet, so a finished answer must reach
                        // the user outside it too (notification opens the chat again).
                        if (!AgentChatVisibility.isVisible) {
                            LocalAiNotifier.notifyAnswerReady(
                                appContext,
                                event.answer.text,
                                publishIsland = false,
                            )
                        } else {
                            // The answer (possibly a chart) landed in the open chat: a short pop.
                            AppFeedback.play(FeedbackEvent.MESSAGE)
                        }
                    }
                }
            }
        } finally {
            if (!islandSettled) DynamicIslandController.dismiss()
        }
        refreshArtifacts(id)
    }
    fun updateDraft(draft: PendingTransactionDraft?) {
        if (draft != null && draft.conversationId != selectedId.value) return
        pendingDraftState.value = draft
        draftErrorState.value = null
    }

    fun cancelDraft() {
        val draft = pendingDraftState.value ?: return
        if (draft.conversationId != selectedId.value) return
        pendingDraftState.value = null
        draftErrorState.value = null
    }

    fun clearUndo() {
        undoableUidState.value = null
        undoableDeletedStackState.value = emptyList()
    }

    fun confirmDelete() {
        val pending = pendingDeleteState.value ?: return
        if (pending.conversationId != selectedId.value || !pendingDeleteState.compareAndSet(pending, null)) return
        val target = pending.transaction
        viewModelScope.launch(Dispatchers.IO) {
            val removed = spendsRepository.removeSpent(target) ?: return@launch
            undoableDeletedStackState.value =
                undoableDeletedStackState.value + removed
            val label = listOf(moneyStr(target.value), target.comment.trim())
                .filter { it.isNotBlank() }
                .joinToString(" ")
            messageDao.insert(
                AgentMessage(
                    conversationId = pending.conversationId,
                    role = AgentMessageRole.ASSISTANT,
                    content = "Deleted $label.",
                    status = AgentMessageStatus.DONE,
                )
            )
        }
    }

    fun cancelDelete() {
        val pending = pendingDeleteState.value ?: return
        if (pending.conversationId != selectedId.value) return
        pendingDeleteState.value = null
    }

    fun undoDelete() {
        val stack = undoableDeletedStackState.value
        val deleted = stack.lastOrNull() ?: return
        undoableDeletedStackState.value = stack.dropLast(1)
        viewModelScope.launch(Dispatchers.IO) {
            spendsRepository.undoRemove(deleted)
        }
    }

    // Writes the confirmed draft. Only reachable from the explicit Add tap in the UI.
    fun confirmDraft() {
        val draft = pendingDraftState.value ?: return
        if (draft.conversationId != selectedId.value) return
        val validated = DraftValidation.validate(draft, knownCategoryNames.value)
        if (validated is DraftValidationResult.Invalid) {
            draftErrorState.value = validated.error
            return
        }
        val valid = validated as DraftValidationResult.Valid
        if (!pendingDraftState.compareAndSet(draft, null)) return
        draftErrorState.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val scaled = valid.amount.setScale(2, RoundingMode.HALF_UP)
            val txDate = Date.from(valid.date.atStartOfDay(ZoneId.systemDefault()).toInstant())
            val comment = draft.comment.trim()
            val category = draft.category.takeIf { !draft.isIncome && it.isNotBlank() }
            val tx = Transaction(
                type = if (draft.isIncome) TransactionType.INCOME else TransactionType.SPENT,
                value = scaled,
                date = txDate,
                comment = comment,
                category = category,
                // The draft category is a model suggestion the user accepted; a later
                // manual edit goes through the user path and relocks the row.
                categorySource = category?.let { CategorySource.AI },
            )
            val result = spendsRepository.addSpent(tx)
            if (result.blocked) {
                // BLOCK rule refused the write: restore the card for editing instead of
                // pretending the spend was added.
                pendingDraftState.compareAndSet(null, draft)
                draftErrorState.value = DraftValidationError.RULE_BLOCKED
                return@launch
            }
            if (tx.uid == 0) {
                // No budget period yet: addSpent wrote nothing. Keep the card so the
                // draft is not lost, and offer no undo for a row that does not exist.
                pendingDraftState.compareAndSet(null, draft)
                return@launch
            }
            undoableUidState.value = tx.uid
            // The AI-suggested card was accepted and written: same celebration as a
            // manual save.
            AppFeedback.play(FeedbackEvent.SAVE_SUCCESS)
            val convId = draft.conversationId
            if (conversationDao.getByIdNow(convId) != null) {
                messageDao.insert(
                    AgentMessage(
                        conversationId = convId,
                        role = AgentMessageRole.ASSISTANT,
                        content = "Added ${moneyStr(scaled)} $comment on ${valid.date}.",
                        status = AgentMessageStatus.DONE,
                    )
                )
            }
        }
    }

    fun undoDraft() {
        val uid = undoableUidState.value ?: return
        if (!undoableUidState.compareAndSet(uid, null)) return
        viewModelScope.launch(Dispatchers.IO) {
            // Remove through the repository (not a hard delete) so the budget counters
            // are decremented exactly like any other spend deletion.
            transactionDao.getById(uid)
                ?.takeUnless { it.isDeleted }
                ?.let { spendsRepository.removeSpent(it) }
        }
    }


    fun yearReview() {
        viewModelScope.launch(Dispatchers.IO) {
            val convId = selectedId.value ?: conversationDao.insert(
                AgentConversation(title = NEW_CHAT_TITLE)
            ).also { selectedId.value = it }
            val year = LocalDate.now().year

            // Already reviewed this year in this chat? Reopen the existing chart
            // instead of inserting a duplicate message+artifact on every tap.
            val existing = messageDao.getForConversation(convId)
                .lastOrNull {
                    it.role == AgentMessageRole.ASSISTANT &&
                        it.content.startsWith("Your $year in review")
                }
            if (existing != null) {
                val specJson = artifactDao.getForConversation(convId)
                    .firstOrNull { it.messageId == existing.id && it.kind == AgentArtifactKind.CHART }
                    ?.specJson
                if (specJson != null) {
                    refreshArtifacts(convId)
                    yearReviewChartState.value = specJson
                    return@launch
                }
            }

            // Archived periods count too (same numbers as the chat YEAR_REVIEW tool), but an
            // archived copy of a row that still exists active must not be counted twice.
            val active = transactionDao.getAllNow()
            val archived = spendsRepository.getAllArchivedTransactions().first()
                .map { it.toTransaction() }
            val review = SpendAggregator.yearReview(
                active + archivedWithoutActiveCopies(active, archived),
                year,
            )
            val text = buildString {
                append("Your $year in review: spent ${moneyStr(review.totalSpent)}, ")
                append("income ${moneyStr(review.totalIncome)}, ")
                append("${review.transactionCount} transactions.")
                review.topCategoryLabel?.let {
                    append(" Top category: $it (${moneyStr(review.topCategoryTotal)}).")
                }
                review.biggestDay?.let {
                    append(" Biggest day: $it (${moneyStr(review.biggestDayTotal)}).")
                }
                review.topMerchantName?.let {
                    append(" Top merchant: $it (${moneyStr(review.topMerchantTotal)}).")
                }
            }
            val messageId = messageDao.insert(
                AgentMessage(
                    conversationId = convId,
                    role = AgentMessageRole.ASSISTANT,
                    content = text,
                    status = AgentMessageStatus.DONE,
                )
            )
            val spec = ChartSpec(
                kind = "bar",
                title = "$year monthly spending",
                labels = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
                series = listOf(ChartSeries("Spending", review.monthlyTotals.map { it.toDouble() })),
            )
            val specJson = ChartSpecParser.toJson(spec)
            artifactDao.insert(
                AgentArtifact(
                    messageId = messageId,
                    kind = AgentArtifactKind.CHART,
                    specJson = specJson,
                )
            )
            refreshArtifacts(convId)
            yearReviewChartState.value = specJson
        }
    }

    fun consumeYearReviewChart() {
        yearReviewChartState.value = null
    }

    private fun draftDate(text: String): LocalDate {
        val lower = text.lowercase()
        val today = LocalDate.now()
        return when {
            "yesterday" in lower -> today.minusDays(1)
            "tomorrow" in lower -> today.plusDays(1)
            else -> today
        }
    }

    private fun moneyStr(value: BigDecimal): String =
        value.setScale(2, RoundingMode.HALF_UP).toPlainString()

    fun stopGeneration() {
        // Job cancellation unwinds only this chat's flow. A receipt may own the engine.
        generationJob?.cancel()
    }

    private suspend fun loadEngineIfNeeded(): String? = withContext(Dispatchers.IO) {
        if (!settingsRepository.isLocalAiEnabled().first()) return@withContext null
        val selected = ModelCatalog.byId(settingsRepository.getLocalAiModelId().first())
        val model = modelStore.modelToLoad(selected) ?: selected
        if (engine.state.value is EngineState.Error &&
            lastLoadFailureModelId == model.id &&
            System.currentTimeMillis() - lastLoadFailureAtMillis < LOAD_FAILURE_COOLDOWN_MS
        ) return@withContext null

        val name = settingsRepository.getLocalAiBackend().first()
        val backend = AgentBackend.entries.firstOrNull { it.name == name } ?: AgentBackend.AUTO
        val bigContext = settingsRepository.isLocalAiBigContext().first()
        val result = withTimeoutOrNull(LOAD_AWAIT_TIMEOUT_MS) {
            engine.load(model, backend, bigContext)
        }
        if (result is EngineState.Error) {
            lastLoadFailureModelId = model.id
            lastLoadFailureAtMillis = System.currentTimeMillis()
            LocalAiNotifier.notifyModelLoadFailed(appContext, model.displayName, result.message)
        } else {
            lastLoadFailureModelId = null
        }
        (result as? EngineState.Ready)?.modelId
    }

    // Called when the chat opens with AI enabled: resolves NotDownloaded promptly and
    // pre-warms an installed model so the first answer is not delayed by the load.
    fun checkEngineAvailability() {
        viewModelScope.launch { loadEngineIfNeeded() }
    }

    private suspend fun refreshArtifacts(conversationId: Long) {
        val artifacts = artifactDao.getForConversation(conversationId)
        // A slower refresh for a previous chat must not overwrite the current
        // chat's chart map when the user switches quickly.
        if (selectedId.value == conversationId) {
            artifactsState.value = artifacts.groupBy { it.messageId }
        }
    }

    companion object {
        const val ROLE_ALL = "All"
        const val ROLE_USER = "User"
        const val ROLE_ASSISTANT = "Assistant"
        val ROLE_FILTERS = listOf(ROLE_ALL, ROLE_USER, ROLE_ASSISTANT)

        private const val NEW_CHAT_TITLE = "New chat"
        private const val TAG = "ChatViewModel"
        private const val MAX_TITLE_CHARS = 40
        private const val LOAD_FAILURE_COOLDOWN_MS = 120_000L
        private const val LOAD_AWAIT_TIMEOUT_MS = 120_000L
    }
}
