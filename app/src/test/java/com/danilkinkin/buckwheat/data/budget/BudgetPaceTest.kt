package com.danilkinkin.buckwheat.data.budget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class BudgetPaceTest {

    // ── daysLeftInclusive ───────────────────────────────────────────────────────────

    @Test
    fun `days left counts the finish day and is DST-safe`() {
        // 2026-03-08 is the US spring-forward day and 2026-03-29 the EU one; pure
        // calendar math must return the same count on both sides of either.
        assertEquals(3L, daysLeftInclusive(LocalDate.of(2026, 3, 7), LocalDate.of(2026, 3, 9)))
        assertEquals(3L, daysLeftInclusive(LocalDate.of(2026, 3, 28), LocalDate.of(2026, 3, 30)))
        // 2026-11-01 is the US fall-back day.
        assertEquals(3L, daysLeftInclusive(LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 2)))
    }

    @Test
    fun `days left counts leap days`() {
        assertEquals(5L, daysLeftInclusive(LocalDate.of(2028, 2, 27), LocalDate.of(2028, 3, 2)))
    }

    @Test
    fun `last day is one day left`() {
        assertEquals(1L, daysLeftInclusive(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun `days left is not positive after the period`() {
        assertEquals(0L, daysLeftInclusive(LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 20)))
        assertEquals(-1L, daysLeftInclusive(LocalDate.of(2026, 12, 22), LocalDate.of(2026, 12, 20)))
    }

    // ── recommendedDailySpend ──────────────────────────────────────────────────────

    @Test
    fun `recommended daily splits the remainder`() {
        assertEquals(BigDecimal("33.33"), recommendedDailySpend(BigDecimal("100"), 3))
        assertEquals(BigDecimal("14.29"), recommendedDailySpend(BigDecimal("100"), 7))
        assertEquals(BigDecimal("100.00"), recommendedDailySpend(BigDecimal("100"), 1))
        assertEquals(BigDecimal("50.00"), recommendedDailySpend(BigDecimal("100"), 2))
    }

    @Test
    fun `recommended daily is zero when nothing is left`() {
        assertEquals(BigDecimal("0.00"), recommendedDailySpend(BigDecimal.ZERO, 5))
        assertEquals(BigDecimal("0.00"), recommendedDailySpend(BigDecimal("-10"), 5))
    }

    @Test
    fun `recommended daily is zero when the period is over`() {
        assertEquals(BigDecimal("0.00"), recommendedDailySpend(BigDecimal("100"), 0))
        assertEquals(BigDecimal("0.00"), recommendedDailySpend(BigDecimal("100"), -2))
    }

    // ── budgetLevel ────────────────────────────────────────────────────────────────

    @Test
    fun `level boundaries are 80 and over 100`() {
        assertEquals(BudgetLevel.OK, budgetLevel(BigDecimal("0")))
        assertEquals(BudgetLevel.OK, budgetLevel(BigDecimal("0.7999")))
        assertEquals(BudgetLevel.WARNING, budgetLevel(BigDecimal("0.8")))
        assertEquals(BudgetLevel.WARNING, budgetLevel(BigDecimal("0.9999")))
        // Exactly at the budget is the warning zone, over only past it.
        assertEquals(BudgetLevel.WARNING, budgetLevel(BigDecimal("1")))
        assertEquals(BudgetLevel.OVER, budgetLevel(BigDecimal("1.0001")))
        assertEquals(BudgetLevel.OVER, budgetLevel(BigDecimal("2.5")))
    }

    @Test
    fun `exact level compares without a rounded division`() {
        assertEquals(BudgetLevel.OK, budgetLevel(BigDecimal("799.99"), BigDecimal("1000")))
        assertEquals(BudgetLevel.WARNING, budgetLevel(BigDecimal("800"), BigDecimal("1000")))
        assertEquals(BudgetLevel.WARNING, budgetLevel(BigDecimal("1000"), BigDecimal("1000")))
        assertEquals(BudgetLevel.OVER, budgetLevel(BigDecimal("1000.01"), BigDecimal("1000")))
        assertEquals(BudgetLevel.OK, budgetLevel(BigDecimal("100"), BigDecimal.ZERO))
    }

    // ── alert ids ─────────────────────────────────────────────────────────────────

    @Test
    fun `only newly reached ids are marked`() {
        assertEquals(emptySet<Int>(), alertIdsToMark(BudgetLevel.OK, BudgetLevel.OK))
        assertEquals(setOf(80), alertIdsToMark(BudgetLevel.OK, BudgetLevel.WARNING))
        assertEquals(setOf(100), alertIdsToMark(BudgetLevel.WARNING, BudgetLevel.OVER))
        assertEquals(emptySet<Int>(), alertIdsToMark(BudgetLevel.WARNING, BudgetLevel.WARNING))
        assertEquals(emptySet<Int>(), alertIdsToMark(BudgetLevel.OVER, BudgetLevel.OVER))
        // A downgrade marks nothing; the ledger is resynced separately.
        assertEquals(emptySet<Int>(), alertIdsToMark(BudgetLevel.OVER, BudgetLevel.WARNING))
    }

    @Test
    fun `a jump straight past 100 marks both ids`() {
        // Both are recorded, but the caller notifies only the highest (100).
        assertEquals(setOf(80, 100), alertIdsToMark(BudgetLevel.OK, BudgetLevel.OVER))
    }

    @Test
    fun `level from stored alert ids`() {
        assertEquals(BudgetLevel.OK, budgetLevelForAlertIds(emptySet()))
        assertEquals(BudgetLevel.WARNING, budgetLevelForAlertIds(setOf(80)))
        assertEquals(BudgetLevel.OVER, budgetLevelForAlertIds(setOf(100)))
        assertEquals(BudgetLevel.OVER, budgetLevelForAlertIds(setOf(80, 100)))
    }

    // ── ledger pruning ────────────────────────────────────────────────────────────

    @Test
    fun `prune keeps only the current period`() {
        val ledger = mapOf(80 to 20_000L, 100 to 19_990L)
        assertEquals(mapOf(80 to 20_000L), pruneBudgetAlertNotified(ledger, 20_000L))
        assertEquals(emptyMap<Int, Long>(), pruneBudgetAlertNotified(ledger, 20_100L))
    }

    // ── currency pause ────────────────────────────────────────────────────────────

    @Test
    fun `budget pauses only on an explicit currency mismatch`() {
        // Legacy installs have no saved budget currency and are never paused.
        assertFalse(isBudgetPaused(null, "INR"))
        assertFalse(isBudgetPaused("", "INR"))
        assertFalse(isBudgetPaused("INR", "INR"))
        assertTrue(isBudgetPaused("EUR", "INR"))
        assertTrue(isBudgetPaused("EUR", null))
    }
}
