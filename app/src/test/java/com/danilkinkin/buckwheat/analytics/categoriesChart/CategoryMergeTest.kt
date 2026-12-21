package com.danilkinkin.buckwheat.analytics.categoriesChart

import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryMergeTest {
    private fun labelOf(key: CategoryKey): String = when (key) {
        is CategoryKey.BuiltIn -> key.category.name.lowercase().replaceFirstChar { it.uppercase() }
        is CategoryKey.Custom -> key.name
    }

    @Test
    fun `categories with the same visible label are merged and amounts summed`() {
        val builtIn = CategoryKey.BuiltIn(SpendCategory.FOOD)
        val custom = CategoryKey.Custom("Food")

        val merged = mergeCategoryAmounts(
            totals = listOf(builtIn to BigDecimal("100"), custom to BigDecimal("50")),
            labelOf = ::labelOf,
        )

        assertEquals(1, merged.size)
        assertEquals(builtIn, merged.first().key)
        assertEquals("Food", merged.first().label)
        assertEquals(BigDecimal("150"), merged.first().amount)
    }

    @Test
    fun `distinct categories stay separate and sorted by amount`() {
        val food = CategoryKey.BuiltIn(SpendCategory.FOOD)
        val transport = CategoryKey.BuiltIn(SpendCategory.TRANSPORT)
        val custom = CategoryKey.Custom("Plants")

        val merged = mergeCategoryAmounts(
            totals = listOf(
                food to BigDecimal("10"),
                transport to BigDecimal("30"),
                custom to BigDecimal("20"),
            ),
            labelOf = ::labelOf,
        )

        assertEquals(listOf("Transport", "Plants", "Food"), merged.map { it.label })
    }

    @Test
    fun `blank labels are dropped`() {
        val merged = mergeCategoryAmounts(
            totals = listOf(
                CategoryKey.Custom("") to BigDecimal("10"),
                CategoryKey.BuiltIn(SpendCategory.FOOD) to BigDecimal("5"),
            ),
            labelOf = ::labelOf,
        )

        assertEquals(listOf("Food"), merged.map { it.label })
    }

    @Test
    fun `merging preserves the total amount`() {
        val totals = listOf(
            CategoryKey.BuiltIn(SpendCategory.FOOD) to BigDecimal("10"),
            CategoryKey.Custom("food") to BigDecimal("20"),
            CategoryKey.BuiltIn(SpendCategory.TRANSPORT) to BigDecimal("30"),
        )

        val mergedTotal = mergeCategoryAmounts(totals, ::labelOf)
            .fold(BigDecimal.ZERO) { acc, row -> acc + row.amount }

        assertEquals(BigDecimal("60"), mergedTotal)
    }
}
