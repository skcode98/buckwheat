package com.danilkinkin.buckwheat.notifications

import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.roundToDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Calendar
import java.util.Date

class RecurringDueDedupTest {

    private val today = roundToDay(Date())
    private val anotherDay = roundToDay(
        Calendar.getInstance().apply {
            time = today
            add(Calendar.DAY_OF_YEAR, -1)
        }.time
    )

    private fun template(
        amount: String,
        comment: String = "Netflix",
        nextPaymentDate: Date? = null,
    ) = RecurringTemplate(
        amount = BigDecimal(amount),
        comment = comment,
        dayOfMonth = 1,
        nextPaymentDate = nextPaymentDate,
    )

    private fun spend(
        amount: String,
        comment: String = "Netflix",
        date: Date = today,
    ) = Transaction(
        type = TransactionType.SPENT,
        value = BigDecimal(amount),
        date = date,
        comment = comment,
    )

    @Test
    fun keepsTemplatesWithoutMatchingSpend() {
        val templates = listOf(template("5000.00", "Rent"), template("999.99", "Internet"))
        assertEquals(templates, filterAlreadyRecorded(templates, emptyList(), today))
    }

    @Test
    fun dropsTemplateAlreadyRecordedOnSameDay() {
        val templates = listOf(template("999.99", "Internet"), template("5000.00", "Rent"))
        val result = filterAlreadyRecorded(templates, listOf(spend("999.99", "Internet")), today)
        assertEquals(listOf(template("5000.00", "Rent")), result)
    }

    @Test
    fun keepsTemplateWithDifferentAmount() {
        val templates = listOf(template("999.99", "Internet"))
        val result = filterAlreadyRecorded(templates, listOf(spend("99.99", "Internet")), today)
        assertEquals(templates, result)
    }

    @Test
    fun keepsTemplateRecordedOnAnotherDay() {
        val templates = listOf(template("999.99", "Internet"))
        val result = filterAlreadyRecorded(templates, listOf(spend("999.99", "Internet", anotherDay)), today)
        assertEquals(templates, result)
    }

    @Test
    fun emptyListStaysEmpty() {
        assertEquals(emptyList<RecurringTemplate>(), filterAlreadyRecorded(emptyList(), emptyList(), today))
    }

    @Test
    fun normalizedCommentStillSuppresses() {
        val templates = listOf(template("999.99", "Netflix"))

        assertTrue(filterAlreadyRecorded(templates, listOf(spend("999.99", "NETFLIX!!")), today).isEmpty())
    }

    @Test
    fun amountWithinFivePercentSuppressesAndOutsideDoesNot() {
        val templates = listOf(template("1000.00", "Rent"))

        assertTrue(filterAlreadyRecorded(templates, listOf(spend("1049.00", "Rent")), today).isEmpty())
        assertEquals(templates, filterAlreadyRecorded(templates, listOf(spend("1051.00", "Rent")), today))
    }

    @Test
    fun overdueTemplateMatchesLatePaymentInsideTheWindow() {
        val due = roundToDay(
            Calendar.getInstance().apply {
                time = today
                add(Calendar.DAY_OF_YEAR, -5)
            }.time,
        )
        val templates = listOf(template("999.99", "Internet", nextPaymentDate = due))
        val latePayment = roundToDay(
            Calendar.getInstance().apply {
                time = today
                add(Calendar.DAY_OF_YEAR, -2)
            }.time,
        )
        val oldPayment = roundToDay(
            Calendar.getInstance().apply {
                time = today
                add(Calendar.DAY_OF_YEAR, -10)
            }.time,
        )

        assertTrue(
            filterAlreadyRecorded(templates, listOf(spend("999.99", "Internet", latePayment)), today)
                .isEmpty()
        )
        assertEquals(
            templates,
            filterAlreadyRecorded(templates, listOf(spend("999.99", "Internet", oldPayment)), today),
        )
    }
}
