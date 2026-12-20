package com.danilkinkin.buckwheat.notifications

import com.danilkinkin.buckwheat.data.categories.MerchantCategoryMemory
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.resolvedNextPaymentDate
import com.danilkinkin.buckwheat.util.roundToDay
import com.danilkinkin.buckwheat.util.toLocalDate
import java.math.BigDecimal
import java.util.Date

// A charge counts as the same subscription when the merchant matches after
// normalization and the amount is within ±5% (a price change or a partial charge must
// not double-list the reminder, but a different plan must).
private val AMOUNT_TOLERANCE = BigDecimal("0.05")

// Filters out templates whose payment is already recorded, so the reminder doesn't
// double-list payments that the auto-apply pipeline (SILENT mode) or a manual entry
// already recorded. Matching window: from the due date (or today when the due date is
// still in the future) through today. A late payment therefore still belongs to the
// overdue cycle, while a payment from the previous cycle can never suppress the
// current one. Kept separate from the receiver so the matching can be verified on the
// JVM (Robolectric).
internal fun filterAlreadyRecorded(
    templates: List<RecurringTemplate>,
    spends: List<Transaction>,
    day: Date,
): List<RecurringTemplate> {
    val today = roundToDay(day).toLocalDate()
    return templates.filterNot { template ->
        val due = template.resolvedNextPaymentDate(today)
        val windowStart = if (due.isAfter(today)) today else due
        val tolerance = template.amount.abs().multiply(AMOUNT_TOLERANCE)
        val templateMerchant = MerchantCategoryMemory.normalizeMerchant(template.comment)

        spends.any { spend ->
            spend.type == TransactionType.SPENT &&
                !spend.isBudgetMarker &&
                MerchantCategoryMemory.normalizeMerchant(spend.comment) == templateMerchant &&
                spend.value.subtract(template.amount).abs() <= tolerance &&
                !spend.date.toLocalDate().isBefore(windowStart) &&
                !spend.date.toLocalDate().isAfter(today)
        }
    }
}
