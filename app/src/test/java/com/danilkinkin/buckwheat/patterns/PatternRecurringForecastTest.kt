package com.danilkinkin.buckwheat.patterns

import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class PatternRecurringForecastTest {

    private val today = LocalDate.of(2026, 12, 7)

    @Test
    fun annualTotalUsesTheMonthlyEquivalent() {
        val forecast = recurringTemplateForecasts(
            listOf(
                PatternRecurringTemplate(
                    amount = BigDecimal("1200"),
                    comment = "Insurance",
                    dayOfMonth = 10,
                    enabled = true,
                    cadence = RecurringCadence.Quarterly,
                    monthlyEquivalent = BigDecimal("399.78"),
                )
            ),
            today,
        ).single()

        assertEquals(0, BigDecimal("4797.36").compareTo(forecast.annualTotal))
    }

    @Test
    fun upcomingPaymentsFollowTheCadence() {
        val forecast = recurringTemplateForecasts(
            listOf(
                PatternRecurringTemplate(
                    amount = BigDecimal("100"),
                    comment = "Weekly",
                    dayOfMonth = 7,
                    enabled = true,
                    cadence = RecurringCadence.Weekly,
                    nextPaymentDate = today,
                )
            ),
            today,
        ).single()

        assertEquals(
            listOf(today, today.plusWeeks(1), today.plusWeeks(2)),
            forecast.upcomingPayments,
        )
    }

    @Test
    fun hiddenTemplatesAreIgnored() {
        assertTrue(
            recurringTemplateForecasts(
                listOf(
                    PatternRecurringTemplate(
                        amount = BigDecimal("10"),
                        comment = "Off",
                        dayOfMonth = 1,
                        enabled = false,
                    )
                ),
                today,
            ).isEmpty()
        )
    }
}
