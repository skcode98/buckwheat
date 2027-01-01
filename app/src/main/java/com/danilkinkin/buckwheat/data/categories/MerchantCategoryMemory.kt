package com.danilkinkin.buckwheat.data.categories

import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.Transaction
import java.time.LocalDate
import java.time.ZoneId

// Merchant memory: once the user gives a merchant a category, later rows from the same
// merchant reuse it automatically on import/assignment.
// Only USER-sourced categories are learned (F13): an AI guess, an offline keyword hit or
// a merchant-rule backfill must never become a de-facto locked merchant rule.
// Pure functions over already-fetched rows so the behaviour is unit-testable without a DB.
object MerchantCategoryMemory {

    fun normalizeMerchant(comment: String): String =
        comment.lowercase()
            .replace(Regex("[^\\p{L}0-9 ]"), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    // Normalized merchant -> persisted category with the highest frequency (ties: most
    // recent), counting only rows the user categorized explicitly.
    fun learn(history: List<Transaction>): Map<String, String> {
        val categorized = history.filter {
            !it.category.isNullOrBlank() &&
                it.comment.isNotBlank() &&
                it.categorySource == CategorySource.USER
        }
        if (categorized.isEmpty()) return emptyMap()
        return categorized
            .groupBy { normalizeMerchant(it.comment) }
            .filterKeys { it.isNotBlank() }
            .mapNotNull { (merchant, txs) ->
                val winner = txs.groupBy { it.category.orEmpty() }
                    .entries
                    .maxWithOrNull(
                        compareBy<Map.Entry<String, List<Transaction>>> { it.value.size }
                            .thenBy { entry -> entry.value.maxOf { it.date.time } }
                    )?.key
                    ?.takeIf { it.isNotBlank() }
                winner?.let { merchant to it }
            }
            .toMap()
    }

    fun categoryFor(comment: String, learned: Map<String, String>): String? =
        learned[normalizeMerchant(comment)]

    // F10 lock-aware lookup: persisted merchant rules (a locked user rule first) beat the
    // in-memory majority vote, which itself beats nothing. Kept here so callers that
    // already hold learned history get the new precedence without a separate resolver call.
    fun categoryFor(
        comment: String,
        learned: Map<String, String>,
        rules: List<MerchantRuleCandidate>,
    ): String? =
        MerchantRuleResolver.bestMerchantRule(normalizeMerchant(comment), rules)?.category
            ?: categoryFor(comment, learned)

    // One-time "learn from history" draft: a merchant whose persisted history agrees on a
    // category, minus merchants already owned by a locked user rule (user beats history).
    data class MerchantLearningDraft(
        val pattern: String,
        val category: String,
        val sampleComment: String,
        val sourceRows: Int,
    )

    fun learningDrafts(
        history: List<Transaction>,
        rules: List<MerchantRuleCandidate> = emptyList(),
    ): List<MerchantLearningDraft> {
        val learned = learn(history)
        if (learned.isEmpty()) return emptyList()
        val rowsByPattern = history
            .filter { it.comment.isNotBlank() }
            .groupBy { normalizeMerchant(it.comment) }
        return learned.entries
            .mapNotNull { (pattern, category) ->
                if (pattern.isBlank()) return@mapNotNull null
                if (MerchantRuleResolver.bestMerchantRule(pattern, rules)?.lockedByUser == true) {
                    return@mapNotNull null
                }
                val rows = rowsByPattern[pattern].orEmpty()
                MerchantLearningDraft(
                    pattern = pattern,
                    category = category,
                    sampleComment = rows.firstOrNull()?.comment ?: pattern,
                    sourceRows = rows.size,
                )
            }
            .sortedBy { it.pattern }
    }

    // Screenshot-import duplicate: same type, same calendar day, same amount, same merchant.
    fun isDuplicate(candidate: Transaction, existing: List<Transaction>): Boolean {
        val day = candidate.date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate()
        val merchant = normalizeMerchant(candidate.comment)
        return existing.any { tx ->
            tx.type == candidate.type &&
                tx.date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate() == day &&
                tx.value.compareTo(candidate.value) == 0 &&
                normalizeMerchant(tx.comment) == merchant
        }
    }

    fun dayKey(tx: Transaction): String =
        "${tx.type}|${tx.value.setScale(2, java.math.RoundingMode.HALF_UP)}|" +
            "${tx.date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate()}|${normalizeMerchant(tx.comment)}"
}
