package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.data.categories.MerchantCategoryMemory
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class RecurringSuggestion(
    val comment: String,
    val amount: BigDecimal,
    // Null for non-monthly cadences: day-of-month is only meaningful for a monthly bill.
    val dayOfMonth: Int?,
    val occurrences: Int,
    val cadence: RecurringCadence,
    val lastDate: LocalDate,
    // The payment date expected after the last seen one. It can be in the past, which is
    // exactly what isOverdue reports; the add action advances it to the future.
    val nextDate: LocalDate,
    val monthlyCost: BigDecimal,
    val isOverdue: Boolean,
)

// Detects likely recurring spends from history: same merchant, at least 3 distinct days,
// a stable amount (payments within ±20% of the median are kept), and a cadence whose gap
// window fits at least 2 gaps and >=60% of them. Cadence-specific stale cutoff replaces
// the old fixed 45 days, so a weekly subscription goes stale much sooner than a yearly
// one. Pure and deterministic so the suggestion list is unit-testable and never
// surprises the user with a template they already have.
object RecurringSuggestions {

    private val AMOUNT_TOLERANCE = BigDecimal("0.20")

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

            // Median of every payment first, then keep only the ones inside ±20%.
            val amounts = distinctDays.map { it.value }.sorted()
            val medianAmount = amounts[amounts.size / 2]
            if (medianAmount <= BigDecimal.ZERO) return@mapNotNull null
            val tolerance = medianAmount.multiply(AMOUNT_TOLERANCE)
            val stable = distinctDays.filter { (it.value - medianAmount).abs() <= tolerance }
            if (stable.size < 3) return@mapNotNull null

            val gaps = stable.zipWithNext { a, b ->
                ChronoUnit.DAYS.between(a.date.toLocalDate(), b.date.toLocalDate())
            }
            val cadence = RecurringCadence.bestFit(gaps) ?: return@mapNotNull null

            val lastDate = stable.last().date.toLocalDate()
            if (cadence.isStale(lastDate, today)) return@mapNotNull null

            val firstDate = stable.first().date.toLocalDate()
            val nextDate = cadence.nextOccurrence(firstDate, lastDate)

            val daysOfMonth = stable.map { it.date.toLocalDate().dayOfMonth }.sorted()
            val medianDay = daysOfMonth[daysOfMonth.size / 2].coerceIn(1, 31)
            val comment = stable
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
                dayOfMonth = medianDay.takeIf { cadence is RecurringCadence.Monthly },
                occurrences = stable.size,
                cadence = cadence,
                lastDate = lastDate,
                nextDate = nextDate,
                monthlyCost = cadence.monthlyEquivalent(medianAmount),
                isOverdue = cadence.isOverdue(nextDate, today),
            )
        }

        return suggestions
            .sortedWith(compareByDescending<RecurringSuggestion> { it.occurrences }.thenByDescending { it.amount })
            .take(maxCount.coerceAtLeast(1))
    }
}
