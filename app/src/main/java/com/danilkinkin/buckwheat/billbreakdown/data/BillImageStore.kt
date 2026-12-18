package com.danilkinkin.buckwheat.billbreakdown.data

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

// Receipt files live under filesDir/bills/<uuid>.jpg and are referenced from the DB by
// their relative path so they survive app-data path changes. Staged (not yet saved)
// images stay in cacheDir/bills until the DB write succeeds.
@Singleton
class BillImageStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private fun stagedDir() = File(context.cacheDir, "bills").apply { mkdirs() }
    private fun billsDir() = File(context.filesDir, "bills").apply { mkdirs() }

    fun stage(uri: Uri): File? {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        return input.use { stream ->
            val target = File(stagedDir(), "staged-${UUID.randomUUID()}")
            target.outputStream().use { stream.copyTo(it) }
            target
        }
    }

    // Copies the staged file into permanent storage and returns the relative path.
    // The staged file is left in place until the caller's DB write succeeds.
    fun persist(stagedFile: File): String? {
        if (!stagedFile.exists()) return null
        val name = "${UUID.randomUUID()}.jpg"
        val target = File(billsDir(), name)
        return try {
            stagedFile.copyTo(target, overwrite = true)
            "bills/$name"
        } catch (_: Exception) {
            target.delete()
            null
        }
    }

    fun resolve(relativePath: String): File? =
        File(context.filesDir, relativePath).takeIf { it.exists() }

    fun exists(relativePath: String): Boolean = resolve(relativePath) != null

    fun delete(relativePath: String) {
        resolve(relativePath)?.delete()
    }

    fun deleteStaged(stagedFile: File) {
        if (stagedFile.parentFile == stagedDir()) stagedFile.delete()
    }

    // Removes receipt files no bill row references (crash leftovers, deleted bills).
    // Only files older than a day: a receipt file is persisted just before its bill row
    // is inserted, so a concurrent prune must never delete a file still being attached.
    fun pruneOrphans(knownPaths: Set<String>) {
        val now = System.currentTimeMillis()
        billsDir().listFiles()?.forEach { file ->
            val relative = "bills/${file.name}"
            if (relative !in knownPaths && now - file.lastModified() > ORPHAN_MAX_AGE_MS) file.delete()
        }
        stagedDir().listFiles()?.forEach { file ->
            if (now - file.lastModified() > ORPHAN_MAX_AGE_MS) file.delete()
        }
    }

    private companion object {
        const val ORPHAN_MAX_AGE_MS = 24 * 60 * 60 * 1000L
    }
}
