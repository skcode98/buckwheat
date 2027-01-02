package com.danilkinkin.buckwheat.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.util.Date

// Automatic lifecycle of a template. `enabled` stays the user's pause switch, so the
// effective state is enabled && state == ACTIVE (a hidden template keeps its settings
// but stops charging and stops reserving money).
enum class RecurringTemplateState { ACTIVE, HIDDEN }

// Where a template came from. MANDATE is reserved for the privacy-gated mandate flow.
enum class RecurringTemplateSource { MANUAL, DETECTED, MANDATE }

enum class RecurringEndMode { NEVER, UNTIL_DATE, AFTER_COUNT }

@Entity(
    tableName = "recurring_templates",
    indices = [Index("state", "next_payment_date")],
)
data class RecurringTemplate(
    val amount: BigDecimal,
    val comment: String,
    @ColumnInfo(name = "day_of_month")
    val dayOfMonth: Int,
    val enabled: Boolean = true,
    @PrimaryKey(autoGenerate = true) val id: Int = 0,

    // F12 lifecycle fields. Appended after id so every existing positional call site
    // keeps compiling, and all defaulted so legacy rows/backups stay monthly, active
    // and manual. `next_payment_date` is derived lazily from day_of_month/anchor when
    // absent (see resolvedNextPaymentDate).
    @ColumnInfo(name = "cadence", defaultValue = "MONTHLY")
    val cadence: String = RecurringCadence.Monthly.storageKey,
    @ColumnInfo(name = "anchor_date")
    val anchorDate: Date? = null,
    @ColumnInfo(name = "next_payment_date")
    val nextPaymentDate: Date? = null,
    @ColumnInfo(name = "last_paid_date")
    val lastPaidDate: Date? = null,
    @ColumnInfo(name = "state", defaultValue = "ACTIVE")
    val state: RecurringTemplateState = RecurringTemplateState.ACTIVE,
    @ColumnInfo(name = "source", defaultValue = "MANUAL")
    val source: RecurringTemplateSource = RecurringTemplateSource.MANUAL,
    @ColumnInfo(name = "mandate_key")
    val mandateKey: String? = null,
    val category: String? = null,
    @ColumnInfo(name = "end_mode", defaultValue = "NEVER")
    val endMode: RecurringEndMode = RecurringEndMode.NEVER,
    // Inclusive last occurrence date for UNTIL_DATE.
    @ColumnInfo(name = "end_date")
    val endDate: Date? = null,
    // Remaining generated occurrences for AFTER_COUNT.
    @ColumnInfo(name = "remaining_count")
    val remainingCount: Int? = null,
) {
    val cadenceSpec: RecurringCadence get() = RecurringCadence.fromKey(cadence)

    val isEffectivelyActive: Boolean
        get() = enabled && state == RecurringTemplateState.ACTIVE
}

// Next charge date for display and due checks: the stored date when present, otherwise
// the next occurrence of day_of_month (monthly) or of the anchor (other cadences) from
// today. Never persisted by this helper; the due pipeline writes it when it charges.
fun RecurringTemplate.resolvedNextPaymentDate(today: LocalDate): LocalDate {
    nextPaymentDate?.let { return it.toLocalDate() }
    val anchor = anchorDate?.toLocalDate()
        ?: today.withDayOfMonth(dayOfMonth.coerceIn(1, today.lengthOfMonth()))
    return cadenceSpec.dueOnOrAfter(anchor, today)
}

// True when the reminder should list this template: a stored next date that is due or
// overdue, or - for legacy rows without one - the exact day-of-month occurrence (the
// historical behaviour; without a stored date there is nothing to call "overdue").
fun RecurringTemplate.isDueForReminder(today: LocalDate): Boolean {
    nextPaymentDate?.let { return !it.toLocalDate().isAfter(today) }
    return dayOfMonth.coerceIn(1, today.lengthOfMonth()) == today.dayOfMonth
}

// Stable phase anchor for occurrence math: the stored anchor, else the stored next
// date, else day_of_month placed in a month long enough to hold it. The last case keeps
// a 31st bill exact: Jan 31 -> Feb 28 -> Mar 31 instead of drifting to Mar 28.
fun RecurringTemplate.phaseAnchor(fallback: LocalDate): LocalDate {
    anchorDate?.let { return it.toLocalDate() }
    nextPaymentDate?.let { return it.toLocalDate() }
    val day = dayOfMonth.coerceAtLeast(1)
    var month = YearMonth.from(fallback)
    var guard = 0
    while (month.lengthOfMonth() < day && guard < 12) {
        month = month.minusMonths(1)
        guard++
    }
    return month.atDay(day.coerceAtMost(month.lengthOfMonth()))
}
