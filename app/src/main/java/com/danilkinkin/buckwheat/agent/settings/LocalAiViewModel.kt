package com.danilkinkin.buckwheat.agent.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.danilkinkin.buckwheat.agent.download.ModelDownloader
import com.danilkinkin.buckwheat.agent.download.ModelDownloadWorker
import com.danilkinkin.buckwheat.agent.insights.InsightsWorker
import com.danilkinkin.buckwheat.agent.engine.AgentBackend
import com.danilkinkin.buckwheat.agent.engine.EngineState
import com.danilkinkin.buckwheat.agent.engine.LocalLlmEngine
import com.danilkinkin.buckwheat.agent.model.DeviceSupport
import com.danilkinkin.buckwheat.agent.model.ModelCatalog
import com.danilkinkin.buckwheat.agent.model.ModelStore
import com.danilkinkin.buckwheat.data.dao.AgentConversationDao
import com.danilkinkin.buckwheat.di.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

sealed interface DownloadUiState {
    data object Idle : DownloadUiState
    data class Running(val progress: Float, val workId: String) : DownloadUiState
    data class Failed(val message: String) : DownloadUiState
}

data class LocalAiUiState(
    val enabled: Boolean = false,
    val selectedModelId: String = ModelCatalog.default.id,
    val backend: AgentBackend = AgentBackend.AUTO,
    val wifiOnly: Boolean = true,
    val bigContext: Boolean = false,
    val insightsEnabled: Boolean = false,
    val acceptedLicenses: Set<String> = emptySet(),
    val installedModelIds: Set<String> = emptySet(),
    val installedBytes: Long = 0,
    val engineState: EngineState = EngineState.Idle,
    val deviceSupported: Boolean = true,
    val download: DownloadUiState = DownloadUiState.Idle,
)

// Settings state for the on-device agent (plan §11). All toggles are persisted through
// SettingsRepository (DataStore, default off) and exposed as one StateFlow so Compose
// recomposes on change. The engine is the injected singleton — never constructed here —
// so unloading actually unloads the model that chat answers use.
@HiltViewModel
class LocalAiViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val modelStore: ModelStore,
    private val engine: LocalLlmEngine,
    private val conversationDao: AgentConversationDao,
) : ViewModel() {

    private data class InstalledInfo(
        val modelIds: Set<String> = emptySet(),
        val bytes: Long = 0,
    )

    private val installedInfo = MutableStateFlow(InstalledInfo())
    private val downloadState = MutableStateFlow<DownloadUiState>(DownloadUiState.Idle)
    private var downloadJob: Job? = null

    private val deviceSupported: Boolean = DeviceSupport.check(context).supported

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<LocalAiUiState> = combine(
        listOf(
            settingsRepository.isLocalAiEnabled(),
            settingsRepository.getLocalAiModelId(),
            settingsRepository.getLocalAiBackend(),
            settingsRepository.isLocalAiWifiOnly(),
            settingsRepository.getLocalAiLicenseAccepted(),
            engine.state,
            installedInfo,
            downloadState,
            settingsRepository.isLocalAiBigContext(),
            settingsRepository.isLocalAiInsightsEnabled(),
        )
    ) { values ->
        LocalAiUiState(
            enabled = values[0] as Boolean,
            selectedModelId = ModelCatalog.byId(values[1] as String).id,
            backend = runCatching {
                AgentBackend.valueOf(values[2] as String)
            }.getOrDefault(AgentBackend.AUTO),
            wifiOnly = values[3] as Boolean,
            acceptedLicenses = values[4] as Set<String>,
            engineState = values[5] as EngineState,
            installedModelIds = (values[6] as InstalledInfo).modelIds,
            installedBytes = (values[6] as InstalledInfo).bytes,
            deviceSupported = deviceSupported,
            download = values[7] as DownloadUiState,
            bigContext = values[8] as Boolean,
            insightsEnabled = values[9] as Boolean,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalAiUiState(deviceSupported = deviceSupported))

    init {
        refreshInstalled()
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.switchLocalAiEnabled(enabled)
            if (!enabled) withContext(Dispatchers.Default) { engine.unload() }
        }
    }

    fun selectModel(modelId: String) {
        val model = ModelCatalog.byId(modelId)
        if (model.id != modelId) return
        viewModelScope.launch {
            settingsRepository.setLocalAiModelId(model.id)
            withContext(Dispatchers.Default) { engine.unload() }
        }
    }

    fun selectBackend(backend: AgentBackend) {
        viewModelScope.launch {
            settingsRepository.setLocalAiBackend(backend.name)
            withContext(Dispatchers.Default) { engine.unload() }
        }
    }

    fun setWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch { settingsRepository.switchLocalAiWifiOnly(wifiOnly) }
    }

    fun setBigContext(bigContext: Boolean) {
        viewModelScope.launch {
            settingsRepository.switchLocalAiBigContext(bigContext)
            withContext(Dispatchers.Default) { engine.unload() }
        }
    }

    fun setInsightsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.switchLocalAiInsightsEnabled(enabled)
            if (enabled) InsightsWorker.enqueue(context) else InsightsWorker.cancel(context)
        }
    }

    // Install a user-picked .litertlm file (SAF, plan §4). The catalog model is matched
    // by exact byte size; when the catalog carries a sha256 the copy is verified first.
    fun importModelFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            downloadState.value = DownloadUiState.Running(0f, "saf-import")
            try {
                val size = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
                val model = ModelCatalog.modelForSize(size)
                if (model == null) {
                    downloadState.value = DownloadUiState.Failed(
                        "That file does not match a known model ($size bytes)."
                    )
                    return@launch
                }
                val partFile = modelStore.pendingFileFor(model)
                val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                    partFile.outputStream().use { output -> input.copyTo(output) }
                } ?: 0L
                if (copied != model.sizeBytes) {
                    partFile.delete()
                    downloadState.value = DownloadUiState.Failed("Copied file size does not match the model.")
                    return@launch
                }
                if (model.sha256 != null) {
                    val actual = ModelDownloader.sha256Hex(partFile)
                    if (!actual.equals(model.sha256, ignoreCase = true)) {
                        partFile.delete()
                        downloadState.value = DownloadUiState.Failed("File checksum does not match the model.")
                        return@launch
                    }
                }
                val finalFile = modelStore.fileFor(model)
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                modelStore.deleteEngineCache()
                downloadState.value = DownloadUiState.Idle
                refreshInstalled()
            } catch (e: Exception) {
                downloadState.value = DownloadUiState.Failed(e.message ?: "Import failed")
            }
        }
    }

    fun acceptLicense(modelId: String) {
        viewModelScope.launch { settingsRepository.acceptLocalAiLicense(modelId) }
    }

    fun downloadSelected() {
        val state = uiState.value
        val model = ModelCatalog.byId(state.selectedModelId)
        if (modelStore.isInstalled(model)) {
            refreshInstalled()
            return
        }
        if (!state.deviceSupported) {
            downloadState.value = DownloadUiState.Failed(
                "This device does not meet the minimum requirements for on-device AI (Android 11+, about 6 GB RAM and 2 GB free storage)."
            )
            return
        }
        if (model.requiresLicenseAcceptance && model.id !in state.acceptedLicenses) {
            downloadState.value = DownloadUiState.Failed("Please accept the ${model.licenseName} before downloading.")
            return
        }

        downloadJob?.cancel()
        val workId: UUID = ModelDownloadWorker.enqueue(context, model, state.wifiOnly)
        downloadState.value = DownloadUiState.Running(0f, workId.toString())
        downloadJob = viewModelScope.launch {
            try {
                ModelDownloadWorker.observe(context, workId).collect { info ->
                    if (info == null) return@collect
                    when {
                        info.state == WorkInfo.State.SUCCEEDED -> {
                            downloadState.update { DownloadUiState.Idle }
                            refreshInstalled()
                        }
                        info.state.isFinished -> {
                            val message = info.outputData.getString(ModelDownloadWorker.KEY_ERROR)
                                ?: "Download failed."
                            downloadState.value = DownloadUiState.Failed(message)
                            refreshInstalled()
                        }
                        else -> {
                            val progress = info.progress.getFloat(ModelDownloadWorker.KEY_PROGRESS, 0f)
                            downloadState.value = DownloadUiState.Running(progress, workId.toString())
                        }
                    }
                }
            } catch (e: Exception) {
                if (downloadState.value is DownloadUiState.Running) {
                    downloadState.value = DownloadUiState.Failed(e.message ?: "Download failed")
                }
            }
        }
    }

    fun cancelDownload() {
        val running = downloadState.value as? DownloadUiState.Running ?: return
        runCatching { ModelDownloadWorker.cancel(context, UUID.fromString(running.workId)) }
        downloadJob?.cancel()
        downloadState.value = DownloadUiState.Idle
    }

    fun deleteModel(modelId: String) {
        val model = ModelCatalog.byId(modelId)
        viewModelScope.launch(Dispatchers.IO) {
            if (uiState.value.selectedModelId == model.id) engine.unload()
            modelStore.delete(model)
            modelStore.deleteEngineCache()
            refreshInstalled()
        }
    }

    fun deleteAllData() {
        viewModelScope.launch(Dispatchers.IO) {
            downloadJob?.cancel()
            engine.unload()
            modelStore.deleteAll()
            conversationDao.deleteAll()
            downloadState.value = DownloadUiState.Idle
            refreshInstalled()
        }
    }

    fun deleteAllConversations() {
        viewModelScope.launch { conversationDao.deleteAll() }
    }

    fun refreshInstalled() {
        viewModelScope.launch(Dispatchers.IO) {
            installedInfo.value = InstalledInfo(
                modelIds = modelStore.installedModels().map { it.id }.toSet(),
                bytes = modelStore.installedBytes(),
            )
        }
    }

    suspend fun persistedBackend(): AgentBackend = runCatching {
        AgentBackend.valueOf(settingsRepository.getLocalAiBackend().first())
    }.getOrDefault(AgentBackend.AUTO)
}
