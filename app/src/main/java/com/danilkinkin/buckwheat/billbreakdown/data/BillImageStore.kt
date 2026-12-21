package com.danilkinkin.buckwheat.billbreakdown.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
            writeCompressed(stagedFile, target)
            "bills/$name"
        } catch (_: Exception) {
            target.delete()
            null
        }
    }

    // Re-encodes the receipt at a bounded resolution so kept receipts stay small
    // (a full camera JPEG can be several MB each). Falls back to a plain copy
    // when the image cannot be decoded.
    private fun writeCompressed(source: File, target: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) {
            source.copyTo(target, overwrite = true)
            return
        }
        var sample = 1
        while (longest / sample > MAX_EDGE * 2) sample *= 2
        val bitmap = BitmapFactory.decodeFile(
            source.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: run {
            source.copyTo(target, overwrite = true)
            return
        }
        val scaled = if (maxOf(bitmap.width, bitmap.height) > MAX_EDGE) {
            val factor = MAX_EDGE.toFloat() / maxOf(bitmap.width, bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * factor).toInt().coerceAtLeast(1),
                (bitmap.height * factor).toInt().coerceAtLeast(1),
                true,
            ).also { if (it !== bitmap) bitmap.recycle() }
        } else {
            bitmap
        }
        target.outputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        }
        scaled.recycle()
    }

    // Deletes every stored receipt file (permanent and staged). Bill rows keep their
    // paths, so their images simply resolve to null afterwards. Returns files removed.
    fun clearAll(): Int {
        var removed = 0
        billsDir().listFiles()?.forEach { if (it.delete()) removed++ }
        stagedDir().listFiles()?.forEach { if (it.delete()) removed++ }
        return removed
    }

    fun resolve(relativePath: String): File? {
        // Receipt paths come from the DB, and the DB can come from a restored backup:
        // never let "../databases/..." escape filesDir. Canonical containment, not a
        // string prefix (symlinks and ".." are resolved first).
        val root = context.filesDir.canonicalFile
        val file = runCatching { File(root, relativePath).canonicalFile }.getOrNull() ?: return null
        if (!file.toPath().startsWith(root.toPath())) return null
        return file.takeIf { it.isFile }
    }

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
        const val MAX_EDGE = 1600
        const val JPEG_QUALITY = 80
    }
}
