package com.danilkinkin.buckwheat.agent.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.danilkinkin.buckwheat.agent.engine.EngineState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.entities.AgentArtifactKind
import com.danilkinkin.buckwheat.data.entities.AgentConversation
import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import kotlinx.coroutines.launch

const val AGENT_CHAT_SHEET = "agent_chat"

// Chat sheet for the on-device agent (plan §8/§13). Messages, streaming and role filtering
// all come from ChatViewModel StateFlows; charts open in the chart sheet with the exact
// spec JSON persisted on the assistant message.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentChatSheet(
    appViewModel: AppViewModel = hiltViewModel(),
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val conversations by viewModel.conversations.collectAsState()
    val archivedConversations by viewModel.archivedConversations.collectAsState()
    val selectedId by viewModel.selectedConversationId.collectAsState()
    val messages by viewModel.filteredMessages.collectAsState()
    val allMessages by viewModel.messages.collectAsState()
    val artifactsByMessage by viewModel.artifactsByMessage.collectAsState()
    val streaming by viewModel.streaming.collectAsState()
    val isGenerating by viewModel.isGenerating.collectAsState()
    val localAiEnabled by viewModel.localAiEnabled.collectAsState()
    val engineState by viewModel.engineState.collectAsState()
    LaunchedEffect(localAiEnabled) {
        if (localAiEnabled) viewModel.checkEngineAvailability()
    }
    val showStreaming = isGenerating && selectedId != null && streaming.conversationId == selectedId
    val roleFilter by viewModel.roleFilter.collectAsState()
    val pendingDraft by viewModel.pendingDraft.collectAsState()
    val undoableUid by viewModel.undoableUid.collectAsState()
    val undoableDeleted by viewModel.undoableDeleted.collectAsState()
    val insights by viewModel.insights.collectAsState()
    val yearReviewChart by viewModel.yearReviewChart.collectAsState()
    val listState = rememberLazyListState()

    var input by remember { mutableStateOf("") }
    var showConversations by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<AgentConversation?>(null) }
    var renameText by remember { mutableStateOf("") }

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
    LaunchedEffect(messages.size, pendingDraft, showStreaming) {
        val lastIndex = messages.size +
            (if (showStreaming) 1 else 0) +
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
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.local_ai_chat_title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = viewModel::createConversation) {
                    Text(stringResource(R.string.local_ai_new_chat))
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 8.dp),
            ) {
                OutlinedButton(onClick = { showConversations = true }) {
                    Text(stringResource(R.string.local_ai_chats))
                }
                OutlinedButton(onClick = viewModel::yearReview) {
                    Text(stringResource(R.string.local_ai_year_review))
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 10.dp),
            ) {
                ChatViewModel.ROLE_FILTERS.forEach { filter ->
                    FilterChip(
                        selected = roleFilter == filter,
                        onClick = { viewModel.setRoleFilter(filter) },
                        label = { Text(filter) },
                    )
                }
            }

            // Honest AI state: “off” alone hid the common cases (enabled but model not
            // downloaded / still loading / failed to load), which made every answer
            // look predefined with no explanation.
            val aiBanner = when {
                !localAiEnabled -> stringResource(R.string.local_ai_chat_model_off)
                engineState is EngineState.NotDownloaded ->
                    stringResource(R.string.local_ai_chat_model_not_downloaded)
                engineState is EngineState.Loading -> stringResource(R.string.local_ai_chat_model_loading)
                engineState is EngineState.Error ->
                    stringResource(R.string.local_ai_chat_model_error, (engineState as EngineState.Error).message)
                else -> null
            }
            if (aiBanner != null) {
                Text(
                    text = aiBanner,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }

            if (insights.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            stringResource(R.string.local_ai_insights_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        insights.take(3).forEach { insight ->
                            Text(
                                text = "${insight.title}: ${insight.body}",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }

            if (allMessages.isEmpty() && !isGenerating) {
                Text(
                    text = stringResource(R.string.local_ai_chat_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .heightIn(min = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(messages, key = { it.id }) { message ->
                        Column {
                            MessageBubble(
                                message,
                                onListen = if (message.role == AgentMessageRole.ASSISTANT && ttsReady) {
                                    {
                                        tts?.speak(message.content, TextToSpeech.QUEUE_FLUSH, null, "msg-${message.id}")
                                    }
                                } else {
                                    null
                                },
                            )
                            artifactsByMessage[message.id].orEmpty()
                                .firstOrNull { it.kind == AgentArtifactKind.CHART }
                                ?.let { artifact ->
                                    OutlinedButton(
                                        onClick = {
                                            appViewModel.openSheet(
                                                PathState(
                                                    AGENT_CHART_SHEET,
                                                    args = mapOf("specJson" to artifact.specJson),
                                                )
                                            )
                                        },
                                        modifier = Modifier.padding(top = 4.dp),
                                    ) {
                                        Text(stringResource(R.string.local_ai_chart_title))
                                    }
                                }
                        }
                    }
                    if (showStreaming) {
                        item(key = "streaming") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator()
                                Text(
                                    text = streaming.text.ifBlank { "…" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(start = 12.dp),
                                )
                            }
                        }
                    }
                    // Inside the list (not pinned below it) so the card scrolls into
                    // view instead of pushing its buttons off the sheet.
                    pendingDraft?.let { draft ->
                        item(key = "pending_draft") {
                            PendingDraftCard(
                                draft = draft,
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
            undoableDeleted?.let {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(
                        stringResource(R.string.local_ai_deleted),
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 12.dp),
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text(stringResource(R.string.local_ai_chat_hint)) },
                    modifier = Modifier.weight(1f),
                )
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
                if (isGenerating) {
                    Button(
                        onClick = viewModel::stopGeneration,
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        Text(stringResource(R.string.local_ai_chat_stop))
                    }
                } else {
                    Button(
                        onClick = {
                            viewModel.send(input)
                            input = ""
                        },
                        enabled = input.isNotBlank(),
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        Text(stringResource(R.string.local_ai_chat_send))
                    }
                }
            }
        }
    }

    if (showConversations) {
        AlertDialog(
            onDismissRequest = { showConversations = false },
            title = { Text(stringResource(R.string.local_ai_chats)) },
            text = {
                Column {
                    val visible = if (showArchived) archivedConversations else conversations
                    if (visible.isEmpty()) {
                        Text(stringResource(R.string.local_ai_chat_empty))
                    }
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(visible, key = { it.id }) { conversation ->
                            Column(Modifier.padding(vertical = 4.dp)) {
                                Text(
                                    text = (if (conversation.pinned) "📌 " else "") + conversation.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.selectConversation(conversation.id)
                                            showConversations = false
                                        }
                                        .padding(vertical = 6.dp),
                                )
                                Row {
                                    if (!conversation.archived) {
                                        TextButton(onClick = { viewModel.togglePin(conversation.id) }) {
                                            Text("Pin")
                                        }
                                    }
                                    TextButton(onClick = { viewModel.toggleArchive(conversation.id) }) {
                                        Text(if (conversation.archived) "Unarchive" else "Archive")
                                    }
                                    TextButton(
                                        onClick = {
                                            renameTarget = conversation
                                            renameText = conversation.title
                                        }
                                    ) {
                                        Text("Rename")
                                    }
                                    TextButton(onClick = { shareExport(conversation.id) }) {
                                        Text("Export")
                                    }
                                    TextButton(onClick = { viewModel.deleteConversation(conversation.id) }) {
                                        Text(
                                            stringResource(R.string.screenshot_import_delete),
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (archivedConversations.isNotEmpty()) {
                        TextButton(onClick = { showArchived = !showArchived }) {
                            Text(if (showArchived) stringResource(R.string.local_ai_chats) else "Archived (${archivedConversations.size})")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showConversations = false }) {
                    Text(stringResource(R.string.screenshot_import_skip))
                }
            },
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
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
                    Text(stringResource(R.string.local_ai_chat_send))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(stringResource(R.string.screenshot_import_skip))
                }
            },
        )
    }
}

@Composable
private fun MessageBubble(message: AgentMessage, onListen: (() -> Unit)? = null) {
    val isUser = message.role == AgentMessageRole.USER
    Row(
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Surface(
            color = if (isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            contentColor = if (isUser) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (onListen != null) {
                    TextButton(onClick = onListen, modifier = Modifier.padding(top = 4.dp)) {
                        Text(stringResource(R.string.local_ai_listen))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PendingDraftCard(
    draft: PendingTransactionDraft,
    onChange: (PendingTransactionDraft) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                stringResource(R.string.local_ai_draft_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(Modifier.padding(top = 8.dp)) {
                OutlinedTextField(
                    value = draft.amount,
                    onValueChange = { onChange(draft.copy(amount = it)) },
                    label = { Text(stringResource(R.string.local_ai_draft_amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = draft.date,
                    onValueChange = { onChange(draft.copy(date = it)) },
                    label = { Text(stringResource(R.string.local_ai_draft_date)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
            }
            OutlinedTextField(
                value = draft.comment,
                onValueChange = { onChange(draft.copy(comment = it)) },
                label = { Text(stringResource(R.string.local_ai_draft_comment)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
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
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.local_ai_draft_cancel))
                }
                Button(onClick = onConfirm, modifier = Modifier.padding(start = 8.dp)) {
                    Text(stringResource(R.string.local_ai_draft_confirm))
                }
            }
        }
    }
}
