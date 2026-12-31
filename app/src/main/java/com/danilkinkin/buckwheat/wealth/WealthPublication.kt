package com.danilkinkin.buckwheat.wealth

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

private val sidecars = listOf("-wal", "-journal", "-shm")
private val sqliteHeader = "SQLite format 3\u0000".toByteArray()

private fun requireNoSidecars(file: File) {
    for (suffix in sidecars) check(Files.notExists(File(file.path + suffix).toPath()))
}

internal fun isLegacyWealth(live: File, stage: File): Boolean {
    if (Files.notExists(live.toPath())) {
        // A missing main file with surviving transaction data needs recovery.
        check(Files.notExists(stage.toPath()))
        requireNoSidecars(live)
        requireNoSidecars(stage)
        return false
    }
    check(live.isFile)
    val header = ByteArray(sqliteHeader.size)
    live.inputStream().use { input ->
        var offset = 0
        while (offset < header.size) {
            val count = input.read(header, offset, header.size - offset)
            check(count > 0)
            offset += count
        }
    }
    return header.contentEquals(sqliteHeader)
}

/** Call only after reopening and comparing the copy, with both database handles closed. */
internal fun publishWealth(stage: File, live: File) {
    check(stage.parentFile == live.parentFile && stage != live)
    for (file in listOf(stage, live)) {
        check(file.isFile && file.length() > 0)
        requireNoSidecars(file)
    }
    // No delete-then-rename fallback. On unsupported filesystems, keep the source for retry.
    Files.move(stage.toPath(), live.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
}
