package com.danilkinkin.buckwheat.agent.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.download.needsDirectRetry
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
import kotlinx.coroutines.currentCoroutineContext 
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

sealed interface DownloadUiState {
    data object Idle : DownloadUiState

    // isWaiting=true while WorkManager holds the work ENQUEUED/BLOCKED (e.g. Wi-Fi-only
    // on mobile data): progress stays 0 and the UI must say WHY instead of “0%”.
    // modelId attributes progress to the right card (empty during early SAF import).
    data class Running(
        val progress: Float,
        val workId: String,
        val isWaiting: Boolean = false,
        val modelId: String = "",
    ) : DownloadUiState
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
    // Actual backend of the loaded engine (Ready only): CPU here while the preference
    // is GPU means the GPU load failed and the engine fell back.
    val effectiveBackend: AgentBackend? = null,
    val deviceSupported: Boolean = true,
    // Suggested by DeviceSupport for this device's RAM; a badge only, never an auto-download
    // and never an override of the user's explicit selection.
    val recommendedModelId: String = ModelCatalog.default.id,
    val download: DownloadUiState = DownloadUiState.Idle,
    val keepModel: Boolean = false,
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

    private val deviceCheck = DeviceSupport.check(context)
    private val deviceSupported: Boolean = deviceCheck.supported
    private val recommendedModelId: String =
        DeviceSupport.recommendedModelId(deviceCheck.totalRamBytes)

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
            settingsRepository.isLocalAiKeepModel(),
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
            effectiveBackend = (values[5] as? EngineState.Ready)?.backend,
            installedModelIds = (values[6] as InstalledInfo).modelIds,
            installedBytes = (values[6] as InstalledInfo).bytes,
            deviceSupported = deviceSupported,
            recommendedModelId = recommendedModelId,
            download = values[7] as DownloadUiState,
            bigContext = values[8] as Boolean,
            insightsEnabled = values[9] as Boolean,
            keepModel = values[10] as Boolean,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        LocalAiUiState(
            deviceSupported = deviceSupported,
            recommendedModelId = recommendedModelId,
        ),
    )

    init {
        viewModelScope.launch(Dispatchers.IO) {
            if (modelStore.keepModelAfterUninstall) {
                runCatching { modelStore.restoreKeptModels() }
            }
            refreshInstalled()
        }
    }

    fun setKeepModel(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.switchLocalAiKeepModel(enabled)
            modelStore.keepModelAfterUninstall = enabled
            if (enabled) {
                modelStore.installedModels().forEach { model ->
                    runCatching { modelStore.copyToKeptCopy(model) }
                }
            } else {
                runCatching { modelStore.deleteAllKeptCopies() }
            }
            refreshInstalled()
        }
    }

    fun setEnabled(enabled: Boolean) {
        if (!enabled && downloadState.value is DownloadUiState.Running) cancelDownload()
        viewModelScope.launch {
            settingsRepository.switchLocalAiEnabled(enabled)
            if (!enabled) withContext(Dispatchers.Default) { engine.unload() }
        }
    }

    fun selectModel(modelId: String) {
        if (downloadState.value is DownloadUiState.Running) return
        val model = ModelCatalog.byId(modelId)
        if (model.id != modelId) return
        downloadState.value = DownloadUiState.Idle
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
        viewModelScope.launch {
            settingsRepository.switchLocalAiWifiOnly(wifiOnly)
            val running = downloadState.value as? DownloadUiState.Running ?: return@launch
            if (running.workId == "saf-import" || running.modelId.isEmpty()) return@launch
            if (wifiOnly) {
                cancelDownload()
            } else if (running.isWaiting && running.workId != "starting") {
                // A queued request retains the original unmetered constraint.
                cancelRunningWork()
                downloadJob?.cancel()
                downloadState.value = DownloadUiState.Idle
                downloadModel(running.modelId)
            }
        }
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
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch(Dispatchers.IO) {
            downloadState.value = DownloadUiState.Running(0f, "saf-import")
            var partFile: java.io.File? = null
            try {
                val size = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
                val model = ModelCatalog.modelForSize(size)
                if (model == null) {
                    downloadState.value = DownloadUiState.Failed(
                        "That file does not match a known model ($size bytes)."
                    )
                    return@launch
                }
                val dest = modelStore.pendingFileFor(model)
                partFile = dest
                val available = runCatching { modelStore.modelsDir.usableSpace }.getOrDefault(0L)
                if (available > 0 && available < model.sizeBytes + 100L * 1024L * 1024L) {
                    dest.delete()
                    downloadState.value = DownloadUiState.Failed("Not enough free space to import this model.")
                    return@launch
                }
                downloadState.value = DownloadUiState.Running(0f, "saf-import", modelId = model.id)
                val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            total += read
                        }
                        output.flush()
                        total
                    }
                } ?: 0L
                if (copied != model.sizeBytes) {
                    dest.delete()
                    downloadState.value = DownloadUiState.Failed("Copied file size does not match the model.")
                    return@launch
                }
                if (model.sha256 != null) {
                    val actual = ModelDownloader.sha256Hex(dest)
                    if (!actual.equals(model.sha256, ignoreCase = true)) {
                        dest.delete()
                        downloadState.value = DownloadUiState.Failed("File checksum does not match the model.")
                        return@launch
                    }
                }
                val finalFile = modelStore.fileFor(model)
                if (!dest.renameTo(finalFile)) {
                    dest.copyTo(finalFile, overwrite = true)
                    dest.delete()
                }
                modelStore.deleteEngineCache()
                downloadState.value = DownloadUiState.Idle
                if (modelStore.keepModelAfterUninstall && modelStore.isInstalled(model)) {
                    runCatching { modelStore.copyToKeptCopy(model) }
                }
                refreshInstalled()
            } catch (e: kotlinx.coroutines.CancellationException) {
                partFile?.delete()
                downloadState.value = DownloadUiState.Idle
                throw e
            } catch (e: Throwable) {
                partFile?.delete()
                downloadState.value = DownloadUiState.Failed(e.message ?: "Import failed")
            }
        }
    }

    fun acceptLicense(modelId: String) {
        viewModelScope.launch { settingsRepository.acceptLocalAiLicense(modelId) }
    }

    fun downloadSelected() {
        downloadModel(uiState.value.selectedModelId)
    }

    // Single entry point for every Download tap (model card + license dialog). Persists
    // the selection (and license acceptance, when the user just accepted) and reads the
    // Wi-Fi preference from DataStore BEFORE enqueueing, all inside one coroutine.
    //
    // The previous flow called selectModel() + acceptLicense() (each its own async
    // launch) and then downloadSelected() synchronously, which read the stale uiState:
    // tapping a gated model's Download could fail — the previous model is restored
    // so chat keeps using the working downloaded model instead of pointing at a
    // file that does not exist. Everything here is caught and reported as Failed instead.
    fun downloadModel(modelId: String, acceptLicenseNow: Boolean = false) {
        if (downloadState.value is DownloadUiState.Running) return
        val model = ModelCatalog.byId(modelId)
        if (model.id != modelId) {
            downloadState.value = DownloadUiState.Failed("Unknown model.")
            return
        }
        downloadJob?.cancel()
        downloadState.value = DownloadUiState.Running(0f, "starting", isWaiting = true, modelId = model.id)
        downloadJob = viewModelScope.launch {
            // Keep an installed model available to chat if this transfer fails.
            var previousModelId = uiState.value.selectedModelId
            suspend fun restorePreviousSelection() {
                if (previousModelId != model.id &&
                    modelStore.isInstalled(ModelCatalog.byId(previousModelId))
                ) {
                    settingsRepository.setLocalAiModelId(previousModelId)
                }
            }
            try {
                previousModelId = settingsRepository.getLocalAiModelId().first()
                if (!settingsRepository.isLocalAiEnabled().first()) {
                    downloadState.value = DownloadUiState.Idle
                    return@launch
                }
                settingsRepository.setLocalAiModelId(model.id)
                if (acceptLicenseNow) {
                    settingsRepository.acceptLocalAiLicense(model.id)
                }
                withContext(Dispatchers.Default) { engine.unload() }

                if (modelStore.isInstalled(model)) {
                    downloadState.value = DownloadUiState.Idle
                    refreshInstalled()
                    return@launch
                }
                if (!deviceSupported) {
                    restorePreviousSelection()
                    downloadState.value = DownloadUiState.Failed(
                        "This device does not meet the minimum requirements for on-device AI (Android 11+, about 6 GB RAM and 2 GB free storage)."
                    )
                    return@launch
                }
                if (model.requiresLicenseAcceptance) {
                    val accepted = settingsRepository.getLocalAiLicenseAccepted().first()
                    if (model.id !in accepted) {
                        restorePreviousSelection()
                        downloadState.value = DownloadUiState.Failed(
                            "Please accept the ${model.licenseName} before downloading."
                        )
                        return@launch
                    }
                }

                val wifiOnly = settingsRepository.isLocalAiWifiOnly().first()
                // Enqueue is asynchronous. Publish its ID before Cancel can run.
                val workId = ModelDownloadWorker.enqueue(context, model, wifiOnly)
                downloadState.value = DownloadUiState.Running(
                    0f, workId.toString(), isWaiting = true, modelId = model.id,
                )
                val finished = ModelDownloadWorker.observe(context, workId).first { info ->
                    if (info == null) return@first false
                    if (!info.state.isFinished) {
                        downloadState.value = DownloadUiState.Running(
                            info.progress.getFloat(ModelDownloadWorker.KEY_PROGRESS, 0f),
                            workId.toString(),
                            isWaiting = info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED,
                            modelId = model.id,
                        )
                    }
                    info.state.isFinished
                } ?: return@launch
                val reason = finished.outputData.getString(ModelDownloadWorker.KEY_ERROR)
                val result = when {
                    finished.state == WorkInfo.State.SUCCEEDED -> DownloadUiState.Idle
                    finished.state == WorkInfo.State.CANCELLED || reason == "Download cancelled" ->
                        DownloadUiState.Idle
                    needsDirectRetry(finished.state, reason) && settingsRepository.isLocalAiEnabled().first() -> {
                        // Only after a terminal scheduler failure with no worker output.
                        // Explicit server, storage, integrity and Wi-Fi errors stay final.
                        val running = DownloadUiState.Running(0f, "direct", modelId = model.id)
                        downloadState.value = running
                        val requireWifi = wifiOnly || settingsRepository.isLocalAiWifiOnly().first()
                        val owner = currentCoroutineContext()
                        val outcome = withContext(Dispatchers.IO) {
                            ModelDownloader(modelStore, context).download(model, requireWifi) { fraction ->
                                owner.ensureActive()
                                downloadState.update { current ->
                                    if (current is DownloadUiState.Running && current.workId == running.workId) {
                                        running.copy(progress = fraction)
                                    } else current
                                }
                            }
                        }
                        if (outcome is ModelDownloader.DownloadOutcome.Failed) {
                            DownloadUiState.Failed(outcome.message)
                        } else DownloadUiState.Idle
                    }
                    else -> DownloadUiState.Failed(reason ?: context.getString(R.string.local_ai_start_failed))
                }
                if (!modelStore.isInstalled(model)) restorePreviousSelection()
                downloadState.value = result
                if (modelStore.keepModelAfterUninstall && modelStore.isInstalled(model)) {
                    runCatching { modelStore.copyToKeptCopy(model) }
                }
                refreshInstalled()
            } catch (e: kotlinx.coroutines.CancellationException) { 
                throw e
            } catch (e: Exception) {
                runCatching { restorePreviousSelection() }
                downloadState.value = DownloadUiState.Failed(context.getString(R.string.local_ai_start_failed))
            }
        }
    }

    fun cancelDownload() {
        cancelRunningWork()
        downloadJob?.cancel()
        downloadState.value = DownloadUiState.Idle
        // Point selection back at an installed model so chat is not left aiming at
        // the cancelled (missing) download.
        viewModelScope.launch {
            val selected = ModelCatalog.byId(settingsRepository.getLocalAiModelId().first())
            modelStore.modelToLoad(selected)?.id?.let { settingsRepository.setLocalAiModelId(it) }
        }
    }

    private fun cancelRunningWork() {
        val running = downloadState.value as? DownloadUiState.Running ?: return
        // workId is a UUID for WorkManager downloads but the literal "saf-import" during
        // a SAF file import: UUID.fromString("saf-import") throws, which used to crash
        // on Cancel tap. Parse leniently.
        runCatching { UUID.fromString(running.workId) }
            .getOrNull()
            ?.let { workId -> runCatching { ModelDownloadWorker.cancel(context, workId) } }
    }

    fun deleteModel(modelId: String) {
        val model = ModelCatalog.byId(modelId)
        viewModelScope.launch(Dispatchers.IO) {
            val running = downloadState.value as? DownloadUiState.Running
            if (running != null && (running.modelId == model.id || running.modelId.isEmpty())) {
                cancelRunningWork()
                downloadJob?.cancel()
                downloadState.value = DownloadUiState.Idle
            }
            val wasSelected = uiState.value.selectedModelId == model.id
            if (wasSelected) engine.unload()
            modelStore.delete(model)
            // Explicit delete wins over the kept copy, else it would resurrect.
            runCatching { modelStore.deleteKeptCopy(model) }
            modelStore.deleteEngineCache()
            if (wasSelected) {
                // Never leave selection pointing at a deleted file: fall back to any
                // installed model, else the catalog default.
                val fallback = modelStore.modelToLoad(model)?.id ?: ModelCatalog.default.id
                settingsRepository.setLocalAiModelId(fallback)
                downloadState.value = DownloadUiState.Idle
            }
            refreshInstalled()
        }
    }

    fun deleteAllData() {
        viewModelScope.launch(Dispatchers.IO) {
            cancelRunningWork()
            downloadJob?.cancel()
            engine.unload()
            modelStore.deleteAll()
            runCatching { modelStore.deleteAllKeptCopies() }
            conversationDao.deleteAll()
            settingsRepository.setLocalAiModelId(ModelCatalog.default.id)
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
