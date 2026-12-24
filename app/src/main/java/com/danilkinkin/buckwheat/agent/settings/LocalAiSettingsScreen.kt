package com.danilkinkin.buckwheat.agent.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.engine.AgentBackend
import com.danilkinkin.buckwheat.agent.engine.EngineState
import com.danilkinkin.buckwheat.agent.model.LocalModel
import com.danilkinkin.buckwheat.agent.model.ModelCatalog
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.base.SectionTitle
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.ui.LocalAppearance

const val LOCAL_AI_SETTINGS_SHEET = "local_ai_settings"

// Settings sheet for the on-device agent (plan §11). Every control writes through
// LocalAiViewModel into DataStore; the master switch defaults off and nothing is
// downloaded or loaded until the user opts in.
@Composable
fun LocalAiSettingsSheet(
    appViewModel: AppViewModel = hiltViewModel(),
    viewModel: LocalAiViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val hfTokenSaved by viewModel.hfTokenSaved.collectAsState()
    var hfTokenText by remember { mutableStateOf("") }
    val context = LocalContext.current
    val notificationsPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) viewModel.setInsightsEnabled(true) }
    val safPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importModelFromUri(uri) }
    var licenseCandidate by remember { mutableStateOf<LocalModel?>(null) }
    var deleteModelCandidate by remember { mutableStateOf<LocalModel?>(null) }
    var confirmDeleteChats by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )
    val topPadding = LocalBottomSheetScrollState.current.topPadding

    Surface(Modifier.padding(top = topPadding)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = navigationBarHeight)
        ) {
            SheetHeading(stringResource(R.string.local_ai_title))

            if (!state.deviceSupported) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.local_ai_device_unsupported),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            SwitchRow(
                title = stringResource(R.string.local_ai_enable_title),
                description = stringResource(R.string.local_ai_enable_description),
                checked = state.enabled,
                onCheckedChange = viewModel::setEnabled,
            )

            SectionTitle(
                stringResource(R.string.local_ai_model_section),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = LocalAppearance.current.spacing.gutter, top = 20.dp, bottom = 4.dp),
            )
            ModelCatalog.all.forEach { model ->
                val installed = model.id in state.installedModelIds
                val downloading = (state.download as? DownloadUiState.Running)?.let { running ->
                    // Progress belongs to the model recorded at enqueue time; fall
                    // back to selection only while a SAF import has no modelId yet.
                    running.workId.isNotEmpty() &&
                        (running.modelId == model.id ||
                            (running.modelId.isEmpty() && state.selectedModelId == model.id))
                } ?: false
                val statusText = when {
                    state.engineState is EngineState.Ready &&
                        (state.engineState as EngineState.Ready).modelId == model.id ->
                        stringResource(R.string.local_ai_model_ready)
                    installed -> stringResource(R.string.local_ai_model_downloaded)
                    downloading && (state.download as DownloadUiState.Running).isWaiting ->
                        stringResource(R.string.local_ai_model_waiting)
                    downloading -> stringResource(
                        R.string.local_ai_model_downloading,
                        ((state.download as DownloadUiState.Running).progress * 100).toInt().toString(),
                    )
                    else -> stringResource(R.string.local_ai_model_not_downloaded)
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (state.selectedModelId == model.id) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = 6.dp),
                ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(model.displayName, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = stringResource(
                                    R.string.local_ai_model_meta,
                                    formatBytes(model.sizeBytes),
                                    model.licenseName,
                                    model.contextTokens,
                                    statusText,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (state.deviceSupported && state.recommendedModelId == model.id) {
                                Text(
                                    text = stringResource(R.string.local_ai_model_recommended),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                        when {
                            downloading -> TextButton(onClick = viewModel::cancelDownload) {
                                Text(stringResource(R.string.local_ai_cancel_download))
                            }
                            installed -> TextButton(onClick = { deleteModelCandidate = model }) {
                                Text(stringResource(R.string.local_ai_delete_model))
                            }
                            else -> TextButton(onClick = {
                                if (model.requiresLicenseAcceptance && model.id !in state.acceptedLicenses) {
                                    licenseCandidate = model
                                } else {
                                    // One call: the VM persists the selection, then
                                    // enqueues THIS model (no stale-state race).
                                    viewModel.downloadModel(model.id)
                                }
                            }) {
                                Text(stringResource(R.string.local_ai_download))
                            }
                        }
                    }
                    if (downloading) {
                        val running = state.download as DownloadUiState.Running
                        if (running.isWaiting) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { running.progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                            )
                        }
                    }
                    if (installed && state.selectedModelId != model.id) {
                        TextButton(onClick = { viewModel.selectModel(model.id) }) {
                            Text(stringResource(R.string.local_ai_use_model))
                        }
                    } else if (installed) {
                        Text(
                            text = stringResource(R.string.local_ai_selected),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                }
            }

            OutlinedButton(
                onClick = { safPicker.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.local_ai_pick_model))
            }

            val downloadError = state.download as? DownloadUiState.Failed
            if (downloadError != null) {
                Text(
                    text = downloadError.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = 8.dp),
                )
            }

            // Gated models (Gemma) refuse anonymous downloads (HTTP 401). The user's own
            // Hugging Face read token unlocks them; it never leaves this phone except
            // as the Authorization header to huggingface.co itself.
            SectionTitle(
                stringResource(R.string.hf_token_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = LocalAppearance.current.spacing.gutter, top = 20.dp, bottom = 4.dp),
            )
            Column(Modifier.padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = 4.dp)) {
                OutlinedTextField(
                    shape = MaterialTheme.shapes.large,
                    value = hfTokenText,
                    onValueChange = { hfTokenText = it },
                    label = { Text(stringResource(R.string.hf_token_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (hfTokenSaved) {
                    Text(
                        text = stringResource(R.string.hf_token_saved),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.hf_token_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Button(
                    onClick = {
                        viewModel.saveHfToken(hfTokenText)
                        hfTokenText = ""
                    },
                    enabled = hfTokenText.isNotBlank(),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(stringResource(R.string.hf_token_save))
                }
                if (hfTokenSaved) {
                    TextButton(
                        onClick = { viewModel.saveHfToken("") },
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(
                            stringResource(R.string.hf_token_remove),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            SectionTitle(
                stringResource(R.string.local_ai_backend_section),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = LocalAppearance.current.spacing.gutter, top = 20.dp, bottom = 4.dp),
            )
            AgentBackend.entries.forEach { backend ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = state.backend == backend,
                            role = Role.RadioButton,
                            onClick = { viewModel.selectBackend(backend) },
                        )
                        .padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = 4.dp),
                ) {
                    RadioButton(
                        selected = state.backend == backend,
                        onClick = null,
                        modifier = Modifier.padding(12.dp),
                    )
                    Text(
                        text = when (backend) {
                            AgentBackend.AUTO -> stringResource(R.string.local_ai_backend_auto)
                            AgentBackend.CPU -> stringResource(R.string.local_ai_backend_cpu)
                            AgentBackend.GPU -> stringResource(R.string.local_ai_backend_gpu)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            // The engine reports the backend it actually loaded: GPU asked but CPU
            // loaded means the GPU init failed and the CPU retry succeeded.
            if (state.backend == AgentBackend.GPU && state.effectiveBackend == AgentBackend.CPU) {
                Text(
                    text = stringResource(R.string.local_ai_backend_gpu_fallback),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        horizontal = LocalAppearance.current.spacing.gutter,
                        vertical = 4.dp,
                    ),
                )
            }

            SwitchRow(
                title = stringResource(R.string.local_ai_wifi_only_title),
                description = stringResource(R.string.local_ai_wifi_only_description),
                checked = state.wifiOnly,
                onCheckedChange = viewModel::setWifiOnly,
            )

            SwitchRow(
                title = stringResource(R.string.local_ai_big_context),
                description = stringResource(R.string.local_ai_big_context_desc),
                checked = state.bigContext,
                onCheckedChange = viewModel::setBigContext,
            )

            SwitchRow(
                title = stringResource(R.string.local_ai_insights_toggle),
                description = stringResource(R.string.local_ai_insights_toggle_desc),
                checked = state.insightsEnabled,
                onCheckedChange = { enabled ->
                    if (!enabled) {
                        viewModel.setInsightsEnabled(false)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context, Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationsPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.setInsightsEnabled(true)
                    }
                },
            )

            Text(
                text = stringResource(R.string.local_ai_storage, formatBytes(state.installedBytes)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = 8.dp),
            )

            if (state.installedBytes > 0) {
                val totalBytes = ModelCatalog.all.sumOf { it.sizeBytes }
                if (totalBytes > 0) {
                    LinearProgressIndicator(
                        progress = {
                            (state.installedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = 4.dp),
                    )
                }
            }

            Column(Modifier.padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = 8.dp)) {
                Button(
                    onClick = {
                        appViewModel.openSheet(PathState(AGENT_CHAT_SHEET))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.local_ai_open_chat))
                }
                TextButton(
                    onClick = { confirmDeleteChats = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.local_ai_delete_all_chats), color = MaterialTheme.colorScheme.error)
                }
                TextButton(
                    onClick = { confirmDeleteAll = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.local_ai_delete_all_data),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.local_ai_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }

    licenseCandidate?.let { model ->
        AlertDialog(
            onDismissRequest = { licenseCandidate = null },
            title = { Text(stringResource(R.string.local_ai_license_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("${model.displayName} is distributed under ${model.licenseName}. ${model.licenseUrl}")
                    if (model.requiresLicenseAcceptance) {
                        Text(
                            text = stringResource(R.string.local_ai_license_gated_note),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        // Accept + select + download in ONE VM call: persisting happens
                        // before enqueueing, so the license check and the enqueued
                        // model can never race the dialog dismissal (the old trio of
                        // async calls read stale state and could crash on tap).
                        licenseCandidate = null
                        viewModel.downloadModel(model.id, acceptLicenseNow = true)
                    }
                ) {
                    Text(stringResource(R.string.local_ai_license_accept))
                }
            },
            dismissButton = {
                TextButton(onClick = { licenseCandidate = null }) {
                    Text(stringResource(R.string.screenshot_import_skip))
                }
            },
        )
    }

    deleteModelCandidate?.let { model ->
        AlertDialog(
            onDismissRequest = { deleteModelCandidate = null },
            title = { Text(stringResource(R.string.local_ai_delete_model_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.local_ai_delete_model_text,
                        model.displayName,
                        formatBytes(model.sizeBytes),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteModel(model.id)
                        deleteModelCandidate = null
                    },
                ) {
                    Text(
                        stringResource(R.string.screenshot_import_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteModelCandidate = null }) {
                    Text(stringResource(R.string.screenshot_import_skip))
                }
            },
        )
    }

    if (confirmDeleteChats) {
        AlertDialog(
            onDismissRequest = { confirmDeleteChats = false },
            title = { Text(stringResource(R.string.local_ai_delete_all_chats)) },
            text = { Text(stringResource(R.string.local_ai_disclaimer)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteAllConversations()
                        confirmDeleteChats = false
                    }
                ) {
                    Text(stringResource(R.string.screenshot_import_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteChats = false }) {
                    Text(stringResource(R.string.screenshot_import_skip))
                }
            },
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text(stringResource(R.string.local_ai_delete_all_data)) },
            text = { Text(stringResource(R.string.local_ai_disclaimer)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteAllData()
                        confirmDeleteAll = false
                    }
                ) {
                    Text(stringResource(R.string.screenshot_import_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) {
                    Text(stringResource(R.string.screenshot_import_skip))
                }
            },
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = LocalAppearance.current.spacing.gutter, vertical = LocalAppearance.current.spacing.gap),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = checked, onCheckedChange = null)
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "${bytes / (1024L * 1024L)} MB"
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}
