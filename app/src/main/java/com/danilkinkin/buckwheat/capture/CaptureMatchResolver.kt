package com.danilkinkin.buckwheat.capture

import com.danilkinkin.buckwheat.parser.dedup.CaptureMatcher
import com.danilkinkin.buckwheat.parser.dedup.MatchBand
import com.danilkinkin.buckwheat.parser.dedup.MatchCandidate

/** Outcome of scoring a capture against recent transactions (F2). */
sealed interface CaptureMatchResolution {
    /** High score with an equal payment reference: link the transaction, do not notify. */
    data class Duplicate(val transactionId: Int, val score: Double) : CaptureMatchResolution

    /** Plausible duplicate: keep the capture for the user with a merge score. */
    data class NeedsReview(val transactionId: Int, val score: Double) : CaptureMatchResolution

    data object None : CaptureMatchResolution
}

/**
 * Pure best-match selection over already-loaded candidates. Never deletes or rewrites a
 * money record: the strongest automatic outcome is marking the capture as a duplicate
 * of an existing transaction, and everything less certain stays for user review.
 */
object CaptureMatchResolver {

    /** @param candidates transaction uid to its [MatchCandidate]. */
    fun resolve(
        incoming: MatchCandidate,
        candidates: List<Pair<Int, MatchCandidate>>,
    ): CaptureMatchResolution {
        if (candidates.isEmpty()) return CaptureMatchResolution.None
        val (transactionId, candidate) = candidates.maxBy { (_, candidate) ->
            CaptureMatcher.score(incoming, candidate)
        }
        val score = CaptureMatcher.score(incoming, candidate)
        // Auto-merge is only allowed when both sides carry the same payment reference.
        val referencesEqual =
            incoming.reference != null && incoming.reference == candidate.reference
        return when (CaptureMatcher.band(score, referencesEqual)) {
            MatchBand.AUTO_MERGE -> CaptureMatchResolution.Duplicate(transactionId, score)
            MatchBand.REVIEW -> CaptureMatchResolution.NeedsReview(transactionId, score)
            MatchBand.NONE -> CaptureMatchResolution.None
        }
    }
}
