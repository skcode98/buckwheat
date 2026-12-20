package com.danilkinkin.buckwheat.data.db

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What happened while opening the database, surfaced to the UI once. */
data class DatabaseRecoveryInfo(
    val failure: DatabaseOpenFailure,
    /** Absolute path of the preserved unreadable file, when it was renamed aside. */
    val unreadableFile: String? = null,
)

/**
 * One-shot bridge between the database open path (Hilt/Application, no UI) and MainActivity.
 * A StateFlow keeps the event until the user acknowledges it, so a dialog can still appear
 * after the activity is recreated.
 */
object DatabaseRecoveryState {
    private val _info = MutableStateFlow<DatabaseRecoveryInfo?>(null)
    val info: StateFlow<DatabaseRecoveryInfo?> = _info.asStateFlow()

    fun report(info: DatabaseRecoveryInfo) {
        _info.value = info
    }

    fun dismiss() {
        _info.value = null
    }
}

/**
 * File-level recovery for an unreadable Room database.
 *
 * The database, its WAL and its SHM files are renamed aside together; nothing is ever deleted.
 * If any rename fails, the already-renamed files are moved back so the next start can retry
 * and no half-renamed database is left behind.
 */
object DatabaseRecovery {
    private val SIDECAR_SUFFIXES = listOf("-wal", "-shm")

    data class Renamed(val database: File, val sidecars: List<File>)

    /** Source -> target pairs. Sidecars that do not exist are still listed; callers skip them. */
    fun plan(dbFile: File, timestamp: Long): List<Pair<File, File>> {
        val baseName = "${dbFile.name}.unreadable-$timestamp"
        var target = File(dbFile.parentFile, baseName)
        var attempt = 1
        while (target.exists() || SIDECAR_SUFFIXES.any { File(target.path + it).exists() }) {
            target = File(dbFile.parentFile, "$baseName-$attempt")
            attempt += 1
        }
        return buildList {
            add(dbFile to target)
            SIDECAR_SUFFIXES.forEach { suffix ->
                add(File(dbFile.path + suffix) to File(target.path + suffix))
            }
        }
    }

    /** Renames the database aside. Returns null when nothing was renamed. */
    fun renameUnreadable(dbFile: File, timestamp: Long): Renamed? {
        if (!dbFile.exists()) return null

        val planned = plan(dbFile, timestamp)
        val renamed = mutableListOf<Pair<File, File>>()
        for ((source, target) in planned) {
            if (!source.exists()) continue
            if (!source.renameTo(target)) {
                renamed.asReversed().forEach { (from, to) ->
                    runCatching { to.renameTo(from) }
                }
                return null
            }
            renamed += source to target
        }

        val databaseTarget = renamed.firstOrNull { it.first == dbFile }?.second ?: return null
        return Renamed(
            database = databaseTarget,
            sidecars = renamed.filter { it.first != dbFile }.map { it.second },
        )
    }
}
