package com.danilkinkin.buckwheat.capture

import com.danilkinkin.buckwheat.data.entities.CaptureStatus
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class CaptureReviewUiTest {

    private val t0 = 1_700_000_000_000L
    private val minute = 60_000L
    private val day = 24L * 60L * minute

    private fun capture(
        status: CaptureStatus = CaptureStatus.PENDING,
        amount: String = "500.00",
        type: TransactionType = TransactionType.SPENT,
        merchant: String = "SWIGGY",
        detectedAt: Long = t0,
    ) = PendingCapture(
        packageName = "com.example.bank",
        amount = BigDecimal(amount),
        type = type,
        merchant = merchant,
        detectedAt = Date(detectedAt),
        dedupKey = "dedup-key",
        status = status,
    )

    private fun transaction(
        value: String = "500.00",
        type: TransactionType = TransactionType.SPENT,
        comment: String = "SWIGGY",
        date: Long = t0,
        accountId: Long? = null,
        category: String? = null,
    ) = Transaction(
        type = type,
        value = BigDecimal(value),
        date = Date(date),
        comment = comment,
        category = category,
        accountId = accountId,
    )

    @Test
    fun openFilterMatchesEveryUnresolvedStatus() {
        assertTrue(CaptureListFilter.OPEN.matches(capture(CaptureStatus.PENDING)))
        assertTrue(CaptureListFilter.OPEN.matches(capture(CaptureStatus.NEEDS_REVIEW)))
        assertTrue(CaptureListFilter.OPEN.matches(capture(CaptureStatus.READY)))
        assertFalse(CaptureListFilter.OPEN.matches(capture(CaptureStatus.CONFIRMED)))
        assertFalse(CaptureListFilter.OPEN.matches(capture(CaptureStatus.MERGED)))
        assertFalse(CaptureListFilter.OPEN.matches(capture(CaptureStatus.DISMISSED)))
        assertFalse(CaptureListFilter.OPEN.matches(capture(CaptureStatus.DUPLICATE)))
        assertFalse(CaptureListFilter.OPEN.matches(capture(CaptureStatus.FAILED)))
    }

    @Test
    fun needsReviewFilterMatchesOnlyFlaggedRows() {
        assertTrue(CaptureListFilter.NEEDS_REVIEW.matches(capture(CaptureStatus.NEEDS_REVIEW)))
        assertFalse(CaptureListFilter.NEEDS_REVIEW.matches(capture(CaptureStatus.PENDING)))
        assertFalse(CaptureListFilter.NEEDS_REVIEW.matches(capture(CaptureStatus.CONFIRMED)))
    }

    @Test
    fun resolvedFilterMatchesOnlyTerminalRows() {
        assertTrue(CaptureListFilter.RESOLVED.matches(capture(CaptureStatus.CONFIRMED)))
        assertTrue(CaptureListFilter.RESOLVED.matches(capture(CaptureStatus.MERGED)))
        assertTrue(CaptureListFilter.RESOLVED.matches(capture(CaptureStatus.DISMISSED)))
        assertTrue(CaptureListFilter.RESOLVED.matches(capture(CaptureStatus.DUPLICATE)))
        assertTrue(CaptureListFilter.RESOLVED.matches(capture(CaptureStatus.FAILED)))
        assertFalse(CaptureListFilter.RESOLVED.matches(capture(CaptureStatus.PENDING)))
        assertFalse(CaptureListFilter.RESOLVED.matches(capture(CaptureStatus.NEEDS_REVIEW)))
    }

    @Test
    fun mergeFillsOnlyBlankFields() {
        val existing = transaction(comment = "", accountId = null, category = null)
        existing.uid = 42
        val merged = CaptureReviewUi.mergeFields(
            existing = existing,
            capture = capture(merchant = "  Swiggy  "),
            category = "Food",
            accountId = 7,
        )
        assertEquals("Swiggy", merged.comment)
        assertEquals("Food", merged.category)
        assertEquals(CategorySource.USER, merged.categorySource)
        assertEquals(7L, merged.accountId)
        // Row identity and money fields never change on merge.
        assertEquals(42, merged.uid)
        assertEquals(existing.value, merged.value)
        assertEquals(existing.type, merged.type)
        assertEquals(existing.date, merged.date)
    }

    @Test
    fun mergeKeepsExistingValues() {
        val existing = transaction(
            comment = "Coffee",
            accountId = 2,
            category = "Dining",
        )
        val merged = CaptureReviewUi.mergeFields(
            existing = existing,
            capture = capture(merchant = "Swiggy"),
            category = "Food",
            accountId = 7,
        )
        assertEquals(existing, merged)
    }

    @Test
    fun mergeNeverSetsCategoryOnIncome() {
        val existing = transaction(type = TransactionType.INCOME, category = null)
        val merged = CaptureReviewUi.mergeFields(
            existing = existing,
            capture = capture(type = TransactionType.INCOME),
            category = "Food",
            accountId = null,
        )
        assertNull(merged.category)
    }

    @Test
    fun bestCandidatePicksTheStrongestMatch() {
        val best = CaptureReviewUi.bestCandidate(
            capture = capture(detectedAt = t0),
            transactions = listOf(
                transaction(date = t0 + 10 * day),
                transaction(date = t0 + 5 * minute),
                transaction(date = t0 + 2 * 60 * minute),
            ),
        )
        val picked = best!!
        assertEquals(t0 + 5 * minute, picked.transaction.date.time)
        assertTrue(picked.score >= CaptureReviewUi.MERGE_CANDIDATE_MIN_SCORE)
    }

    @Test
    fun bestCandidateRejectsWeakOrDifferentRecords() {
        assertNull(
            CaptureReviewUi.bestCandidate(
                capture = capture(),
                transactions = listOf(transaction(date = t0 + 10 * day)),
            ),
        )
        assertNull(
            CaptureReviewUi.bestCandidate(
                capture = capture(),
                transactions = listOf(transaction(value = "1.00", date = t0 + minute)),
            ),
        )
        assertNull(
            CaptureReviewUi.bestCandidate(
                capture = capture(),
                transactions = listOf(transaction(type = TransactionType.TRANSFER, date = t0 + minute)),
            ),
        )
    }
}
