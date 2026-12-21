package com.danilkinkin.buckwheat.analytics.categoriesChart

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.math.BigDecimal
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TagGroupingTest {
    private fun spend(comment: String, value: String): Transaction =
        Transaction(
            type = TransactionType.SPENT,
            value = BigDecimal(value),
            date = Date(),
            comment = comment,
        )

    private fun total(usages: List<TagUsage>): BigDecimal =
        usages.fold(BigDecimal.ZERO) { acc, usage -> acc + usage.amount }

    @Test
    fun `tags that differ only by case or whitespace are merged`() {
        val tags = groupTagUsages(
            spends = listOf(spend("Food", "10"), spend(" food ", "20"), spend("FOOD", "5")),
            withoutTagLabel = "Without tag",
            restLabel = "Rest",
            maxDisplay = 10,
        )

        assertEquals(1, tags.size)
        assertEquals("Food", tags.first().name)
        assertEquals(BigDecimal("35"), tags.first().amount)
    }

    @Test
    fun `distinct tags stay separate and sorted by amount`() {
        val tags = groupTagUsages(
            spends = listOf(spend("Food", "10"), spend("Transport", "30"), spend("Bills", "20")),
            withoutTagLabel = "Without tag",
            restLabel = "Rest",
            maxDisplay = 10,
        )

        assertEquals(listOf("Transport", "Bills", "Food"), tags.map { it.name })
    }

    @Test
    fun `blank comments go to the neutral untagged bucket`() {
        val tags = groupTagUsages(
            spends = listOf(spend("", "10"), spend("   ", "5")),
            withoutTagLabel = "Without tag",
            restLabel = "Rest",
            maxDisplay = 10,
        )

        assertEquals(1, tags.size)
        assertEquals("Without tag", tags.first().name)
        assertEquals(BigDecimal("15"), tags.first().amount)
        assertTrue(tags.first().isSpecial)
    }

    @Test
    fun `overflowing tail is folded into one rest row without losing the total`() {
        val spends = listOf(
            spend("A", "50"),
            spend("B", "40"),
            spend("C", "30"),
            spend("D", "20"),
        )

        val tags = groupTagUsages(
            spends = spends,
            withoutTagLabel = "Without tag",
            restLabel = "Rest",
            maxDisplay = 2,
        )

        assertEquals(listOf("A", "B", "Rest"), tags.map { it.name })
        assertEquals(BigDecimal("50"), tags.first { it.name == "Rest" }.amount)
        assertEquals(
            spends.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value },
            total(tags),
        )
    }

    @Test
    fun `no rest row when the tags fit`() {
        val tags = groupTagUsages(
            spends = listOf(spend("A", "50"), spend("B", "40")),
            withoutTagLabel = "Without tag",
            restLabel = "Rest",
            maxDisplay = 2,
        )

        assertEquals(listOf("A", "B"), tags.map { it.name })
    }

    @Test
    fun `untagged bucket is moved to the end before the overflow fold`() {
        val tags = groupTagUsages(
            spends = listOf(
                spend("A", "50"),
                spend("B", "40"),
                spend("C", "30"),
                spend("", "20"),
            ),
            withoutTagLabel = "Without tag",
            restLabel = "Rest",
            maxDisplay = 2,
        )

        assertEquals(listOf("A", "B", "Rest"), tags.map { it.name })
        // Rest = C + untagged, never counted twice.
        assertEquals(BigDecimal("50"), tags.last().amount)
        assertEquals(BigDecimal("140"), total(tags))
    }
}
