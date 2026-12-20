package com.danilkinkin.buckwheat.capture

import com.danilkinkin.buckwheat.data.entities.CaptureStatus
import com.danilkinkin.buckwheat.data.entities.PendingCapture

/**
 * Dedup policy for capture rows (F2): whether a status is a tombstone, and which of two
 * copies of the same payment is the better one to keep.
 */
object CaptureDedupPolicy {

    /** Terminal rows are tombstones: a re-post bumps [PendingCapture.repostCount], never resurfaces. */
    fun isTerminal(status: CaptureStatus): Boolean = when (status) {
        CaptureStatus.PENDING, CaptureStatus.NEEDS_REVIEW, CaptureStatus.READY -> false
        CaptureStatus.CONFIRMED, CaptureStatus.MERGED, CaptureStatus.DISMISSED,
        CaptureStatus.DUPLICATE, CaptureStatus.FAILED -> true
    }

    /**
     * The fields the UPI reference window compares. [hasAccountHint] mirrors the parsed
     * last-4 hint for the incoming copy; the stored row only has `accountId` as a proxy.
     */
    data class CaptureCopy(
        val hasAccountHint: Boolean,
        val hasCurrency: Boolean,
        val merchant: String,
        val detectedAtEpochMillis: Long,
    )

    /**
     * Keep-better rule for a same-reference repost, in priority order:
     * account hint > currency > longer merchant > earlier detected time.
     */
    fun isIncomingBetter(existing: CaptureCopy, incoming: CaptureCopy): Boolean {
        if (incoming.hasAccountHint != existing.hasAccountHint) return incoming.hasAccountHint
        if (incoming.hasCurrency != existing.hasCurrency) return incoming.hasCurrency
        if (incoming.merchant.length != existing.merchant.length) {
            return incoming.merchant.length > existing.merchant.length
        }
        return incoming.detectedAtEpochMillis < existing.detectedAtEpochMillis
    }
}
