package com.danilkinkin.buckwheat.backup

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class AutoBackupFrequency(val interval: Duration) {
    WEEKLY(Duration.ofDays(7)),
    MONTHLY(Duration.ofDays(30));

    companion object {
        fun fromKey(key: String?): AutoBackupFrequency =
            entries.firstOrNull { it.name == key } ?: WEEKLY
    }
}

data class AutoBackupPolicy(
    val frequency: AutoBackupFrequency = AutoBackupFrequency.WEEKLY,
    val keep: Int = DEFAULT_KEEP,
) {
    companion object {
        const val FILE_PREFIX = "buckwheat_autobackup_"
        const val FILE_SUFFIX = ".json"
        val KEEP_OPTIONS = listOf(3, 5, 10)
        const val DEFAULT_KEEP = 5
        const val REMINDER_THRESHOLD = 50
        private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
        private val NAME_REGEX = Regex("^buckwheat_autobackup_\\d{8}_\\d{6}\\.json$")

        fun fileName(timestamp: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
            val stamp = LocalDateTime.ofInstant(timestamp, zone).format(STAMP)
            return "$FILE_PREFIX$stamp$FILE_SUFFIX"
        }

        fun isOwnFile(name: String): Boolean = NAME_REGEX.matches(name)

        fun isDue(lastBackupAt: Instant?, now: Instant, frequency: AutoBackupFrequency): Boolean {
            if (lastBackupAt == null) return true
            // Clock moved backwards: never wait for the original interval to pass.
            if (now.isBefore(lastBackupAt)) return true
            return Duration.between(lastBackupAt, now) >= frequency.interval
        }

        /**
         * Returns own files beyond the newest [keep]. Foreign names are never returned.
         * Ordering is by timestamp encoded in the validated name, newest first.
         */
        fun backupsToDelete(fileNames: List<String>, keep: Int): List<String> {
            val safeKeep = keep.coerceAtLeast(1)
            val own = fileNames.filter(::isOwnFile).sortedDescending()
            return own.drop(safeKeep)
        }

        fun changesSinceBackup(currentTransactionCount: Int, countAtLastBackup: Int?): Int =
            kotlin.math.abs(currentTransactionCount - (countAtLastBackup ?: 0))

        fun needsBackupReminder(
            currentTransactionCount: Int,
            countAtLastBackup: Int?,
            hasAccounts: Boolean,
            snoozedUntil: Instant?,
            now: Instant,
        ): Boolean {
            if (!hasAccounts || currentTransactionCount <= 0) return false
            if (snoozedUntil != null && now.isBefore(snoozedUntil)) return false
            return changesSinceBackup(currentTransactionCount, countAtLastBackup) >= REMINDER_THRESHOLD
        }

        /** Writes the newest backup first and removes old own files only after success. */
        fun rotateAfterWrite(
            fileNames: List<String>,
            keep: Int,
            write: () -> Boolean,
            delete: (String) -> Boolean,
        ): List<String> {
            if (!write()) return emptyList()
            val stale = backupsToDelete(fileNames, keep)
            return stale.filter(delete)
        }
    }
}
