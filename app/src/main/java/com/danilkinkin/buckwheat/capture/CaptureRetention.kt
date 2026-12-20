package com.danilkinkin.buckwheat.capture

import com.danilkinkin.buckwheat.data.dao.CaptureRejectionDao
import com.danilkinkin.buckwheat.data.dao.PendingCaptureDao

/**
 * Retention for capture evidence (F2/F3): resolved captures and rejection-inbox rows
 * older than 30 days are pruned.
 *
 * Open captures stay until the user resolves them. Pruning a tombstone is what lets a
 * genuinely identical alert be captured again much later, so this must only run on
 * terminal rows.
 */
object CaptureRetention {
    const val RETENTION_DAYS = 30

    fun cutoff(nowEpochMillis: Long, retentionDays: Int = RETENTION_DAYS): Long =
        nowEpochMillis - retentionDays.coerceAtLeast(1) * 24L * 60L * 60L * 1000L

    /**
     * @param retentionDays the user setting (`SettingsRepository.getCaptureRetentionDays`,
     * default 30); kept as a parameter so this stays a plain-JVM helper.
     */
    suspend fun prune(
        pendingCaptureDao: PendingCaptureDao,
        captureRejectionDao: CaptureRejectionDao,
        nowEpochMillis: Long,
        retentionDays: Int = RETENTION_DAYS,
    ) {
        val cutoff = cutoff(nowEpochMillis, retentionDays)
        pendingCaptureDao.deleteResolvedBefore(cutoff)
        captureRejectionDao.deleteDetectedBefore(cutoff)
    }
}
