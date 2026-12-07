package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.data.categories.MerchantCategoryMemory
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.agent.tools.toLocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class RecurringSuggestion(
    val comment: String,
    val amount: BigDecimal,
    val dayOfMonth: Int,
    val occurrences: Int,
)

// Detects likely monthly recurring spends from history: same merchant on a roughly
// monthly cadence (>=3 distinct days, median gap 27-33 days, most gaps 24-35 days)
// with a stable amount (within 15% of the median). Pure and deterministic so the
// suggestion list is unit-testable and never surprises the user with a template
// they already have.
object RecurringSuggestions {

    fun detect(
        transactions: List<Transaction>,
        existingTemplates: List<RecurringTemplate>,
        today: LocalDate,
        maxCount: Int = 5,
    ): List<RecurringSuggestion> {
        val existingKeys = existingTemplates
            .map { MerchantCategoryMemory.normalizeMerchant(it.comment) }
            .filter { it.isNotBlank() }
            .toSet()

        val byMerchant = transactions
            .filter { it.type == TransactionType.SPENT }
            .groupBy { MerchantCategoryMemory.normalizeMerchant(it.comment) }
            .filterKeys { it.isNotBlank() && it !in existingKeys }

        val suggestions = byMerchant.values.mapNotNull { group ->
            val distinctDays = group
                .groupBy { it.date.toLocalDate() }
                .map { (_, sameDay) -> sameDay.first() }
                .sortedBy { it.date }
            if (distinctDays.size < 3) return@mapNotNull null

            val lastDay = distinctDays.last().date.toLocalDate()
            if (ChronoUnit.DAYS.between(lastDay, today) > 45) return@mapNotNull null

            val gaps = distinctDays.zipWithNext { a, b ->
                ChronoUnit.DAYS.between(a.date.toLocalDate(), b.date.toLocalDate())
            }
            val medianGap = gaps.sorted()[gaps.size / 2]
            if (medianGap !in 27..33) return@mapNotNull null
            val inCadence = gaps.count { it in 24..35 }
            if (inCadence * 5 < gaps.size * 4) return@mapNotNull null

            val amounts = distinctDays.map { it.value }.sorted()
            val medianAmount = amounts[amounts.size / 2]
            if (medianAmount <= BigDecimal.ZERO) return@mapNotNull null
            val tolerance = medianAmount.multiply(BigDecimal("0.15"))
            if (amounts.any { (it - medianAmount).abs() > tolerance }) return@mapNotNull null

            val daysOfMonth = distinctDays.map { it.date.toLocalDate().dayOfMonth }.sorted()
            val medianDay = daysOfMonth[daysOfMonth.size / 2].coerceIn(1, 31)
            val comment = distinctDays
                .map { it.comment.trim() }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                ?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null

            RecurringSuggestion(
                comment = comment,
                amount = medianAmount.setScale(2, RoundingMode.HALF_UP),
                dayOfMonth = medianDay,
                occurrences = distinctDays.size,
            )
        }

        return suggestions
            .sortedWith(compareByDescending<RecurringSuggestion> { it.occurrences }.thenByDescending { it.amount })
            .take(maxCount.coerceAtLeast(1))
    }
}
