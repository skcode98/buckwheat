package com.danilkinkin.buckwheat.data.budget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class TargetPaceTest {
    private val start = LocalDate.of(2026, 1, 1)
    private val deadline = LocalDate.of(2026, 1, 10)

    @Test
    fun `goal pace projects required daily amount and status`() {
        val spec = TargetSpec(BigDecimal("1000"), start, deadline, PaceMode.ACCUMULATE)
        val result = TargetPace.calculate(spec, BigDecimal("600"), LocalDate.of(2026, 1, 6))
        assertEquals(BigDecimal("400"), result.remaining)
        assertEquals(5L, result.remainingDaysInclusive)
        assertEquals(BigDecimal("80.00"), result.requiredPerDay)
        assertEquals("60.00", result.progressPercent.toPlainString())
        assertEquals(PaceStatus.ON_TRACK, result.status)

        assertEquals(
            PaceStatus.AHEAD,
            TargetPace.calculate(spec, BigDecimal("700"), LocalDate.of(2026, 1, 6)).status,
        )
        assertEquals(
            PaceStatus.BEHIND,
            TargetPace.calculate(spec, BigDecimal("400"), LocalDate.of(2026, 1, 6)).status,
        )
    }

    @Test
    fun `goal completes and becomes overdue`() {
        val spec = TargetSpec(BigDecimal("100"), start, deadline, PaceMode.ACCUMULATE)
        assertEquals(
            PaceStatus.DONE,
            TargetPace.calculate(spec, BigDecimal("120"), LocalDate.of(2026, 1, 5)).status,
        )
        assertEquals(
            PaceStatus.OVERDUE,
            TargetPace.calculate(spec, BigDecimal("20"), LocalDate.of(2026, 1, 11)).status,
        )
        assertEquals(
            BigDecimal("0.00"),
            TargetPace.calculate(spec, BigDecimal("120"), LocalDate.of(2026, 1, 5)).requiredPerDay,
        )
    }

    @Test
    fun `budget ceiling marks overspend behind and exact spend done`() {
        val spec = TargetSpec(BigDecimal("1000"), start, deadline, PaceMode.SPEND_CEILING)
        assertEquals(
            PaceStatus.BEHIND,
            TargetPace.calculate(spec, BigDecimal("1001"), LocalDate.of(2026, 1, 5)).status,
        )
        assertEquals(
            PaceStatus.DONE,
            TargetPace.calculate(spec, BigDecimal("1000"), LocalDate.of(2026, 1, 5)).status,
        )
        val under = TargetPace.calculate(spec, BigDecimal("200"), LocalDate.of(2026, 1, 6))
        assertEquals(PaceStatus.AHEAD, under.status)
        assertEquals(BigDecimal("160.00"), under.requiredPerDay)
        assertEquals("0.00", TargetPace.calculate(spec, BigDecimal("1100"), LocalDate.of(2026, 1, 5)).requiredPerDay.toPlainString())
    }

    @Test
    fun `invalid targets and same-day deadlines are safe`() {
        assertEquals(
            PaceStatus.INSUFFICIENT_DATA,
            TargetPace.calculate(
                TargetSpec(BigDecimal.ZERO, start, deadline, PaceMode.ACCUMULATE),
                BigDecimal.TEN,
                start,
            ).status,
        )
        val sameDay = TargetSpec(BigDecimal("100"), start, start, PaceMode.ACCUMULATE)
        val result = TargetPace.calculate(sameDay, BigDecimal("50"), start)
        assertEquals(1L, result.remainingDaysInclusive)
        assertEquals(BigDecimal("50.00"), result.requiredPerDay)
        assertEquals(1L, result.totalDays)
    }

    @Test
    fun `leap month does not affect calendar day counting`() {
        val spec = TargetSpec(
            BigDecimal("2900"),
            LocalDate.of(2028, 2, 1),
            LocalDate.of(2028, 2, 29),
            PaceMode.ACCUMULATE,
        )
        val result = TargetPace.calculate(spec, BigDecimal.ZERO, LocalDate.of(2028, 2, 1))
        assertEquals(29L, result.totalDays)
        assertEquals(BigDecimal("100.00"), result.requiredPerDay)
    }
}
