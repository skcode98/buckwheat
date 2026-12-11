package com.danilkinkin.buckwheat.agent.model

import android.content.Context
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
    }
}

// Pure selection logic (unit-tested): selected model when installed, else any installed.
// Public (was internal): app unit tests live in a different module since the :llm split,
// and internal visibility does not cross module boundaries.
fun resolveModelToLoad(selected: LocalModel, installed: List<LocalModel>): LocalModel? =
    installed.firstOrNull { it.id == selected.id } ?: installed.firstOrNull()
