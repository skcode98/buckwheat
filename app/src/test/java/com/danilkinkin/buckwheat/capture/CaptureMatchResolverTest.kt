package com.danilkinkin.buckwheat.capture

import com.danilkinkin.buckwheat.parser.MoneyDirection
import com.danilkinkin.buckwheat.parser.dedup.MatchCandidate
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class CaptureMatchResolverTest {

    private val t0 = 1_700_000_000_000L

    private fun candidate(
        amount: String = "500.00",
        direction: MoneyDirection = MoneyDirection.SPENT,
        reference: String? = null,
        accountLast4: String? = null,
        epochMillis: Long = t0,
        merchant: String = "SWIGGY",
    ) = MatchCandidate(
        amount = BigDecimal(amount),
        direction = direction,
        reference = reference,
        accountLast4 = accountLast4,
        epochMillis = epochMillis,
        merchant = merchant,
    )

    @Test
    fun noCandidatesMeansNone() {
        assertEquals(
            CaptureMatchResolution.None,
            CaptureMatchResolver.resolve(candidate(), emptyList()),
        )
    }

    @Test
    fun equalReferenceHighScoreIsDuplicate() {
        // Reference equality short-circuits the score to 1.0 even if amounts differ.
        val resolution = CaptureMatchResolver.resolve(
            candidate(reference = "UPI-42", amount = "999.00"),
            listOf(7 to candidate(reference = "UPI-42")),
        ) as CaptureMatchResolution.Duplicate
        assertEquals(7, resolution.transactionId)
        assertEquals(1.0, resolution.score, 1e-9)
    }

    @Test
    fun midScoreIsNeedsReview() {
        // No reference on either side: 0.15 base + 0.45 time (5 min) + 0.2 merchant = 0.8.
        val resolution = CaptureMatchResolver.resolve(
            candidate(),
            listOf(7 to candidate(epochMillis = t0 + 5 * 60_000L)),
        ) as CaptureMatchResolution.NeedsReview
        assertEquals(7, resolution.transactionId)
        assertEquals(0.8, resolution.score, 1e-9)
    }

    @Test
    fun differentReferencesScoreZeroAndStayNone() {
        assertEquals(
            CaptureMatchResolution.None,
            CaptureMatchResolver.resolve(
                candidate(reference = "111"),
                listOf(7 to candidate(reference = "222")),
            ),
        )
    }

    @Test
    fun amountMismatchStaysNone() {
        assertEquals(
            CaptureMatchResolution.None,
            CaptureMatchResolver.resolve(candidate(), listOf(7 to candidate(amount = "1.00"))),
        )
    }

    @Test
    fun bestCandidateWins() {
        val resolution = CaptureMatchResolver.resolve(
            candidate(),
            listOf(
                3 to candidate(amount = "1.00"),
                9 to candidate(epochMillis = t0 + 60_000L),
            ),
        ) as CaptureMatchResolution.NeedsReview
        assertEquals(9, resolution.transactionId)
        assertEquals(0.8, resolution.score, 1e-9)
    }
}
