package com.danilkinkin.buckwheat.data.recurring

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// Cadence model for recurring payments and subscriptions (F12).
//
// Pure and deterministic: no Android, Room or DataStore imports, so the whole algorithm
// runs under plain JUnit. A payment series is accepted for a cadence when at least two
// gaps fit its window and at least 60% of all gaps fit (pckt's rule); the windows are
// wide enough for month-length noise (a 30/31/28-day monthly series still fits).
sealed class RecurringCadence(
    val key: String,
    val expectedGapDays: Int,
    val averagePeriodDays: Double,
) {
    abstract val window: IntRange

    // Persisted text form. Standard cadences use their enum-like key; a custom cadence
    // carries its day count ("CUSTOM:14") because it has no fixed table entry.
    open val storageKey: String get() = key

    data object Weekly : RecurringCadence("WEEKLY", 7, 7.0) {
        override val window: IntRange = 5..9
    }

    data object Monthly : RecurringCadence("MONTHLY", 30, 30.4) {
        override val window: IntRange = 25..36
    }

    data object Quarterly : RecurringCadence("QUARTERLY", 91, 91.25) {
        override val window: IntRange = 80..100
    }

    data object SemiAnnual : RecurringCadence("SEMI_ANNUAL", 182, 182.5) {
        override val window: IntRange = 165..200
    }

    data object Annual : RecurringCadence("ANNUAL", 365, 365.25) {
        override val window: IntRange = 330..400
    }

    data class Custom(val days: Int) : RecurringCadence("CUSTOM", days, days.toDouble()) {
        init {
            require(days > 0) { "custom cadence needs a positive day count" }
        }

        override val window: IntRange
            get() {
                val slack = max(1, (days * 0.2).roundToInt())
                return max(1, days - slack)..(days + slack)
            }

        override val storageKey: String get() = "$key:$days"
    }

    fun fits(gapDays: Long): Boolean = gapDays >= window.first && gapDays <= window.last

    // >=2 fitting gaps AND >=60% of all gaps fitting.
    fun fitGaps(gaps: List<Long>): Boolean {
        if (gaps.size < 2) return false
        val fitted = gaps.count { fits(it) }
        return fitted >= 2 && fitted * 5 >= gaps.size * 3
    }

    // Amount normalized to a monthly figure so templates of different cadences compare.
    fun monthlyEquivalent(amount: BigDecimal): BigDecimal =
        amount
            .multiply(BigDecimal("30.4"))
            .divide(BigDecimal.valueOf(averagePeriodDays), 2, RoundingMode.HALF_UP)

    // First occurrence on or after [date], counted from [anchor] (the first known due
    // date). Month-based cadences clamp to the target month's length but always compute
    // from the anchor, so a 31st anchor returns to the 31st after a short month.
    fun dueOnOrAfter(anchor: LocalDate, date: LocalDate): LocalDate {
        if (!anchor.isBefore(date)) return anchor
        var index = 1
        var occurrence = occurrence(anchor, index)
        while (occurrence.isBefore(date)) {
            index++
            occurrence = occurrence(anchor, index)
        }
        return occurrence
    }

    // First occurrence strictly after [after].
    fun nextOccurrence(anchor: LocalDate, after: LocalDate): LocalDate =
        dueOnOrAfter(anchor, after.plusDays(1))

    // Every occurrence in [from, until), capped. The due pipeline uses this to expand
    // a whole unapplied window: a weekly subscription can occur several times and an
    // app closed for a month must still see every missed monthly charge.
    fun occurrencesBetween(
        anchor: LocalDate,
        from: LocalDate,
        until: LocalDate,
        max: Int = 400,
    ): List<LocalDate> {
        if (!until.isAfter(from)) return emptyList()
        val result = mutableListOf<LocalDate>()
        var occurrence = dueOnOrAfter(anchor, from)
        while (occurrence.isBefore(until) && result.size < max) {
            result += occurrence
            occurrence = nextOccurrence(anchor, occurrence)
        }
        return result
    }

    // Stale when more than two expected cycles were missed.
    fun isStale(lastSeen: LocalDate, today: LocalDate): Boolean =
        ChronoUnit.DAYS.between(lastSeen, today) > expectedGapDays * 2L

    fun isOverdue(nextDate: LocalDate, today: LocalDate): Boolean = nextDate.isBefore(today)

    private fun occurrence(anchor: LocalDate, index: Int): LocalDate = when (this) {
        is Weekly -> anchor.plusWeeks(index.toLong())
        is Monthly -> anchor.plusMonthsClamped(index)
        is Quarterly -> anchor.plusMonthsClamped(index * 3)
        is SemiAnnual -> anchor.plusMonthsClamped(index * 6)
        is Annual -> anchor.plusMonthsClamped(index * 12)
        is Custom -> anchor.plusDays(days.toLong() * index)
    }

    companion object {
        // Lazy: a plain initializer here runs while the superclass <clinit> is still
        // in progress, so the nested data objects would still be null inside the list.
        val standard: List<RecurringCadence> by lazy {
            listOf(Weekly, Monthly, Quarterly, SemiAnnual, Annual)
        }

        // Persisted text back to a cadence. Unknown values fall back to monthly so a
        // corrupt backup row can never crash the list.
        fun fromKey(key: String?): RecurringCadence {
            val trimmed = key?.trim()?.uppercase().orEmpty()
            if (trimmed.startsWith("CUSTOM")) {
                val days = trimmed.substringAfter(':', "").toIntOrNull() ?: 30
                return Custom(days.coerceAtLeast(1))
            }
            return standard.firstOrNull { it.key == trimmed } ?: Monthly
        }

        // Best cadence for one merchant's gap list: most fitting gaps first, then the
        // smallest distance between the median gap and the cadence's expected gap.
        fun bestFit(gaps: List<Long>): RecurringCadence? {
            if (gaps.size < 2) return null
            val median = gaps.sorted()[gaps.size / 2]
            return standard
                .filter { it.fitGaps(gaps) }
                .sortedWith(
                    compareByDescending<RecurringCadence> { cadence -> gaps.count { cadence.fits(it) } }
                        .thenBy { cadence -> abs(median - cadence.expectedGapDays) }
                )
                .firstOrNull()
        }

        fun nextOccurrence(anchor: LocalDate, cadence: RecurringCadence, after: LocalDate): LocalDate =
            cadence.nextOccurrence(anchor, after)

        fun monthlyEquivalent(amount: BigDecimal, cadence: RecurringCadence): BigDecimal =
            cadence.monthlyEquivalent(amount)
    }
}

private fun LocalDate.plusMonthsClamped(months: Int): LocalDate {
    val target = YearMonth.from(this).plusMonths(months.toLong())
    return target.atDay(minOf(dayOfMonth, target.lengthOfMonth()))
}
