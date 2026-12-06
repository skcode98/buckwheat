package com.danilkinkin.buckwheat.data.categories

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

class MerchantCategoryMemoryTest {

    private fun tx(
        day: LocalDate,
        amount: String,
        comment: String,
        category: String? = null,
    ): Transaction = Transaction(
        type = TransactionType.SPENT,
        value = BigDecimal(amount),
        date = Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant()),
        comment = comment,
        category = category,
    )

    private val day: LocalDate = LocalDate.of(2026, 8, 9)

    @Test
    fun normalizeStripsPunctuationAndCase() {
        assertEquals("starbucks coffee", MerchantCategoryMemory.normalizeMerchant("  STARBUCKS--Coffee!! "))
        assertEquals("cafe 42", MerchantCategoryMemory.normalizeMerchant("Cafe #42"))
    }

    @Test
    fun learnPicksMostFrequentPersistedCategory() {
        val history = listOf(
            tx(day.minusDays(3), "10", "Starbucks", category = "FOOD"),
            tx(day.minusDays(2), "12", "STARBUCKS", category = "FOOD"),
            tx(day.minusDays(1), "9", "starbucks", category = "OTHER"),
            tx(day, "20", "Taxi Co", category = "TRANSPORT"),
        )
        val learned = MerchantCategoryMemory.learn(history)
        assertEquals("FOOD", MerchantCategoryMemory.categoryFor("Starbucks!!", learned))
        assertEquals("TRANSPORT", MerchantCategoryMemory.categoryFor("taxi co", learned))
        assertEquals(null, MerchantCategoryMemory.categoryFor("unknown place", learned))
    }

    @Test
    fun learnTieBreaksToMostRecent() {
        val history = listOf(
            tx(day.minusDays(5), "10", "Mart", category = "FOOD"),
            tx(day.minusDays(1), "10", "Mart", category = "SHOPPING"),
        )
        val learned = MerchantCategoryMemory.learn(history)
        assertEquals("SHOPPING", MerchantCategoryMemory.categoryFor("mart", learned))
    }

    @Test
    fun uncategorizedHistoryIsNotLearned() {
        val history = listOf(tx(day, "10", "Mart"))
        assertTrue(MerchantCategoryMemory.learn(history).isEmpty())
    }

    @Test
    fun duplicateNeedsSameTypeDayAmountAndMerchant() {
        val existing = listOf(tx(day, "250.00", "Groceries Store"))
        assertTrue(MerchantCategoryMemory.isDuplicate(tx(day, "250", "groceries store"), existing))
        assertFalse(MerchantCategoryMemory.isDuplicate(tx(day, "251", "Groceries Store"), existing))
        assertFalse(MerchantCategoryMemory.isDuplicate(tx(day.plusDays(1), "250", "Groceries Store"), existing))
        assertFalse(MerchantCategoryMemory.isDuplicate(tx(day, "250", "Other Shop"), existing))
    }
}
