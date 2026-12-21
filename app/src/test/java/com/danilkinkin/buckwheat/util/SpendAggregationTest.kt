package com.danilkinkin.buckwheat.util

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

class SpendAggregationTest {
    @Test
    fun `label identity ignores case and surrounding whitespace`() {
        assertEquals("food", normalizeAggregateLabel("  Food "))
        assertEquals("transport", normalizeAggregateLabel("TRANSPORT"))
    }

    @Test
    fun `equal labels are merged into one row and amounts summed`() {
        val merged = mergeNamedAmounts(
            listOf(
                NamedAmount("Food", BigDecimal("100")),
                NamedAmount("food ", BigDecimal("50")),
                NamedAmount("FOOD", BigDecimal("25")),
            ),
        )

        assertEquals(1, merged.size)
        assertEquals("Food", merged.first().name)
        assertEquals(BigDecimal("175"), merged.first().amount)
    }

    @Test
    fun `distinct labels stay separate and are sorted by amount`() {
        val merged = mergeNamedAmounts(
            listOf(
                NamedAmount("Food", BigDecimal("100")),
                NamedAmount("Transport", BigDecimal("300")),
                NamedAmount("Bills", BigDecimal("200")),
            ),
        )

        assertEquals(
            listOf("Transport", "Bills", "Food"),
            merged.map { it.name },
        )
    }

    @Test
    fun `blank labels are dropped`() {
        val merged = mergeNamedAmounts(
            listOf(
                NamedAmount("", BigDecimal("100")),
                NamedAmount("   ", BigDecimal("50")),
                NamedAmount("Food", BigDecimal("25")),
            ),
        )

        assertEquals(listOf(NamedAmount("Food", BigDecimal("25"))), merged)
    }

    @Test
    fun `merging never loses or double counts the total`() {
        val items = listOf(
            NamedAmount("Food", BigDecimal("10")),
            NamedAmount("food", BigDecimal("20")),
            NamedAmount("Transport", BigDecimal("30")),
        )

        val total = mergeNamedAmounts(items).fold(BigDecimal.ZERO) { acc, item -> acc + item.amount }

        assertEquals(items.fold(BigDecimal.ZERO) { acc, item -> acc + item.amount }, total)
    }
}
