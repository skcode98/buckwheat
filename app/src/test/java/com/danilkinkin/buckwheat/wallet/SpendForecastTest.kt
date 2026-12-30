package com.danilkinkin.buckwheat.wallet

import com.danilkinkin.buckwheat.util.toDate
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class SpendForecastTest {
    @Test
    fun ordinaryPurchaseMatchingFutureBillRemainsEverydayAndDoesNotCancelBill() {
        val day = LocalDate.of(2026, 12, 15)
        val bill = RecurringTemplate(BigDecimal.TEN, "Pass", 15, nextPaymentDate = day.toDate())
        val purchase = Transaction(TransactionType.SPENT, BigDecimal.TEN, day.toDate(), "Pass")

        val split = splitForecastBills(listOf(purchase), listOf(bill), day, day)

        assertEquals(listOf(purchase), split.everyday)
        assertEquals(0, BigDecimal.TEN.compareTo(split.scheduled))
    }

    @Test
    fun recordedBillIsNotEstimatedOrReservedAgain() {
        val today = LocalDate.of(2026, 8, 10)
        val bill = RecurringTemplate(
            BigDecimal("100"), "Rent", 10, id = 1, nextPaymentDate = today.toDate(),
        )
        val payment = Transaction(
            TransactionType.SPENT,
            BigDecimal("100.00"), today.toDate(), "Rent",
            recurringTemplateId = 1,
        )
        val split = splitForecastBills(listOf(payment), listOf(bill), today, today.plusMonths(1))
        assertEquals(emptyList<Transaction>(), split.everyday)
        assertEquals(BigDecimal("100"), split.scheduled)
    }

    @Test
    fun pendingAndScheduledOccurrenceCountOnceAndExtraPurchaseStaysEveryday() {
        val day = LocalDate.of(2026, 12, 15)
        val bill = RecurringTemplate(
            BigDecimal.TEN, "Pass", 15, id = 1, nextPaymentDate = day.toDate(),
        )
        val payment = Transaction(
            TransactionType.SPENT, BigDecimal.TEN, day.toDate(), "Pass",
            recurringTemplateId = 1,
        )
        val purchase = Transaction(TransactionType.SPENT, BigDecimal.TEN, day.toDate(), "Pass")
        val open = splitForecastBills(emptyList(), listOf(bill), day, day, listOf(payment))
        assertEquals(0, BigDecimal.TEN.compareTo(open.scheduled))
        val paid = splitForecastBills(listOf(payment), listOf(bill), day, day, listOf(payment))
        assertEquals(emptyList<Transaction>(), paid.everyday)
        assertEquals(0, paid.scheduled.signum())
        val withPurchase = splitForecastBills(
            listOf(payment, purchase), listOf(bill), day, day, listOf(payment),
        )
        assertEquals(listOf(purchase), withPurchase.everyday)
        assertEquals(0, withPurchase.scheduled.signum())
    }

    @Test
    fun recurringProvenanceSurvivesEditedAmountAndCommentButStaleLinkIsNotEveryday() {
        val today = LocalDate.of(2026, 8, 10)
        val bill = RecurringTemplate(
            BigDecimal("100"), "Rent", 10, id = 1, nextPaymentDate = today.toDate(),
        )
        val editedCharge = Transaction(
            TransactionType.SPENT, BigDecimal("105.00"), today.toDate(), "Rent adjusted",
            recurringTemplateId = 1,
        )
        val split = splitForecastBills(
            listOf(editedCharge), listOf(bill), today, today.plusMonths(1),
        )
        assertEquals(emptyList<Transaction>(), split.everyday)
        assertEquals(0, BigDecimal("100").compareTo(split.scheduled))

        val orphanCharge = Transaction(
            TransactionType.SPENT, BigDecimal("105.00"), today.toDate(), "Rent adjusted",
            recurringTemplateId = 99,
        )
        val orphan = splitForecastBills(listOf(orphanCharge), emptyList(), today, today)
        assertEquals(emptyList<Transaction>(), orphan.everyday)
        assertEquals(0, orphan.scheduled.signum())
    }

    @Test
    fun pendingProvenanceKeepsUnconfirmedChargeScheduled() {
        val day = LocalDate.of(2026, 12, 15)
        val pendingCharge = Transaction(
            TransactionType.SPENT, BigDecimal("12.50"), day.toDate(), "Gym",
            recurringTemplateId = 7,
        )
        val split = splitForecastBills(emptyList(), emptyList(), day, day, listOf(pendingCharge))
        assertEquals(0, BigDecimal("12.50").compareTo(split.scheduled))
        assertEquals(emptyList<Transaction>(), split.everyday)
    }

    @Test
    fun weekdayForecastCountsQuietDaysAndShrinksSparseHistoryTowardCurrentPace() {
        val monday = LocalDate.of(2026, 12, 7)
        val observed = (0L..6L).associate { day ->
            monday.plusDays(day) to if (day == 0L) BigDecimal("70") else BigDecimal.ZERO
        }
        val days = predictDays(observed, BigDecimal.TEN, monday.plusDays(7), monday.plusDays(8))
        assertEquals(listOf(BigDecimal("30.00"), BigDecimal("6.67")), days.values.toList())
        assertEquals(BigDecimal("10.00"), predictDays(emptyMap(), BigDecimal.TEN, monday, monday)[monday])
        assertEquals(emptyMap<LocalDate, BigDecimal>(), predictDays(observed, BigDecimal.TEN, monday.plusDays(1), monday))
    }

    @Test
    fun categoryEstimatesAllocateOnlyFutureSpendAndPreserveCents() {
        val amounts = allocateForecast(BigDecimal("10.01"), linkedMapOf(
            "A" to BigDecimal.ONE, "B" to BigDecimal.ONE, "C" to BigDecimal.ONE,
            "unused" to BigDecimal.ZERO,
        ))
        assertEquals(BigDecimal("10.01"), amounts.values.reduce(BigDecimal::add))
        assertEquals(BigDecimal("3.34"), amounts["A"])
        assertEquals(BigDecimal("3.33"), amounts["C"])
        assertNull(amounts["unused"])
        assertEquals(emptyMap<String, BigDecimal>(), allocateForecast(BigDecimal.ZERO, amounts))
    }

    private val startDate = LocalDate.of(2026, 8, 1).toDate()
    private val finishDate = LocalDate.of(2026, 8, 31).toDate()

    @Test
    fun projectsEndOfPeriodSpend() {
        val today = LocalDate.of(2026, 8, 10).toDate()

        val forecast = forecastEndOfPeriodSpend(
            budget = BigDecimal("2000"),
            spent = BigDecimal("600"),
            startDate = startDate,
            finishDate = finishDate,
            today = today,
        )

        assertNotNull(forecast)
        assertEquals(BigDecimal("1860.00"), forecast!!.projectedTotal)
        assertEquals(BigDecimal("93.0"), forecast.projectedPercent)
    }

    @Test
    fun projectsOverspending() {
        val today = LocalDate.of(2026, 8, 6).toDate()

        val forecast = forecastEndOfPeriodSpend(
            budget = BigDecimal("1000"),
            spent = BigDecimal("800"),
            startDate = startDate,
            finishDate = finishDate,
            today = today,
        )

        assertNotNull(forecast)
        assertEquals(BigDecimal("413.3"), forecast!!.projectedPercent)
        assertEquals(BigDecimal("4133.33"), forecast.projectedTotal)
    }

    @Test
    fun noBudgetYieldsNull() {
        val today = LocalDate.of(2026, 8, 10).toDate()

        assertNull(
            forecastEndOfPeriodSpend(
                budget = BigDecimal.ZERO,
                spent = BigDecimal("600"),
                startDate = startDate,
                finishDate = finishDate,
                today = today,
            )
        )
    }

    @Test
    fun noSpentYieldsNull() {
        val today = LocalDate.of(2026, 8, 10).toDate()

        assertNull(
            forecastEndOfPeriodSpend(
                budget = BigDecimal("2000"),
                spent = BigDecimal.ZERO,
                startDate = startDate,
                finishDate = finishDate,
                today = today,
            )
        )
    }

    @Test
    fun beforePeriodStartYieldsNull() {
        val today = LocalDate.of(2026, 7, 30).toDate()

        assertNull(
            forecastEndOfPeriodSpend(
                budget = BigDecimal("2000"),
                spent = BigDecimal("600"),
                startDate = startDate,
                finishDate = finishDate,
                today = today,
            )
        )
    }

    @Test
    fun pastFinishClampsToPeriodEnd() {
        val today = LocalDate.of(2026, 9, 15).toDate()

        val forecast = forecastEndOfPeriodSpend(
            budget = BigDecimal("2000"),
            spent = BigDecimal("620"),
            startDate = startDate,
            finishDate = finishDate,
            today = today,
        )

        assertNotNull(forecast)
        // 620 over the full 31 days
        assertEquals(BigDecimal("620.00"), forecast!!.projectedTotal)
    }
}
