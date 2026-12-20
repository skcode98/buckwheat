package com.danilkinkin.buckwheat.notifications

import android.content.Context
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.toLocalDate
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Builds the notification body listing recurring payments that are due or overdue.
// Kept separate from the receiver so the formatting can be verified on the JVM
// (Robolectric). The plain monthly/due-today row keeps its historical shape; cadence
// and overdue labels are appended only when they carry information.
internal fun buildRecurringDueText(
    context: Context,
    templates: List<RecurringTemplate>,
    currency: ExtendCurrency,
    today: LocalDate = LocalDate.now(),
): String = templates.joinToString("\n") { template ->
    val amount = numberFormat(context, template.amount, currency).trim()
    val base = if (template.comment.isBlank()) amount else "${template.comment} — $amount"
    val labels = buildList {
        if (template.cadenceSpec !is RecurringCadence.Monthly) {
            add(cadenceLabel(context, template.cadenceSpec))
        }
        val due = template.nextPaymentDate?.toLocalDate()
        if (due != null && due.isBefore(today)) {
            add(
                context.getString(
                    R.string.recurring_next_charge_overdue,
                    ChronoUnit.DAYS.between(due, today).toInt(),
                )
            )
        }
    }
    if (labels.isEmpty()) base else "$base · ${labels.joinToString(" · ")}"
}

private fun cadenceLabel(context: Context, cadence: RecurringCadence): String = when (cadence) {
    is RecurringCadence.Weekly -> context.getString(R.string.recurring_cadence_weekly)
    is RecurringCadence.Monthly -> context.getString(R.string.recurring_cadence_monthly)
    is RecurringCadence.Quarterly -> context.getString(R.string.recurring_cadence_quarterly)
    is RecurringCadence.SemiAnnual -> context.getString(R.string.recurring_cadence_semi_annual)
    is RecurringCadence.Annual -> context.getString(R.string.recurring_cadence_annual)
    is RecurringCadence.Custom -> context.getString(R.string.recurring_cadence_custom, cadence.days)
}
