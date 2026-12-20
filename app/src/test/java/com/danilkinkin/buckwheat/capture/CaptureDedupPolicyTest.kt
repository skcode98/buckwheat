package com.danilkinkin.buckwheat.capture

import com.danilkinkin.buckwheat.data.entities.CaptureStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureDedupPolicyTest {

    private val base = CaptureDedupPolicy.CaptureCopy(
        hasAccountHint = false,
        hasCurrency = false,
        merchant = "AMAZON",
        detectedAtEpochMillis = 1_000L,
    )

    @Test
    fun openStatusesAreNotTombstones() {
        assertFalse(CaptureDedupPolicy.isTerminal(CaptureStatus.PENDING))
        assertFalse(CaptureDedupPolicy.isTerminal(CaptureStatus.NEEDS_REVIEW))
        assertFalse(CaptureDedupPolicy.isTerminal(CaptureStatus.READY))
    }

    @Test
    fun resolvedAndFailedStatusesAreTombstones() {
        assertTrue(CaptureDedupPolicy.isTerminal(CaptureStatus.CONFIRMED))
        assertTrue(CaptureDedupPolicy.isTerminal(CaptureStatus.MERGED))
        assertTrue(CaptureDedupPolicy.isTerminal(CaptureStatus.DISMISSED))
        assertTrue(CaptureDedupPolicy.isTerminal(CaptureStatus.DUPLICATE))
        assertTrue(CaptureDedupPolicy.isTerminal(CaptureStatus.FAILED))
    }

    @Test
    fun accountHintOutranksEverything() {
        assertTrue(
            CaptureDedupPolicy.isIncomingBetter(
                base,
                base.copy(hasAccountHint = true, merchant = "A", detectedAtEpochMillis = 9_999L),
            ),
        )
    }

    @Test
    fun missingAccountHintLosesEvenWithRicherRest() {
        assertFalse(
            CaptureDedupPolicy.isIncomingBetter(
                base.copy(hasAccountHint = true),
                base.copy(hasCurrency = true, merchant = "AMAZON PRIME", detectedAtEpochMillis = 1L),
            ),
        )
    }

    @Test
    fun currencyBeatsMerchantAndTime() {
        assertTrue(
            CaptureDedupPolicy.isIncomingBetter(
                base,
                base.copy(hasCurrency = true, merchant = "A", detectedAtEpochMillis = 9_999L),
            ),
        )
    }

    @Test
    fun longerMerchantBeatsEarlierTime() {
        assertTrue(
            CaptureDedupPolicy.isIncomingBetter(
                base,
                base.copy(merchant = "AMAZON PRIME", detectedAtEpochMillis = 9_999L),
            ),
        )
    }

    @Test
    fun earlierTimeBreaksFullTie() {
        assertTrue(CaptureDedupPolicy.isIncomingBetter(base, base.copy(detectedAtEpochMillis = 999L)))
        assertFalse(CaptureDedupPolicy.isIncomingBetter(base, base.copy(detectedAtEpochMillis = 1_001L)))
    }

    @Test
    fun identicalCopyKeepsExisting() {
        assertFalse(CaptureDedupPolicy.isIncomingBetter(base, base))
    }
}
