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

// Auto-applied charges carry no template ID. Match one row per occurrence by the
// same date, comment and amount that the recurring-charge writer stores.
internal fun splitForecastBills(
    recorded: List<Transaction>, templates: List<RecurringTemplate>, today: LocalDate,
    through: LocalDate, pending: List<Transaction> = emptyList(),
): ForecastBills {
    data class Charge(val date: LocalDate, val comment: String, val amount: BigDecimal)
    fun Transaction.charge() = Charge(date.toLocalDate(), comment, value.stripTrailingZeros())
    val first = recorded.minOfOrNull { it.date.toLocalDate() } ?: today
    val occurrences = mutableMapOf<Charge, Int>()
    val due = mutableMapOf<Charge, Int>()
    for (template in templates.filter { it.isEffectivelyActive }) {
        val anchor = template.anchorDate?.toLocalDate() ?: if (template.cadence == "MONTHLY") {
            template.copy(nextPaymentDate = null).phaseAnchor(first.minusMonths(1))
        } else template.phaseAnchor(first)
        val next = template.resolvedNextPaymentDate(today)
        val amount = template.amount.stripTrailingZeros()
        for (date in template.cadenceSpec.occurrencesBetween(anchor, first, today.plusDays(1), Int.MAX_VALUE)) {
            val key = Charge(date, template.comment, amount)
            occurrences[key] = occurrences.getOrDefault(key, 0) + 1
        }
        var date = next
        while (date <= through) {
            val key = Charge(date, template.comment, amount)
            due[key] = due.getOrDefault(key, 0) + 1
            date = template.cadenceSpec.nextOccurrence(anchor, date)
        }
    }
    for ((key, count) in pending.filter { it.date.toLocalDate() <= through }.groupingBy { it.charge() }.eachCount()) {
        due[key] = maxOf(count, due.getOrDefault(key, 0))
    }
    val everyday = recorded.filter { row ->
        val key = row.charge()
        val reserved = due.getOrDefault(key, 0)
        val expected = occurrences.getOrDefault(key, 0)
        if (reserved > 0) due[key] = reserved - 1
        if (expected > 0) occurrences[key] = expected - 1
        reserved == 0 && expected == 0
    }
    return ForecastBills(everyday, due.entries.sumOf { (key, count) -> key.amount * count.toBigDecimal() })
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
