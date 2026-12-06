package com.danilkinkin.buckwheat.agent.settings

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.entities.AgentArtifactKind
import com.danilkinkin.buckwheat.data.entities.AgentConversation
import com.danilkinkin.buckwheat.data.entities.AgentMessage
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
    val showStreaming = isGenerating && selectedId != null && streaming.conversationId == selectedId
    val roleFilter by viewModel.roleFilter.collectAsState()

    var input by remember { mutableStateOf("") }
    var showConversations by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<AgentConversation?>(null) }
    var renameText by remember { mutableStateOf("") }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.local_ai_chat_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { showConversations = true }) {
                    Text(stringResource(R.string.local_ai_chats))
                }
                Button(
                    onClick = viewModel::createConversation,
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Text(stringResource(R.string.local_ai_new_chat))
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

            if (!localAiEnabled) {
                Text(
                    text = stringResource(R.string.local_ai_chat_model_off),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(messages, key = { it.id }) { message ->
                        Column {
                            MessageBubble(message)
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
private fun MessageBubble(message: AgentMessage) {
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
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}
