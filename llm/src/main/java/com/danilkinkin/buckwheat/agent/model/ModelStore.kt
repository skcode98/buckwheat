package com.danilkinkin.buckwheat.agent.model

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

// Owns where model files live. Models are never bundled in the APK: they are downloaded on
// demand into the app's private files directory, so removing the app or the model frees them.
@Singleton
class ModelStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val modelsDir: File
        get() = File(context.filesDir, MODELS_DIR).apply { if (!exists()) mkdirs() }

    // LiteRT-LM writes temporary compilation artifacts here and grows on every engine
    // creation, so deleting a model must clear it too.
    val engineCacheDir: File
        get() = File(context.cacheDir, ENGINE_CACHE_DIR)

    fun fileFor(model: LocalModel): File = File(modelsDir, model.fileName)

    fun pendingFileFor(model: LocalModel): File = File(modelsDir, "${model.fileName}.part")

    // A file only counts as installed when it is complete: the final name is only used after
    // the download has been verified and atomically renamed.
    fun isInstalled(model: LocalModel): Boolean {
        val file = fileFor(model)
        return file.isFile && file.length() == model.sizeBytes
    }

    fun installedBytes(): Long = modelsDir.listFiles()
        ?.filter { it.isFile && it.extension != "part" }
        ?.sumOf { it.length() }
        ?: 0L

    fun installedModels(): List<LocalModel> = ModelCatalog.all.filter { isInstalled(it) }

    // Which model the engine should load: the selected one when installed, otherwise
    // any installed model. A failed download (e.g. gated Gemma 401) must not leave
    // chat permanently pointing at a model that does not exist on disk while a usable
    // one (Qwen) is sitting there downloaded.
    fun modelToLoad(selected: LocalModel): LocalModel? =
        resolveModelToLoad(selected, installedModels())

    // --- Kept copies (survive uninstall) ---
    // Internal files die with the app, so the optional kept copy lives in shared
    // Downloads/Buckwheat via MediaStore. After a reinstall the same package owns
    // those rows again, so they stay readable with no extra permission.

    // The engine (llm module) cannot read the app's settings DataStore, so the
    // keep flag is mirrored into a small SharedPreferences file here. The app's
    // LocalAiViewModel writes both; the DataStore copy is the one that backs up.
    var keepModelAfterUninstall: Boolean
        get() = runCatching {
            context.getSharedPreferences(LLM_PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEEP_MODEL_KEY, false)
        }.getOrDefault(false)
        set(value) {
            runCatching {
                context.getSharedPreferences(LLM_PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEEP_MODEL_KEY, value).apply()
            }
        }

    private data class KeptCopy(val uri: Uri, val size: Long)

    private fun keptCopies(model: LocalModel): List<KeptCopy> = runCatching {
        val result = mutableListOf<KeptCopy>()
        context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
            arrayOf(model.fileName, "$KEPT_RELATIVE_PATH%"),
            null,
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            while (cursor.moveToNext()) {
                val uri = Uri.withAppendedPath(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    cursor.getLong(idIndex).toString(),
                )
                result += KeptCopy(uri, cursor.getLong(sizeIndex))
            }
        }
        result
    }.getOrDefault(emptyList())

    fun hasKeptCopy(model: LocalModel): Boolean =
        keptCopies(model).any { it.size == model.sizeBytes }

    fun copyToKeptCopy(model: LocalModel): Boolean {
        if (!isInstalled(model)) return false
        var insertedUri: Uri? = null
        return runCatching {
            keptCopies(model).forEach { copy ->
                runCatching { context.contentResolver.delete(copy.uri, null, null) }
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, model.fileName)
                put(MediaStore.MediaColumns.RELATIVE_PATH, KEPT_RELATIVE_PATH)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                values,
            ) ?: return@runCatching false
            insertedUri = uri
            val output = context.contentResolver.openOutputStream(uri)
                ?: return@runCatching false
            output.use { out -> fileFor(model).inputStream().use { it.copyTo(out) } }
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            context.contentResolver.update(uri, done, null, null)
            hasKeptCopy(model)
        }.getOrElse {
            insertedUri?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
            false
        }
    }

    // Restores any catalog model missing internally but present as a kept copy.
    // Returns the ids restored. Blocking IO; callers run it on IO/Default.
    fun restoreKeptModels(): List<String> {
        val restored = mutableListOf<String>()
        ModelCatalog.all.forEach { model ->
            if (isInstalled(model)) return@forEach
            val copy = keptCopies(model).firstOrNull { it.size == model.sizeBytes }
                ?: return@forEach
            val pending = pendingFileFor(model)
            val ok = runCatching {
                val input = context.contentResolver.openInputStream(copy.uri)
                    ?: return@runCatching false
                input.use { stream ->
                    pending.outputStream().use { out -> stream.copyTo(out) }
                }
                pending.isFile && pending.length() == model.sizeBytes
            }.getOrDefault(false)
            if (!ok) {
                pending.delete()
                return@forEach
            }
            val finalFile = fileFor(model)
            val moved = pending.renameTo(finalFile) || runCatching {
                pending.copyTo(finalFile, overwrite = true)
                pending.delete()
                true
            }.getOrDefault(false)
            if (moved && isInstalled(model)) restored += model.id else pending.delete()
        }
        return restored
    }

    fun deleteKeptCopy(model: LocalModel) {
        keptCopies(model).forEach { copy ->
            runCatching { context.contentResolver.delete(copy.uri, null, null) }
        }
    }

    fun deleteAllKeptCopies() {
        ModelCatalog.all.forEach { deleteKeptCopy(it) }
    }

    fun delete(model: LocalModel): Boolean {
        pendingFileFor(model).delete()
        return fileFor(model).delete()
    }

    fun deleteEngineCache() {
        engineCacheDir.deleteRecursively()
    }

    fun deleteAll() {
        modelsDir.deleteRecursively()
        deleteEngineCache()
    }

    private companion object {
        const val MODELS_DIR = "models"
        const val ENGINE_CACHE_DIR = "litertlm"
        const val KEPT_RELATIVE_PATH = "Download/Buckwheat"
        const val LLM_PREFS = "buckwheat_llm"
        const val KEEP_MODEL_KEY = "keep_model"
    }
}

// Pure selection logic (unit-tested): selected model when installed, else any installed.
// Public (was internal): app unit tests live in a different module since the :llm split,
// and internal visibility does not cross module boundaries.
fun resolveModelToLoad(selected: LocalModel, installed: List<LocalModel>): LocalModel? =
    installed.firstOrNull { it.id == selected.id } ?: installed.firstOrNull()
