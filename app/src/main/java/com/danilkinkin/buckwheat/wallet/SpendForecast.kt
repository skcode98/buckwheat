package com.danilkinkin.buckwheat.wallet

import com.danilkinkin.buckwheat.util.countDays
import com.danilkinkin.buckwheat.util.roundToDay
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Date
import java.time.LocalDate
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.phaseAnchor
import com.danilkinkin.buckwheat.data.entities.resolvedNextPaymentDate
import com.danilkinkin.buckwheat.util.toLocalDate

internal data class ForecastBills(val everyday: List<Transaction>, val scheduled: BigDecimal)

// Only rows written by the recurring-charge pipeline carry recurringTemplateId.
// Rows without it are ordinary user entries or legacy rows of unknown origin; they
// must never be reclassified just because their date, comment and amount match a bill.
internal fun splitForecastBills(
    recorded: List<Transaction>, templates: List<RecurringTemplate>, today: LocalDate,
    through: LocalDate, pending: List<Transaction> = emptyList(),
): ForecastBills {
    data class Occurrence(val templateId: Int, val date: LocalDate)
    val first = recorded.minOfOrNull { it.date.toLocalDate() } ?: today
    val due = mutableMapOf<Occurrence, BigDecimal>()
    for (template in templates.filter { it.isEffectivelyActive }) {
        val anchor = template.anchorDate?.toLocalDate() ?: if (template.cadence == "MONTHLY") {
            template.copy(nextPaymentDate = null).phaseAnchor(first.minusMonths(1))
        } else template.phaseAnchor(first)
        val next = template.resolvedNextPaymentDate(today)
        val amount = template.amount.stripTrailingZeros()
        var date = next
        while (date <= through) {
            due[Occurrence(template.id, date)] = amount
            date = template.cadenceSpec.nextOccurrence(anchor, date)
        }
    }
    // Pending charges are already expected recurring entries from the same pipeline.
    // Keep one scheduled occurrence even if its template became inactive mid-sheet.
    for (row in pending) {
        val templateId = row.recurringTemplateId ?: continue
        val date = row.date.toLocalDate()
        val key = Occurrence(templateId, date)
        if (date <= through && key !in due) {
            due[key] = row.value.stripTrailingZeros()
        }
    }
    val recordedOccurrences = recorded.mapNotNull { row ->
        row.recurringTemplateId?.let { Occurrence(it, row.date.toLocalDate()) }
    }
    // Pending rows are still expected charges: they keep their scheduled amount until
    // a recorded charge with matching provenance settles that occurrence.
    val settled = recordedOccurrences.toHashSet()
    val everyday = recorded.filter { it.recurringTemplateId == null }
    val scheduled = due.filterKeys { it !in settled }
        .values.fold(BigDecimal.ZERO, BigDecimal::add)
    return ForecastBills(everyday, scheduled)
}

data class SpendForecast(
    val projectedPercent: BigDecimal,
    val projectedTotal: BigDecimal,
)

/** Estimate by weekday, using two days at the current pace to temper sparse observations. */
internal fun predictDays(
    observed: Map<LocalDate, BigDecimal>,
    currentPace: BigDecimal,
    from: LocalDate,
    through: LocalDate,
): Map<LocalDate, BigDecimal> {
    val rates = observed.entries.groupBy { it.key.dayOfWeek }.mapValues { (_, samples) ->
        (samples.sumOf { it.value } + currentPace * BigDecimal("2"))
            .divide((samples.size + 2).toBigDecimal(), 2, RoundingMode.HALF_UP)
    }
    val fallback = currentPace.setScale(2, RoundingMode.HALF_UP)
    return (from.toEpochDay()..through.toEpochDay()).associate { epoch ->
        val day = LocalDate.ofEpochDay(epoch)
        day to (rates[day.dayOfWeek] ?: fallback).max(BigDecimal.ZERO)
    }
}

fun forecastEndOfPeriodSpend(
    budget: BigDecimal,
    spent: BigDecimal,
    startDate: Date,
    finishDate: Date,
    today: Date,
): SpendForecast? {
    if (budget <= BigDecimal.ZERO || spent <= BigDecimal.ZERO) return null

    val elapsedEnd = if (today.before(finishDate)) roundToDay(today) else roundToDay(finishDate)
    val elapsedDays = countDays(elapsedEnd, startDate).toLong()
    val totalDays = countDays(finishDate, startDate).toLong()

    if (elapsedDays <= 0 || totalDays <= 0) return null

    val projectedTotal = spent.multiply(totalDays.toBigDecimal())
        .divide(elapsedDays.toBigDecimal(), 2, RoundingMode.HALF_UP)
    val projectedPercent = projectedTotal
        .multiply(BigDecimal(100))
        .divide(budget, 1, RoundingMode.HALF_UP)

    return SpendForecast(
        projectedPercent = projectedPercent,
        projectedTotal = projectedTotal,
    )
}

// Distribute whole cents first, then award any leftover cents by largest remainder.
internal fun <K> allocateForecast(total: BigDecimal, weights: Map<K, BigDecimal>): Map<K, BigDecimal> {
    val positive = weights.filterValues { it.signum() > 0 }
    if (total.signum() <= 0 || positive.isEmpty()) return emptyMap()
    val cents = total.movePointRight(2).setScale(0, RoundingMode.HALF_UP)
    val sum = positive.values.reduce(BigDecimal::add)
    val shares = positive.mapValues { (_, weight) -> (cents * weight).divideAndRemainder(sum) }
    val extra = (cents - shares.values.sumOf { it[0] }).intValueExact()
    val winners = shares.keys.sortedByDescending { shares.getValue(it)[1] }.take(extra).toSet()
    return shares.mapValues { (key, share) ->
        (share[0] + if (key in winners) BigDecimal.ONE else BigDecimal.ZERO).movePointLeft(2).setScale(2)
    }
}
