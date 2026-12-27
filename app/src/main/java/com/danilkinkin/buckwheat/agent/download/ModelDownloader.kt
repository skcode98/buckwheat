package com.danilkinkin.buckwheat.agent.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.WorkInfo
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.danilkinkin.buckwheat.agent.model.LocalModel
import com.danilkinkin.buckwheat.agent.model.ModelCatalog
import com.danilkinkin.buckwheat.agent.model.ModelStore
import com.danilkinkin.buckwheat.notifications.LocalAiNotifier
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.di.localAiEnabledStoreKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

// ── Real model download (plan §4) ────────────────────────────────────────────────────
// Downloads into "<file>.part" with HTTP Range resume, verifies size and (when the catalog
// has one) the SHA-256, then atomically renames into place. Cancelling leaves the .part
// file behind so the next attempt resumes instead of starting over. A storage guard keeps
// the download from starting when the device cannot hold the model plus headroom.
data class PartMeta(val url: String, val etag: String?, val lastModified: String?)

internal fun needsDirectRetry(state: WorkInfo.State, reason: String?): Boolean =
    state == WorkInfo.State.FAILED && reason.isNullOrBlank()

// Every worker progress update writes to WorkManager's database.
internal fun downloadProgress(report: (Float) -> Unit): (Float) -> Unit {
    var previous = -1
    return { fraction ->
        val percent = (fraction * 100).toInt()
        if (percent != previous) {
            previous = percent
            report(fraction)
        }
    }
}

@Singleton
class ModelDownloader @Inject constructor(
    private val modelStore: ModelStore,
    @ApplicationContext private val context: Context,
) {

    sealed interface DownloadOutcome {
        data object AlreadyInstalled : DownloadOutcome
        data class Downloaded(val bytes: Long) : DownloadOutcome
        // retryable=false fails the work immediately (gated model, no storage, bad
        // checksum): retrying those would just spin at 0% and look stuck to the user.
        data class Failed(val message: String, val retryable: Boolean = true) : DownloadOutcome
    }

    suspend fun download(
        model: LocalModel,
        wifiOnly: Boolean,
        authToken: String? = null,
        onProgress: (Float) -> Unit = {},
    ): DownloadOutcome = transferLock.withLock {
        transfer(model, wifiOnly, downloadProgress(onProgress))
    }

    private suspend fun transfer(
        model: LocalModel,
        wifiOnly: Boolean,
        onProgress: (Float) -> Unit,
    ): DownloadOutcome {
        if (modelStore.isInstalled(model)) return DownloadOutcome.AlreadyInstalled

        if (wifiOnly && !isOnWifi(context)) {
            return DownloadOutcome.Failed(
                "Wi-Fi is required for model download. Connect to Wi-Fi or turn off Wi-Fi only below.",
                retryable = false,
            )
        }

        val partFile = modelStore.pendingFileFor(model)
        val metaFile = metaFileFor(partFile)
        // A .part without matching metadata cannot be trusted: the upstream file may
        // have changed since it was written, and splicing the new bytes onto the old
        // prefix would silently corrupt the model (only the Qwen SHA-256 would catch it).
        var savedMeta = if (metaFile.isFile) decodePartMeta(runCatching { metaFile.readText() }.getOrNull()) else null
        if (partFile.isFile && partFile.length() > 0 && (savedMeta == null || savedMeta.url != model.downloadUrl)) {
            partFile.delete()
            metaFile.delete()
            savedMeta = null
        }
        val existingBytes = if (partFile.isFile) partFile.length() else 0L
        val requiredBytes = Math.round(model.sizeBytes * STORAGE_HEADROOM) - existingBytes
        val availableBytes = availableBytes(modelStore.modelsDir)
        if (availableBytes < requiredBytes) {
            return DownloadOutcome.Failed(
                "Not enough free storage: need about ${requiredBytes / BYTES_PER_MB} MB, " +
                    "have ${availableBytes / BYTES_PER_MB} MB.",
                retryable = false,
            )
        }

        partFile.parentFile?.mkdirs()
        val connection = (URL(model.downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            if (existingBytes > 0) {
                setRequestProperty("Range", "bytes=$existingBytes-")
                // If-Range: only append when the upstream file is unchanged since the
                // partial download started (ETag preferred, Last-Modified fallback).
                val validator = savedMeta?.etag ?: savedMeta?.lastModified
                if (!validator.isNullOrBlank()) {
                    setRequestProperty("If-Range", validator)
                }
            }
        }

        var downloaded = existingBytes
        try {
            val append = when (connection.responseCode) {
                HttpURLConnection.HTTP_PARTIAL -> true
                HttpURLConnection.HTTP_OK -> {
                    downloaded = 0L
                    false
                }
                416 -> {
                    // Resume point rejected (file changed or already complete upstream):
                    // discard the partial so the retry starts from a clean slate.
                    partFile.delete()
                    metaFile.delete()
                    return DownloadOutcome.Failed(
                        "Download resume point was rejected; it will restart next time.",
                        retryable = false,
                    )
                }
                else -> return httpFailure(connection.responseCode)
            }

            // Persist validators for the next resume. A fresh (200) response replaces the
            // metadata; a partial response keeps the old validators when the server
            // sends none of its own.
            val responseMeta = PartMeta(
                url = model.downloadUrl,
                etag = connection.getHeaderField("ETag"),
                lastModified = connection.getHeaderField("Last-Modified"),
            )
            if (!append || responseMeta.etag != null || responseMeta.lastModified != null) {
                runCatching { metaFile.writeText(encodePartMeta(responseMeta)) }
            }

            connection.inputStream.use { input ->
                java.io.FileOutputStream(partFile, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (model.sizeBytes > 0) {
                            onProgress((downloaded.toFloat() / model.sizeBytes).coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                }
            }
        } catch (e: CancellationException) {
            // Leave the .part file in place so a later attempt resumes from here.
            throw e
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            return DownloadOutcome.Failed(e.message ?: "Download failed")
        } finally {
            connection.disconnect()
        }

        if (downloaded != model.sizeBytes) {
            return DownloadOutcome.Failed(
                "Download incomplete: got $downloaded of ${model.sizeBytes} bytes. It will resume next time."
            )
        }

        val expectedSha = model.sha256
        if (expectedSha != null) {
            val actualSha = sha256Hex(partFile)
            if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                partFile.delete()
                metaFile.delete()
                return DownloadOutcome.Failed(
                    "Downloaded file failed its integrity check and was discarded.",
                    retryable = false,
                )
            }
        }

        currentCoroutineContext().ensureActive()
        val finalFile = modelStore.fileFor(model)
        val renamed = partFile.renameTo(finalFile)
        if (!renamed) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }
        metaFile.delete()
        // A fresh model file must not inherit the previous model's engine cache.
        modelStore.deleteEngineCache()
        onProgress(1f)
        return DownloadOutcome.Downloaded(downloaded)
    }

    companion object {
        private val transferLock = Mutex()
        private const val CONNECT_TIMEOUT_MS = 30_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val STORAGE_HEADROOM = 1.5
        private const val BYTES_PER_MB = 1024L * 1024L

        fun availableBytes(dir: File): Long = runCatching {
            StatFs(dir.absolutePath).availableBytes
        }.getOrDefault(0L)

        // Maps an HTTP status to a user-visible failure. 401/403 mean the weights are
        // gated; fail fast with instructions instead of retrying silently. 5xx is transient
        // and worth the worker's bounded retries.
        fun httpFailure(code: Int): DownloadOutcome.Failed = when (code) {
            401, 403 -> DownloadOutcome.Failed(
                "The model server refused the download (HTTP $code): this model is gated. " +
                    "Use an ungated model instead.",
                retryable = false,
            )
            404 -> DownloadOutcome.Failed(
                "Model file was not found on the server (HTTP 404). It may have moved — " +
                    "check for an app update.",
                retryable = false,
            )
            else -> DownloadOutcome.Failed(
                "Download failed: HTTP $code",
                retryable = code >= 500,
            )
        }

        fun metaFileFor(partFile: File): File = File(partFile.path + ".meta")

        fun encodePartMeta(meta: PartMeta): String =
            listOf(meta.url, meta.etag.orEmpty(), meta.lastModified.orEmpty()).joinToString("\n")

        fun decodePartMeta(text: String?): PartMeta? {
            if (text.isNullOrBlank()) return null
            val lines = text.lineSequence().toList()
            val url = lines.getOrNull(0)?.trim().orEmpty()
            if (url.isBlank()) return null
            return PartMeta(
                url = url,
                etag = lines.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() },
                lastModified = lines.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() },
            )
        }

        fun isOnWifi(context: Context): Boolean {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = manager.activeNetwork ?: return false
            val capabilities = manager.getNetworkCapabilities(network) ?: return false
            return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }

        fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

// WorkManager wrapper so downloads survive leaving the settings screen, respect the
// Wi-Fi-only constraint at the platform level and retry with backoff after failures.
class ModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val modelId = inputData.getString(KEY_MODEL_ID) ?: return Result.failure()
        val wifiOnly = inputData.getBoolean(KEY_WIFI_ONLY, true)
        val model = ModelCatalog.byId(modelId)
        if (model.id != modelId) return Result.failure(workDataOf(KEY_ERROR to "Unknown model"))

        if (applicationContext.settingsDataStore.data.first()[localAiEnabledStoreKey] != true) {
            return Result.failure(workDataOf(KEY_ERROR to "Download cancelled"))
        }
        val store = ModelStore(applicationContext)
        val downloader = ModelDownloader(store, applicationContext)
        return try {
            when (val outcome = downloader.download(model, wifiOnly, null) { progress ->
                setProgressAsync(workDataOf(KEY_PROGRESS to progress))
            }) {
                is ModelDownloader.DownloadOutcome.Failed -> {
                    if (outcome.retryable && runAttemptCount < MAX_ATTEMPTS) {
                        Result.retry()
                    } else {
                        LocalAiNotifier.notifyModelDownloadFailed(
                            applicationContext,
                            model.displayName,
                            outcome.message,
                        )
                        Result.failure(workDataOf(KEY_ERROR to outcome.message))
                    }
                }
                is ModelDownloader.DownloadOutcome.Downloaded -> {
                    LocalAiNotifier.notifyModelDownloaded(
                        applicationContext,
                        model.displayName,
                        outcome.bytes,
                    )
                    Result.success()
                }
                ModelDownloader.DownloadOutcome.AlreadyInstalled -> Result.success()
            }
        } catch (e: Throwable) {
            if (e is CancellationException) {
                Result.failure(workDataOf(KEY_ERROR to "Download cancelled"))
            } else if (runAttemptCount < MAX_ATTEMPTS) {
                Result.retry()
            } else {
                val reason = e.message ?: "Download failed"
                LocalAiNotifier.notifyModelDownloadFailed(
                    applicationContext,
                    model.displayName,
                    reason,
                )
                Result.failure(workDataOf(KEY_ERROR to reason))
            }
        }
    }

    companion object {
        const val KEY_MODEL_ID = "modelId"
        const val KEY_WIFI_ONLY = "wifiOnly"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
        private const val MAX_ATTEMPTS = 3
        private const val UNIQUE_WORK_PREFIX = "model-download-"

        fun enqueue(context: Context, model: LocalModel, wifiOnly: Boolean): UUID {
            // No battery constraint: at low battery the work would sit ENQUEUED forever
            // at 0% with no explanation. Wi-Fi-only is the one constraint that matters
            // for a ~500 MB download, and the UI now says when it is waiting on that.
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        KEY_MODEL_ID to model.id,
                        KEY_WIFI_ONLY to wifiOnly,
                    )
                )
                .addTag(UNIQUE_WORK_PREFIX + model.id)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_PREFIX + model.id,
                ExistingWorkPolicy.REPLACE,
                request,
            )
            return request.id
        }

        fun cancel(context: Context, workId: UUID) {
            WorkManager.getInstance(context).cancelWorkById(workId)
        }

        fun observe(context: Context, workId: UUID) =
            WorkManager.getInstance(context).getWorkInfoByIdFlow(workId)
    }
}
