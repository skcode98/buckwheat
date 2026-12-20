package com.danilkinkin.buckwheat.parser.dedup

import com.danilkinkin.buckwheat.parser.MoneyDirection
import java.math.BigDecimal
import java.util.Locale
import kotlin.math.abs

/** One side of a duplicate comparison; no raw text, only parsed identity fields. */
data class MatchCandidate(
    val amount: BigDecimal,
    val direction: MoneyDirection,
    val reference: String? = null,
    val accountLast4: String? = null,
    val epochMillis: Long,
    val merchant: String = "",
)

enum class MatchBand { NONE, REVIEW, AUTO_MERGE }

/**
 * Fuzzy duplicate scoring adapted from pckt's rubric. Pure and explainable: every
 * signal is a documented constant. Auto-merge requires an equal reference, so a
 * plausible-but-wrong score can never silently destroy a money record.
 */
object CaptureMatcher {

    const val AUTO_MERGE = 0.75
    const val REVIEW = 0.5

    fun score(incoming: MatchCandidate, existing: MatchCandidate): Double {
        // Reference is decisive when both sides have one.
        if (incoming.reference != null && existing.reference != null) {
            return if (incoming.reference == existing.reference) 1.0 else 0.0
        }
        if (incoming.amount.compareTo(existing.amount) != 0) return 0.0
        if (incoming.direction != existing.direction) return 0.0

        var score = 0.15 // amount + direction already equal
        if (incoming.accountLast4 != null && existing.accountLast4 != null) {
            score += if (incoming.accountLast4 == existing.accountLast4) 0.25 else -0.5
        }
        val minutes = abs(incoming.epochMillis - existing.epochMillis) / 60_000.0
        score += when {
            minutes <= 5 -> 0.45
            minutes <= 30 -> 0.35
            minutes <= 180 -> 0.2
            minutes <= 1440 -> 0.1
            else -> 0.0
        }
        val jaccard = tokenJaccard(incoming.merchant, existing.merchant)
        score += when {
            jaccard >= 0.5 -> 0.2
            jaccard == 0.0 -> -0.1
            else -> 0.0
        }
        // Cross-source bonus / same-source penalty omitted: transactions have no
        // source column in Buckwheat.
        return score.coerceIn(0.0, 1.0)
    }

    fun band(score: Double, referencesEqual: Boolean): MatchBand = when {
        score >= AUTO_MERGE && referencesEqual -> MatchBand.AUTO_MERGE
        score >= REVIEW -> MatchBand.REVIEW
        else -> MatchBand.NONE
    }

    private fun tokenJaccard(a: String, b: String): Double {
        val left = tokens(a)
        val right = tokens(b)
        if (left.isEmpty() && right.isEmpty()) return 0.0
        val union = left + right
        val intersection = left.intersect(right)
        return intersection.size.toDouble() / union.size
    }

    private fun tokens(merchant: String): Set<String> =
        merchant.lowercase(Locale.ROOT)
            .split(Regex("""[^a-z0-9]+"""))
            .filter { it.isNotBlank() }
            .toSet()
}
