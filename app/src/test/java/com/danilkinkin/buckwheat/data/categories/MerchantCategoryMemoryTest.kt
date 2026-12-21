package com.danilkinkin.buckwheat.data.categories

import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.MerchantRuleSource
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
        // A persisted category in these tests is the user's unless a test says otherwise.
        source: CategorySource? = if (category != null) CategorySource.USER else null,
    ): Transaction = Transaction(
        type = TransactionType.SPENT,
        value = BigDecimal(amount),
        date = Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant()),
        comment = comment,
        category = category,
        categorySource = source,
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
    fun nonUserCategoriesAreNeverLearned() {
        val history = listOf(
            tx(day.minusDays(3), "10", "Starbucks", category = "FOOD", source = CategorySource.AI),
            tx(day.minusDays(2), "11", "Starbucks", category = "OTHER", source = CategorySource.OFFLINE),
            tx(day.minusDays(1), "12", "Starbucks", category = "BILLS", source = CategorySource.LEARNED),
            tx(day, "13", "Starbucks", category = "TRAVEL", source = CategorySource.RULE),
            tx(day, "14", "Starbucks", category = "HEALTH", source = null),
        )

        assertTrue(MerchantCategoryMemory.learn(history).isEmpty())
    }

    @Test
    fun userCategoriesStillLearnAndOutrankNonUserRows() {
        val history = listOf(
            tx(day.minusDays(3), "10", "Starbucks", category = "FOOD", source = CategorySource.AI),
            tx(day.minusDays(2), "11", "Starbucks", category = "FOOD", source = CategorySource.AI),
            tx(day.minusDays(1), "12", "Starbucks", category = "OTHER", source = CategorySource.USER),
        )

        val learned = MerchantCategoryMemory.learn(history)

        // Only the single user row counts, so its category wins despite the AI majority.
        assertEquals("OTHER", MerchantCategoryMemory.categoryFor("Starbucks", learned))
    }

    @Test
    fun lockedMerchantRuleBeatsLearnedMajority() {
        val learned = mapOf("starbucks" to "OTHER")
        val rules = listOf(
            MerchantRuleCandidate("starbucks", "FOOD", lockedByUser = true, source = MerchantRuleSource.USER),
        )

        assertEquals("FOOD", MerchantCategoryMemory.categoryFor("Starbucks", learned, rules))
    }

    @Test
    fun learnedMajorityStillAppliesWithoutARule() {
        val learned = mapOf("starbucks" to "OTHER")

        assertEquals(
            "OTHER",
            MerchantCategoryMemory.categoryFor("Starbucks", learned, emptyList()),
        )
    }

    // ---- one-time learn-from-history drafts ----

    @Test
    fun learningDraftsComeFromUserHistory() {
        val history = listOf(
            tx(day.minusDays(2), "10", "Starbucks", category = "FOOD"),
            tx(day.minusDays(1), "12", "STARBUCKS", category = "FOOD"),
            tx(day, "20", "Taxi Co", category = "TRANSPORT", source = CategorySource.AI),
        )

        val drafts = MerchantCategoryMemory.learningDrafts(history)

        assertEquals(listOf("starbucks"), drafts.map { it.pattern })
        assertEquals("FOOD", drafts.single().category)
        assertEquals(2, drafts.single().sourceRows)
        assertEquals("Starbucks", drafts.single().sampleComment)
    }

    @Test
    fun learningDraftsSkipLockedMerchantRules() {
        val history = listOf(tx(day, "10", "Starbucks", category = "FOOD"))
        val locked = listOf(
            MerchantRuleCandidate("starbucks", "OTHER", lockedByUser = true, source = MerchantRuleSource.USER),
        )

        assertTrue(MerchantCategoryMemory.learningDrafts(history, locked).isEmpty())
    }

    @Test
    fun learningDraftsMayRefineUnlockedMerchantRules() {
        val history = listOf(tx(day, "10", "Starbucks", category = "FOOD"))
        val unlocked = listOf(
            MerchantRuleCandidate("starbucks", "OTHER", lockedByUser = false, source = MerchantRuleSource.AI),
        )

        assertEquals(
            "FOOD",
            MerchantCategoryMemory.learningDrafts(history, unlocked).single().category,
        )
    }

    @Test
    fun learningDraftsIgnoreMerchantsThatNormalizeToBlank() {
        val history = listOf(tx(day, "10", "  !! ", category = "FOOD"))

        assertTrue(MerchantCategoryMemory.learningDrafts(history).isEmpty())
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
