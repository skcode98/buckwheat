package com.danilkinkin.buckwheat.agent.settings

import com.danilkinkin.buckwheat.ui.PrimaryAction
import android.Manifest
import android.content.Intent
import com.danilkinkin.buckwheat.util.NumberDisplayConfig
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.UnavailableReason
import com.danilkinkin.buckwheat.agent.chart.ChartSpecParser
import com.danilkinkin.buckwheat.agent.chart.ChartSpecView
import com.danilkinkin.buckwheat.agent.engine.EngineState
import com.danilkinkin.buckwheat.base.ClickableText
import com.danilkinkin.buckwheat.base.EmptyState
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.ProfileAvatar
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.entities.AgentArtifactKind
import com.danilkinkin.buckwheat.data.entities.AgentConversation
import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import com.danilkinkin.buckwheat.data.entities.AgentMessageStatus
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.di.SettingsRepository
import kotlinx.coroutines.launch

const val AGENT_CHAT_SHEET = "agent_chat"

// Chat sheet for the on-device agent (plan §8/§13). Messages and streaming come from
// ChatViewModel StateFlows; charts open in the chart sheet with the exact spec JSON
// persisted on the assistant message.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentChatSheet(
    appViewModel: AppViewModel = hiltViewModel(),
    viewModel: ChatViewModel = hiltViewModel(),
) {
    DisposableEffect(Unit) {
        AgentChatVisibility.isVisible = true
        onDispose { AgentChatVisibility.isVisible = false }
    }

    val conversations by viewModel.conversations.collectAsState()
    val archivedConversations by viewModel.archivedConversations.collectAsState()
    val selectedId by viewModel.selectedConversationId.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val artifactsByMessage by viewModel.artifactsByMessage.collectAsState()
    val streaming by viewModel.streaming.collectAsState()
    val isGenerating by viewModel.isGenerating.collectAsState()
    val localAiEnabled by viewModel.localAiEnabled.collectAsState()
    val engineState by viewModel.engineState.collectAsState()
    val chatContext = LocalContext.current
    val profileName by remember { SettingsRepository(chatContext) }.getProfileName()
        .collectAsStateWithLifecycle(initialValue = "")
    val unavailableReason by viewModel.unavailable.collectAsState()
    val retryReason by viewModel.retryReason.collectAsState()
    val tokenEstimate by viewModel.tokenEstimate.collectAsState()
    LaunchedEffect(localAiEnabled) {
        if (localAiEnabled) viewModel.checkEngineAvailability()
    }
    // AI unavailable → transient snackbar OUTSIDE the chat only; no chat bubble is
    // ever written for off/not-downloaded/failed/rejected turns (pure AI chat).
    val unavailableText = unavailableReason?.let { unavailableReasonText(it) }
    LaunchedEffect(unavailableReason) {
        unavailableText?.let { text ->
            appViewModel.showSnackbar(text)
            viewModel.consumeUnavailable()
        }
    }
    val showStreaming = isGenerating && selectedId != null && streaming.conversationId == selectedId
    val draftState by viewModel.pendingDraft.collectAsState()
    val pendingDraft = draftState?.takeIf { it.conversationId == selectedId }
    val draftError by viewModel.draftError.collectAsState()
    val deleteState by viewModel.pendingDelete.collectAsState()
    val pendingDelete = deleteState?.takeIf { it.conversationId == selectedId }
    val undoableUid by viewModel.undoableUid.collectAsState()
    val undoableDeletedStack by viewModel.undoableDeletedStack.collectAsState()
    val yearReviewChart by viewModel.yearReviewChart.collectAsState()
    val listState = rememberLazyListState()

    var input by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<AgentConversation?>(null) }
    var renameText by remember { mutableStateOf("") }
    var editTarget by remember { mutableStateOf<AgentMessage?>(null) }
    var editText by remember { mutableStateOf("") }
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val recognizer = remember {
        runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
    }
    DisposableEffect(recognizer) {
        onDispose { recognizer?.destroy() }
    }
    fun startListening() {
        val rec = recognizer ?: return
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!spoken.isNullOrBlank()) input = spoken
            }
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onError(error: Int) = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { rec.startListening(intent) }
    }
    val recordAudioPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) startListening() }

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        tts = TextToSpeech(context) { status -> ttsReady = status == TextToSpeech.SUCCESS }
    }
    DisposableEffect(tts) {
        onDispose { tts?.stop(); tts?.shutdown() }
    }
    LaunchedEffect(yearReviewChart) {
        val json = yearReviewChart
        if (json != null) {
            appViewModel.openSheet(PathState(AGENT_CHART_SHEET, args = mapOf("specJson" to json)))
            viewModel.consumeYearReviewChart()
        }
    }

    // Keep the newest message (and the write-action confirm card) in view.
    LaunchedEffect(selectedId, messages.size, pendingDraft != null, pendingDelete != null, showStreaming) {
        val lastIndex = messages.size +
            (if (showStreaming) 1 else 0) +
            (if (pendingDelete != null) 1 else 0) +
            (if (pendingDraft != null) 1 else 0) - 1
        if (lastIndex >= 0) {
            listState.animateScrollToItem(lastIndex)
        }
    }

    fun shareExport(conversationId: Long) {
        scope.launch {
            val markdown = viewModel.exportMarkdown(conversationId)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, markdown)
            }
            context.startActivity(Intent.createChooser(intent, null))
        }
    }

    Surface(Modifier.padding(top = LocalBottomSheetScrollState.current.topPadding)) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ChatDrawerSheet(
                    conversations = conversations,
                    archivedConversations = archivedConversations,
                    selectedId = selectedId,
                    onNewChat = {
                        viewModel.createConversation()
                        scope.launch { drawerState.close() }
                    },
                    onSelect = { id ->
                        viewModel.selectConversation(id)
                        scope.launch { drawerState.close() }
                    },
                    onYearReview = {
                        viewModel.yearReview()
                        scope.launch { drawerState.close() }
                    },
                    onTogglePin = viewModel::togglePin,
                    onToggleArchive = viewModel::toggleArchive,
                    onRename = { conversation ->
                        renameTarget = conversation
                        renameText = conversation.title
                        scope.launch { drawerState.close() }
                    },
                    onExport = ::shareExport,
                    onDelete = viewModel::deleteConversation,
                )
            },
        ) {
        Column(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = 8.dp),
        ) {
            val chatTitle = conversations.firstOrNull { it.id == selectedId }?.title
                ?: archivedConversations.firstOrNull { it.id == selectedId }?.title
                ?: stringResource(R.string.local_ai_chat_title)
            val pillText = when {
                !localAiEnabled -> stringResource(R.string.local_ai_model_off)
                engineState is EngineState.Ready -> stringResource(R.string.local_ai_model_ready)
                engineState is EngineState.NotDownloaded -> stringResource(R.string.local_ai_model_not_downloaded)
                engineState is EngineState.Loading -> stringResource(R.string.local_ai_chat_model_loading)
                engineState is EngineState.Error -> stringResource(R.string.chat_model_unavailable)
                else -> stringResource(R.string.local_ai_model_ready)
            }
            ChatHeader(
                chatTitle = chatTitle,
                pillText = pillText,
                onMenu = { scope.launch { drawerState.open() } },
                onNewChat = viewModel::createConversation,
            )

            val modelBanner = when {
                !localAiEnabled -> stringResource(R.string.chat_ai_unavailable_off)
                engineState is EngineState.NotDownloaded -> stringResource(R.string.chat_ai_unavailable_not_downloaded)
                engineState is EngineState.Loading -> stringResource(R.string.local_ai_chat_model_loading)
                engineState is EngineState.Error -> stringResource(R.string.local_ai_chat_model_error)
                else -> null
            }
            if (modelBanner != null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    Column(
                        Modifier.heightIn(max = 112.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = modelBanner,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        TextButton(onClick = { appViewModel.openSheet(PathState(LOCAL_AI_SETTINGS_SHEET)) }) {
                            Text(stringResource(R.string.local_ai_title))
                        }
                    }
                }
            }

            if (messages.isNotEmpty()) {
                // FR-3: clearly labeled estimate, never a stored prompt.
                Text(
                    text = stringResource(
                        R.string.local_ai_token_estimate,
                        tokenEstimate.promptTokens,
                        tokenEstimate.outputTokens,
                        tokenEstimate.contextCap,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }

            if (messages.isEmpty() && !isGenerating) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        icon = painterResource(R.drawable.ic_comment),
                        headline = stringResource(R.string.local_ai_chat_empty_headline),
                        description = stringResource(R.string.local_ai_chat_empty),
                        content = {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            ) {
                                listOf(
                                    R.string.chat_suggestion_money,
                                    R.string.chat_suggestion_biggest,
                                    R.string.chat_suggestion_year,
                                    R.string.chat_suggestion_balance,
                                ).forEach { suggestionRes ->
                                    SuggestionChip(
                                        onClick = {
                                            val blocked = !localAiEnabled ||
                                                engineState is EngineState.NotDownloaded ||
                                                engineState is EngineState.Error
                                            if (blocked) {
                                                appViewModel.openSheet(PathState(LOCAL_AI_SETTINGS_SHEET))
                                            } else {
                                                viewModel.send(context.getString(suggestionRes))
                                            }
                                        },
                                        label = { Text(stringResource(suggestionRes)) },
                                    )
                                }
                            }
                        },
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(LocalAppearance.current.spacing.gutter),
                    contentPadding = PaddingValues(vertical = 12.dp),
                ) {
                    items(messages, key = { it.id }) { message ->
                        val chartSpecJson = artifactsByMessage[message.id].orEmpty()
                            .firstOrNull { it.kind == AgentArtifactKind.CHART }
                            ?.specJson
                        MessageBubble(
                            message = message,
                            userName = profileName,
                            chartSpecJson = chartSpecJson,
                            onChartClick = {
                                appViewModel.openSheet(
                                    PathState(
                                        AGENT_CHART_SHEET,
                                        args = mapOf("specJson" to chartSpecJson.orEmpty()),
                                    )
                                )
                            },
                            onListen = if (message.role == AgentMessageRole.ASSISTANT && ttsReady) {
                                {
                                    tts?.speak(message.content, TextToSpeech.QUEUE_FLUSH, null, "msg-${message.id}")
                                }
                            } else {
                                null
                            },
                            onEdit = if (!isGenerating) {
                                {
                                    editTarget = message
                                    editText = message.content
                                }
                            } else {
                                null
                            },
                            onRegenerate = if (!isGenerating &&
                                message.role == AgentMessageRole.ASSISTANT &&
                                message.id == messages.lastOrNull()?.id
                            ) {
                                viewModel::regenerate
                            } else {
                                null
                            },
                        )
                    }
                    if (showStreaming) {
                        item(key = "streaming") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                                Text(
                                    text = privateChatText(streaming.text.ifBlank { "…" }),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(start = 12.dp),
                                )
                            }
                        }
                    }
                    // Inside the list (not pinned below it) so the card scrolls into
                    // view instead of pushing its buttons off the sheet.
                    if (pendingDelete != null) {
                        item(key = "pending_delete") {
                            PendingDeleteCard(
                                draft = pendingDelete,
                                onConfirm = viewModel::confirmDelete,
                                onCancel = viewModel::cancelDelete,
                            )
                        }
                    }
                    pendingDraft?.let { draft ->
                        item(key = "pending_draft") {
                            PendingDraftCard(
                                draft = draft,
                                error = draftError,
                                onChange = viewModel::updateDraft,
                                onConfirm = viewModel::confirmDraft,
                                onCancel = viewModel::cancelDraft,
                            )
                        }
                    }
                }
            }
            undoableUid?.let {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(
                        stringResource(R.string.local_ai_added),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::undoDraft) {
                        Text(stringResource(R.string.local_ai_undo))
                    }
                    TextButton(onClick = viewModel::clearUndo) {
                        Text(stringResource(R.string.screenshot_import_skip))
                    }
                }
            }
            if (undoableDeletedStack.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.local_ai_deleted) +
                            if (undoableDeletedStack.size > 1) {
                                " (${undoableDeletedStack.size})"
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::undoDelete) {
                        Text(stringResource(R.string.local_ai_undo))
                    }
                    TextButton(onClick = viewModel::clearUndo) {
                        Text(stringResource(R.string.screenshot_import_skip))
                    }
                }
            }

            retryReason?.let { reason ->
                if (!isGenerating) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Text(
                            text = unavailableReasonText(reason),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::retryLast) {
                            Text(stringResource(R.string.local_ai_retry))
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(4.dp),
                ) {
                    TextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = {
                            Text(
                                stringResource(R.string.local_ai_chat_hint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(20.dp),
                        maxLines = 4,
                    )
                    if (isGenerating) {
                        TextButton(onClick = viewModel::stopGeneration) {
                            Text(stringResource(R.string.local_ai_chat_stop))
                        }
                    } else if (input.isBlank()) {
                        IconButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    startListening()
                                } else {
                                    recordAudioPermission.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_mic),
                                contentDescription = stringResource(R.string.local_ai_voice_hint),
                            )
                        }
                    } else {
                        FilledIconButton(
                            onClick = {
                                viewModel.send(input)
                                input = ""
                            },
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_send),
                                contentDescription = stringResource(R.string.local_ai_chat_send),
                            )
                        }
                    }
                }
            }
        }
        }
    }

    renameTarget?.let { target ->
        ImeAwareAlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.local_ai_menu_rename), style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    singleLine = true,
                    value = renameText,
                    onValueChange = { renameText = it },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameConversation(target.id, renameText)
                        renameTarget = null
                    }
                ) {
                    Text(stringResource(R.string.local_ai_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(stringResource(R.string.screenshot_import_skip))
                }
            },
        )
    }

    // FR-2: the dialog is the confirmation - it states up front when resending
    // will delete the following messages.
    editTarget?.let { target ->
        val hasFollowing = messages.lastOrNull()?.id != target.id
        ImeAwareAlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text(stringResource(R.string.local_ai_edit_message), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    OutlinedTextField(
                        value = editText,
                        onValueChange = { editText = it },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                    )
                    if (hasFollowing) {
                        Text(
                            text = stringResource(R.string.local_ai_edit_delete_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = editText.isNotBlank(),
                    onClick = {
                        viewModel.editAndResend(target.id, editText)
                        editTarget = null
                    },
                ) {
                    Text(stringResource(R.string.local_ai_edit_resend))
                }
            },
            dismissButton = {
                TextButton(onClick = { editTarget = null }) {
                    Text(stringResource(R.string.screenshot_import_skip))
                }
            },
        )
    }
}

// Previous chats live here now (hamburger drawer), ChatGPT-style: New chat on top,
// the conversation list (grouped Pinned / Recent — the DAO already sorts pinned
// first), archived threads behind a toggle, and Year in review as a drawer
// destination. Selecting a row closes the drawer (handled by callers).

// Friendly, localized text for every UnavailableReason. Raw engine errors are
// logged internally (LocalLlmEngine) and never shown here (FR-4).
@Composable
private fun unavailableReasonText(reason: UnavailableReason): String = stringResource(
    when (reason) {
        UnavailableReason.AI_OFF -> R.string.chat_ai_unavailable_off
        UnavailableReason.MODEL_NOT_DOWNLOADED -> R.string.chat_ai_unavailable_not_downloaded
        UnavailableReason.MODEL_NOT_READY -> R.string.chat_ai_unavailable_not_ready
        UnavailableReason.MODEL_FAILED -> R.string.chat_ai_unavailable_failed
        UnavailableReason.MODEL_TIMEOUT -> R.string.chat_ai_unavailable_timeout
        UnavailableReason.ANSWER_REJECTED -> R.string.chat_ai_unavailable_rejected
    },
)

@Composable
internal fun ChatHeader(
    chatTitle: String,
    pillText: String,
    onMenu: () -> Unit,
    onNewChat: () -> Unit,
) {
    var fullTitle by rememberSaveable(chatTitle) { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onMenu) {
            Icon(painterResource(R.drawable.ic_menu), contentDescription = stringResource(R.string.local_ai_chats))
        }
        Column(
            modifier = Modifier.weight(1f).clickable { fullTitle = !fullTitle },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = privateChatText(chatTitle),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = if (fullTitle) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = CircleShape,
                modifier = Modifier.padding(top = 2.dp),
            ) {
                Text(
                    text = pillText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                )
            }
        }
        IconButton(onClick = onNewChat) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.local_ai_new_chat))
        }
    }
}

@Composable
private fun DrawerSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatDrawerSheet(
    conversations: List<AgentConversation>,
    archivedConversations: List<AgentConversation>,
    selectedId: Long?,
    onNewChat: () -> Unit,
    onSelect: (Long) -> Unit,
    onYearReview: () -> Unit,
    onTogglePin: (Long) -> Unit,
    onToggleArchive: (Long) -> Unit,
    onRename: (AgentConversation) -> Unit,
    onExport: (Long) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var showArchived by rememberSaveable { mutableStateOf(false) }
    ModalDrawerSheet {
        Column(Modifier.fillMaxSize().padding(bottom = 16.dp)) {
            Text(
                text = stringResource(R.string.local_ai_chats),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 12.dp),
            )
            PrimaryAction(
                onClick = onNewChat,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Text(stringResource(R.string.local_ai_new_chat))
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onYearReview)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_analytics),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.local_ai_year_review),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (conversations.isEmpty() && archivedConversations.isEmpty()) {
                EmptyState(
                    icon = painterResource(R.drawable.ic_comment),
                    headline = stringResource(R.string.local_ai_chat_empty_headline),
                    description = stringResource(R.string.local_ai_chat_empty),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 16.dp, bottom = 8.dp),
                )
            }
            val pinnedConversations = conversations.filter { it.pinned }
            val recentConversations = conversations.filterNot { it.pinned }
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                if (pinnedConversations.isNotEmpty()) {
                    item(key = "pinned_header") {
                        DrawerSectionHeader(stringResource(R.string.local_ai_pinned))
                    }
                }
                items(pinnedConversations, key = { it.id }) { conversation ->
                    ConversationDrawerRow(
                        conversation = conversation,
                        selected = conversation.id == selectedId,
                        onSelect = onSelect,
                        onTogglePin = onTogglePin,
                        onToggleArchive = onToggleArchive,
                        onRename = onRename,
                        onExport = onExport,
                        onDelete = onDelete,
                    )
                }
                if (recentConversations.isNotEmpty()) {
                    if (pinnedConversations.isNotEmpty()) {
                        item(key = "recent_header") {
                            DrawerSectionHeader(stringResource(R.string.local_ai_recent_chats))
                        }
                    }
                    items(recentConversations, key = { it.id }) { conversation ->
                        ConversationDrawerRow(
                            conversation = conversation,
                            selected = conversation.id == selectedId,
                            onSelect = onSelect,
                            onTogglePin = onTogglePin,
                            onToggleArchive = onToggleArchive,
                            onRename = onRename,
                            onExport = onExport,
                            onDelete = onDelete,
                        )
                    }
                }
                if (archivedConversations.isNotEmpty()) {
                    item(key = "archived_toggle") {
                        TextButton(
                            onClick = { showArchived = !showArchived },
                            modifier = Modifier.padding(horizontal = 4.dp),
                        ) {
                            Text(
                                if (showArchived) {
                                    stringResource(R.string.local_ai_hide_archived)
                                } else {
                                    stringResource(R.string.local_ai_archived_count, archivedConversations.size)
                                },
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_right),
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .size(18.dp)
                                    .graphicsLayer(rotationZ = if (showArchived) 90f else 0f),
                            )
                        }
                    }
                    if (showArchived) {
                        items(archivedConversations, key = { it.id }) { conversation ->
                            ConversationDrawerRow(
                                conversation = conversation,
                                selected = conversation.id == selectedId,
                                onSelect = onSelect,
                                onTogglePin = onTogglePin,
                                onToggleArchive = onToggleArchive,
                                onRename = onRename,
                                onExport = onExport,
                                onDelete = onDelete,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationDrawerRow(
    conversation: AgentConversation,
    selected: Boolean,
    onSelect: (Long) -> Unit,
    onTogglePin: (Long) -> Unit,
    onToggleArchive: (Long) -> Unit,
    onRename: (AgentConversation) -> Unit,
    onExport: (Long) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val dateText = remember(conversation.updatedAt) {
        java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT)
            .format(conversation.updatedAt)
    }
    Surface(
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clickable { onSelect(conversation.id) },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = 48.dp).padding(start = 8.dp, end = 0.dp),
        ) {
            if (conversation.pinned) {
                Text(
                    text = "📌",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            Text(
                text = privateChatText(conversation.title),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = dateText,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp),
            )
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        painterResource(R.drawable.ic_more_vert),
                        contentDescription = stringResource(
                            R.string.local_ai_conversation_options,
                            privateChatText(conversation.title),
                        ),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    if (!conversation.archived) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (conversation.pinned) {
                                            R.string.local_ai_menu_unpin
                                        } else {
                                            R.string.local_ai_menu_pin
                                        },
                                    ),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onTogglePin(conversation.id)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (conversation.archived) {
                                        R.string.local_ai_menu_unarchive
                                    } else {
                                        R.string.local_ai_menu_archive
                                    },
                                ),
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleArchive(conversation.id)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.local_ai_menu_rename)) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_edit),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRename(conversation)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.local_ai_menu_export)) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_share),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onExport(conversation.id)
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.screenshot_import_delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete_forever),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            confirmDelete = true
                        },
                    )
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.local_ai_delete_all_chats), style = MaterialTheme.typography.titleLarge) },
            text = { Text(privateChatText(conversation.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(conversation.id)
                        confirmDelete = false
                    },
                ) {
                    Text(
                        stringResource(R.string.screenshot_import_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.screenshot_import_skip))
                }
            },
        )
    }
}

// ChatGPT/Gemini-style messages: user turns are right-aligned bubbles, assistant
// turns are plain full-width text (no bubble) with the chart rendered inline in a
// card under the text when the answer carries one.
@Composable
private fun privateChatText(text: String): String =
    if (NumberDisplayConfig.maskAmounts && text.any { it.isDigit() }) {
        stringResource(R.string.amounts_hidden)
    } else text

@Composable
internal fun MessageBubble(
    message: AgentMessage,
    userName: String = "",
    chartSpecJson: String? = null,
    onChartClick: (() -> Unit)? = null,
    onListen: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onRegenerate: (() -> Unit)? = null,
) {
    val isUser = message.role == AgentMessageRole.USER
    val visibleContent = privateChatText(message.content)
    if (isUser) {
        Row(
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (onEdit != null) {
                IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.local_ai_edit_message),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(
                    topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 4.dp,
                ),
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 320.dp),
            ) {
                Text(
                    text = visibleContent,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            ProfileAvatar(
                name = userName,
                size = 32.dp,
                initialsStyle = MaterialTheme.typography.labelLarge,
            )
        }
        return
    }

    val chartSpec = remember(chartSpecJson) {
        chartSpecJson?.let { ChartSpecParser.parse(it) }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            // Assistant identity tile (Pennywise chat pattern): tonal circle left of text.
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = androidx.compose.foundation.shape.CircleShape,
                modifier = Modifier.size(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_comment),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f).padding(top = 4.dp)) {
                val rendered = remember(visibleContent) { renderMarkdownLite(visibleContent) }
                val links = remember(rendered) { linkRanges(rendered.text) }
                if (links.isEmpty()) {
                    Text(
                        text = rendered,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                } else {
                    val linkColor = MaterialTheme.colorScheme.primary
                    val linked = remember(rendered, links, linkColor) {
                        AnnotatedString.Builder(rendered).apply {
                            links.forEach { range ->
                                addStyle(
                                    SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
                                    range.first,
                                    range.last + 1,
                                )
                            }
                        }.toAnnotatedString()
                    }
                    val context = LocalContext.current
                    ClickableText(text = linked, style = MaterialTheme.typography.bodyLarge) { offset ->
                        links.firstOrNull { offset in it }?.let { range ->
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(rendered.text.substring(range))),
                                )
                            }
                        }
                    }
                }
                // Failed/stopped replies used to render exactly like a completed
                // answer; say so instead of presenting a truncated reply as final.
                if (!isUser &&
                    (message.status == AgentMessageStatus.FAILED ||
                        message.status == AgentMessageStatus.CANCELLED)
                ) {
                    Text(
                        text = stringResource(
                            if (message.status == AgentMessageStatus.FAILED) {
                                R.string.chat_reply_failed
                            } else {
                                R.string.chat_reply_stopped
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (chartSpec != null && !NumberDisplayConfig.maskAmounts) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clickable(enabled = onChartClick != null) { onChartClick?.invoke() },
                    ) {
                        Box(Modifier.padding(12.dp)) {
                            ChartSpecView(spec = chartSpec)
                        }
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    val clipboard = LocalClipboardManager.current
                    IconButton(
                        onClick = { clipboard.setText(AnnotatedString(visibleContent)) },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_content_copy),
                            contentDescription = stringResource(R.string.chat_copy_message),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (onListen != null) {
                        TextButton(onClick = onListen, modifier = Modifier.padding(top = 4.dp)) {
                            Text(stringResource(R.string.local_ai_listen))
                        }
                    }
                    if (onRegenerate != null) {
                        TextButton(onClick = onRegenerate, modifier = Modifier.padding(top = 4.dp)) {
                            Icon(
                                painterResource(R.drawable.ic_refresh),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                stringResource(R.string.local_ai_regenerate),
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingDeleteCard(
    draft: PendingDeleteDraft,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val tx = draft.transaction
    val details = remember(tx, NumberDisplayConfig.maskAmounts) {
        buildString {
            append(NumberDisplayConfig.displayAmount(tx.value.setScale(2, java.math.RoundingMode.HALF_EVEN).toPlainString()))
            if (tx.comment.isNotBlank()) append(" — ").append(tx.comment)
            append(" · ")
            append(
                java.text.DateFormat.getDateTimeInstance(
                    java.text.DateFormat.MEDIUM,
                    java.text.DateFormat.SHORT,
                ).format(tx.date),
            )
        }
    }
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                stringResource(R.string.local_ai_delete_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = details,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.local_ai_draft_cancel))
                }
                PrimaryAction(onClick = onConfirm, modifier = Modifier.padding(start = 8.dp)) {
                    Text(stringResource(R.string.local_ai_delete_confirm))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PendingDraftCard(
    draft: PendingTransactionDraft,
    error: DraftValidationError? = null,
    onChange: (PendingTransactionDraft) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                stringResource(R.string.local_ai_draft_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                FilterChip(
                    selected = !draft.isIncome,
                    onClick = { onChange(draft.copy(isIncome = false)) },
                    label = { Text(stringResource(R.string.local_ai_draft_expense)) },
                )
                FilterChip(
                    selected = draft.isIncome,
                    // Income rows never carry a spend category: clear it when switching
                    // so the hidden chip row cannot leave a stale value behind.
                    onClick = { onChange(draft.copy(isIncome = true, category = "")) },
                    label = { Text(stringResource(R.string.local_ai_draft_income)) },
                )
            }
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    shape = MaterialTheme.shapes.large,
                    value = draft.amount,
                    onValueChange = { onChange(draft.copy(amount = it)) },
                    label = { Text(stringResource(R.string.local_ai_draft_amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    shape = MaterialTheme.shapes.large,
                    value = draft.date,
                    onValueChange = { onChange(draft.copy(date = it)) },
                    label = { Text(stringResource(R.string.local_ai_draft_date)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                shape = MaterialTheme.shapes.large,
                value = draft.comment,
                onValueChange = { onChange(draft.copy(comment = it)) },
                label = { Text(stringResource(R.string.local_ai_draft_comment)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            if (draft.isIncome) {
                Text(
                    text = stringResource(R.string.local_ai_draft_income_no_category),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                ) {
                    SpendCategory.entries.forEach { category ->
                        FilterChip(
                            selected = draft.category == category.name,
                            onClick = { onChange(draft.copy(category = category.name)) },
                            label = { Text(stringResource(category.labelRes)) },
                        )
                    }
                }
            }
            if (error != null) {
                Text(
                    text = stringResource(
                        when (error) {
                            DraftValidationError.AMOUNT_INVALID -> R.string.local_ai_draft_error_amount
                            DraftValidationError.AMOUNT_TOO_LARGE -> R.string.local_ai_draft_error_amount_limit
                            DraftValidationError.DATE_INVALID -> R.string.local_ai_draft_error_date
                            DraftValidationError.CATEGORY_NOT_ALLOWED_FOR_INCOME ->
                                R.string.local_ai_draft_error_income_category
                            DraftValidationError.CATEGORY_UNKNOWN ->
                                R.string.local_ai_draft_error_unknown_category
                            DraftValidationError.COMMENT_TOO_LONG ->
                                R.string.local_ai_draft_error_comment
                            DraftValidationError.RULE_BLOCKED ->
                                R.string.local_ai_draft_error_rule_blocked
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.local_ai_draft_cancel))
                }
                val hapticFeedback = LocalHapticFeedback.current
                PrimaryAction(
                    onClick = {
                        // Tactile confirmation when the draft is applied (Pennywise pattern).
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        onConfirm()
                    },
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Text(stringResource(R.string.local_ai_draft_confirm))
                }
            }
        }
    }
}
