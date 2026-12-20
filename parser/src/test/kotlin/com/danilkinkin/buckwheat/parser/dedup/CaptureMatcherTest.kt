package com.danilkinkin.buckwheat.parser.dedup

import com.danilkinkin.buckwheat.parser.MoneyDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class CaptureMatcherTest {

    private val base = MatchCandidate(
        amount = BigDecimal("500.00"),
        direction = MoneyDirection.SPENT,
        epochMillis = 1_700_000_000_000L,
        merchant = "SWIGGY",
    )

    @Test
    fun sameReferenceShortCircuitsToOne() {
        val incoming = base.copy(reference = "123456", amount = BigDecimal("999.00"))
        val existing = base.copy(reference = "123456")
        assertEquals(1.0, CaptureMatcher.score(incoming, existing), 0.0)
    }

    @Test
    fun differentReferencesShortCircuitToZero() {
        assertEquals(
            0.0,
            CaptureMatcher.score(base.copy(reference = "111"), base.copy(reference = "222")),
            0.0,
        )
    }

    @Test
    fun amountOrDirectionMismatchScoresZero() {
        assertEquals(0.0, CaptureMatcher.score(base.copy(amount = BigDecimal("1")), base), 0.0)
        assertEquals(
            0.0,
            CaptureMatcher.score(base.copy(direction = MoneyDirection.INCOME), base),
            0.0,
        )
    }

    @Test
    fun timeLadderAndNoMerchantOverlap() {
        // 0.15 base - 0.1 (no merchant overlap) + time bonus
        val noMerchant = base.copy(merchant = "")
        assertEquals(0.5, CaptureMatcher.score(noMerchant.copy(epochMillis = base.epochMillis + 5 * 60_000), noMerchant), 1e-9)
        assertEquals(0.4, CaptureMatcher.score(noMerchant.copy(epochMillis = base.epochMillis + 30 * 60_000), noMerchant), 1e-9)
        assertEquals(0.25, CaptureMatcher.score(noMerchant.copy(epochMillis = base.epochMillis + 180 * 60_000), noMerchant), 1e-9)
        assertEquals(0.15, CaptureMatcher.score(noMerchant.copy(epochMillis = base.epochMillis + 1440 * 60_000), noMerchant), 1e-9)
        assertEquals(0.05, CaptureMatcher.score(noMerchant.copy(epochMillis = base.epochMillis + 1441 * 60_000), noMerchant), 1e-9)
    }

    @Test
    fun accountAndMerchantSignals() {
        val sameAccount = CaptureMatcher.score(base.copy(accountLast4 = "1234"), base.copy(accountLast4 = "1234"))
        // 0.15 base + 0.25 account + 0.45 time + 0.2 merchant = 1.05, clamped to 1.0.
        assertEquals(1.0, sameAccount, 1e-9)
        // Different account is a strong penalty: 0.15 - 0.5 + 0.45 + 0.2 = 0.3.
        assertEquals(
            0.3,
            CaptureMatcher.score(base.copy(accountLast4 = "1234"), base.copy(accountLast4 = "9999")),
            1e-9,
        )
        assertEquals(
            0.15 + 0.45 + 0.2,
            CaptureMatcher.score(base.copy(merchant = "Swiggy Stores"), base),
            1e-9,
        )
    }

    @Test
    fun bandsRequireEqualReferenceForAutoMerge() {
        assertEquals(MatchBand.AUTO_MERGE, CaptureMatcher.band(0.75, referencesEqual = true))
        assertEquals(MatchBand.REVIEW, CaptureMatcher.band(0.75, referencesEqual = false))
        assertEquals(MatchBand.REVIEW, CaptureMatcher.band(0.5, referencesEqual = true))
        assertEquals(MatchBand.NONE, CaptureMatcher.band(0.49, referencesEqual = true))
    }

    @Test
    fun scoreIsClamped() {
        val high = CaptureMatcher.score(
            base.copy(reference = "1", accountLast4 = "1234", epochMillis = base.epochMillis + 1),
            base.copy(reference = "1", accountLast4 = "1234"),
        )
        assertTrue(high in 0.0..1.0)
    }
}
