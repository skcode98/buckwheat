package com.danilkinkin.buckwheat.capture

import com.danilkinkin.buckwheat.parser.RejectionReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureRejectionPolicyTest {

    @Test
    fun otpAloneIsNeverPersisted() {
        assertNull(CaptureRejectionPolicy.reasonToPersist(listOf(RejectionReason.OTP_OR_SECRET)))
    }

    @Test
    fun otpAnywhereSuppressesTheWholeNotification() {
        // Even a harmless reason next to a sensitive one must not leave a row that hints
        // the notification carried a secret.
        assertNull(
            CaptureRejectionPolicy.reasonToPersist(
                listOf(RejectionReason.FAILED, RejectionReason.OTP_OR_SECRET),
            ),
        )
    }

    @Test
    fun nonSensitiveReasonIsPersisted() {
        assertEquals(
            RejectionReason.FAILED,
            CaptureRejectionPolicy.reasonToPersist(listOf(RejectionReason.FAILED)),
        )
    }

    @Test
    fun firstReasonWins() {
        assertEquals(
            RejectionReason.BALANCE_ONLY,
            CaptureRejectionPolicy.reasonToPersist(
                listOf(RejectionReason.BALANCE_ONLY, RejectionReason.NO_AMOUNT),
            ),
        )
    }

    @Test
    fun noReasonsPersistsNothing() {
        assertNull(CaptureRejectionPolicy.reasonToPersist(emptyList()))
    }

    @Test
    fun everyNonSensitiveReasonIsAllowed() {
        RejectionReason.entries
            .filter { it != RejectionReason.OTP_OR_SECRET }
            .forEach { reason ->
                assertEquals(
                    reason,
                    CaptureRejectionPolicy.reasonToPersist(listOf(reason)),
                )
            }
    }
}
