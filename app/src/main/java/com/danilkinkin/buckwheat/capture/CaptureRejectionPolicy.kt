package com.danilkinkin.buckwheat.capture

import com.danilkinkin.buckwheat.parser.RejectionReason

/**
 * Privacy filter for the metadata-only rejection inbox (F3).
 *
 * OTP/verification/PIN/card rejections never leave a row - not even the reason - so the
 * inbox cannot hint that a given notification carried a secret. If any text slot of one
 * notification was sensitive, nothing is persisted for that notification.
 */
object CaptureRejectionPolicy {

    /** @return the reason safe to store, or null when nothing may be persisted. */
    fun reasonToPersist(reasons: List<RejectionReason>): RejectionReason? {
        if (reasons.any { it == RejectionReason.OTP_OR_SECRET }) return null
        return reasons.firstOrNull()
    }
}
