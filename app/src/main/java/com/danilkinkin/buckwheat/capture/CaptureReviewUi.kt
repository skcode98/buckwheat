package com.danilkinkin.buckwheat.capture

import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.CaptureStatus
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.parser.MoneyDirection
import com.danilkinkin.buckwheat.parser.dedup.CaptureMatcher
import com.danilkinkin.buckwheat.parser.dedup.MatchCandidate

/** Filter chips of the pending captures sheet. */
enum class CaptureListFilter {
    /** Everything still unresolved, including rows flagged for review. */
    OPEN,

    /** Only rows the matcher flagged as a plausible duplicate. */
    NEEDS_REVIEW,

    /** Terminal tombstones inside the retention window. */
    RESOLVED;

    fun matches(capture: PendingCapture): Boolean = when (this) {
        OPEN -> !CaptureDedupPolicy.isTerminal(capture.status)
        NEEDS_REVIEW -> capture.status == CaptureStatus.NEEDS_REVIEW
        RESOLVED -> CaptureDedupPolicy.isTerminal(capture.status)
    }
}

/** Filter chips of the capture log sheet. */
enum class CaptureLogFilter { ALL, REJECTED, RESOLVED }

/** A transaction a capture may be a duplicate of, with the matcher score (0..1). */
data class CaptureMergeCandidate(
    val transaction: Transaction,
    val score: Double,
)

/**
 * Pure UI decisions for capture review: candidate selection and merge field policy.
 * Kept out of the composables and the ViewModel so they are unit-testable on the JVM.
 */
object CaptureReviewUi {

    /** Same review threshold the ingestor uses, so the panel agrees with the status. */
    const val MERGE_CANDIDATE_MIN_SCORE = CaptureMatcher.REVIEW

    /**
     * Best transaction to offer in the merge panel, or null when nothing scores high
     * enough. Only parsed identity fields are compared; no notification text exists here.
     */
    fun bestCandidate(
        capture: PendingCapture,
        transactions: List<Transaction>,
        accountsById: Map<Long, Account> = emptyMap(),
    ): CaptureMergeCandidate? {
        val incomingDirection = capture.type.toMoneyDirectionOrNull() ?: return null
        val incoming = MatchCandidate(
            amount = capture.amount,
            direction = incomingDirection,
            reference = capture.reference,
            accountLast4 = capture.accountId
                ?.let { accountsById[it]?.last4Digits }
                ?.takeIf { it.isNotBlank() },
            epochMillis = capture.detectedAt.time,
            merchant = capture.merchant,
        )
        return transactions.asSequence()
            .mapNotNull { transaction ->
                val direction = transaction.type.toMoneyDirectionOrNull() ?: return@mapNotNull null
                val candidate = MatchCandidate(
                    amount = transaction.value,
                    direction = direction,
                    // Buckwheat transactions store no payment reference.
                    reference = null,
                    accountLast4 = transaction.accountId
                        ?.let { accountsById[it]?.last4Digits }
                        ?.takeIf { it.isNotBlank() },
                    epochMillis = transaction.date.time,
                    merchant = transaction.comment,
                )
                val score = CaptureMatcher.score(incoming, candidate)
                if (score >= MERGE_CANDIDATE_MIN_SCORE) {
                    CaptureMergeCandidate(transaction, score)
                } else {
                    null
                }
            }
            .maxByOrNull { it.score }
    }

    /**
     * Merge field policy: the existing money record always wins; the capture only fills
     * blanks (comment, spend category, account). Amount, type and date never change.
     */
    fun mergeFields(
        existing: Transaction,
        capture: PendingCapture,
        category: String?,
        accountId: Long?,
    ): Transaction {
        val filledCategory = existing.category
            ?: category.takeIf { existing.type == TransactionType.SPENT }
        val merged = existing.copy(
            comment = existing.comment.ifBlank { capture.merchant.trim() },
            category = filledCategory,
            // A category the user picked in the merge panel is a user choice; an
            // already-stored category keeps its own provenance.
            categorySource = if (existing.category == null) {
                filledCategory?.let { CategorySource.USER }
            } else {
                existing.categorySource
            },
            accountId = existing.accountId ?: accountId,
        )
        // uid lives in the class body, so copy() drops it; keep the row identity.
        merged.uid = existing.uid
        return merged
    }

    private fun TransactionType.toMoneyDirectionOrNull(): MoneyDirection? = when (this) {
        TransactionType.SPENT -> MoneyDirection.SPENT
        TransactionType.INCOME -> MoneyDirection.INCOME
        TransactionType.TRANSFER, TransactionType.SET_DAILY_BUDGET -> null
    }
}
