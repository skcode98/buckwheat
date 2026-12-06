package com.danilkinkin.buckwheat.data.categories

import com.danilkinkin.buckwheat.data.entities.Transaction
import java.time.LocalDate
import java.time.ZoneId

// Merchant memory: once the user (or keyword/AI assignment) gives a merchant a persisted
// category, later rows from the same merchant reuse it automatically on import/assignment.
// Pure functions over already-fetched rows so the behaviour is unit-testable without a DB.
object MerchantCategoryMemory {

    fun normalizeMerchant(comment: String): String =
        comment.lowercase()
            .replace(Regex("[^\\p{L}0-9 ]"), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    // Normalized merchant -> persisted category with the highest frequency (ties: most recent).
    fun learn(history: List<Transaction>): Map<String, String> {
        val categorized = history.filter { !it.category.isNullOrBlank() && it.comment.isNotBlank() }
        if (categorized.isEmpty()) return emptyMap()
        return categorized
            .groupBy { normalizeMerchant(it.comment) }
            .filterKeys { it.isNotBlank() }
            .mapValues { (_, txs) ->
                txs.groupBy { it.category!! }
                    .entries
                    .maxWithOrNull(
                        compareBy<Map.Entry<String, List<Transaction>>> { it.value.size }
                            .thenBy { entry -> entry.value.maxOf { it.date.time } }
                    )!!
                    .key
            }
    }

    fun categoryFor(comment: String, learned: Map<String, String>): String? =
        learned[normalizeMerchant(comment)]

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
