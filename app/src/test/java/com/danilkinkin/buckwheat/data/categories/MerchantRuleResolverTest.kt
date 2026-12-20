package com.danilkinkin.buckwheat.data.categories

import com.danilkinkin.buckwheat.data.entities.CategoryKeywordKind
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.MerchantRuleSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MerchantRuleResolverTest {

    private fun merchant(
        pattern: String,
        category: String,
        locked: Boolean = false,
        source: MerchantRuleSource = if (locked) MerchantRuleSource.USER else MerchantRuleSource.AI,
    ) = MerchantRuleCandidate(pattern, category, locked, source)

    private fun keyword(
        category: String,
        keyword: String,
        kind: CategoryKeywordKind = CategoryKeywordKind.INCLUDE,
        position: Int = 0,
    ) = KeywordRuleCandidate(category, keyword, kind, position)

    @Test
    fun `merchant matching uses the shared normalizer`() {
        val rules = listOf(merchant("starbucks coffee", "FOOD"))

        assertEquals("FOOD", MerchantRuleResolver.resolve("  STARBUCKS--Coffee!! ", rules))
        assertNull(MerchantRuleResolver.resolve("other merchant", rules))
    }

    @Test
    fun `locked user rule beats an unlocked learned rule`() {
        val rules = listOf(
            merchant("starbucks", "OTHER", locked = false, source = MerchantRuleSource.AI),
            merchant("starbucks", "FOOD", locked = true, source = MerchantRuleSource.USER),
        )

        assertEquals("FOOD", MerchantRuleResolver.resolve("Starbucks", rules))
    }

    @Test
    fun `unlocked merchant rule beats keyword rules`() {
        val rules = listOf(merchant("starbucks coffee", "FOOD"))
        val keywords = listOf(keyword("SHOPPING", "coffee"))

        assertEquals("FOOD", MerchantRuleResolver.resolve("Starbucks coffee", rules, keywords))
    }

    @Test
    fun `keyword groups are ordered by position`() {
        val keywords = listOf(
            keyword("FOOD", "market", position = 5),
            keyword("SHOPPING", "market", position = 1),
        )

        assertEquals("SHOPPING", MerchantRuleResolver.resolve("market", emptyList(), keywords))
    }

    @Test
    fun `exclusion vetoes a category and lets the next group win`() {
        val keywords = listOf(
            keyword("FOOD", "market"),
            keyword("FOOD", "electronics", CategoryKeywordKind.EXCLUDE),
            keyword("SHOPPING", "market", position = 1),
        )

        assertEquals("SHOPPING", MerchantRuleResolver.resolve("market electronics", emptyList(), keywords))
        assertEquals("FOOD", MerchantRuleResolver.resolve("market vegetables", emptyList(), keywords))
    }

    @Test
    fun `word boundaries prevent substring matches`() {
        val keywords = listOf(keyword("FOOD", "eat"))

        assertNull(MerchantRuleResolver.resolve("great deal", emptyList(), keywords))
        assertEquals("FOOD", MerchantRuleResolver.resolve("eat lunch", emptyList(), keywords))
    }

    @Test
    fun `seed keywords survive a category rename`() {
        // "Dining" is the renamed owner of FOOD's seed keyword list.
        val seeds = listOf(SeedKeywordCategory("Dining", SpendCategory.FOOD.keywords))

        assertEquals("Dining", MerchantRuleResolver.resolve("pizza", emptyList(), emptyList(), seeds))
    }

    @Test
    fun `resolution keeps the provenance of the matching stage`() {
        val rules = listOf(merchant("starbucks", "FOOD"))
        val keywords = listOf(keyword("SHOPPING", "market"))
        val seeds = listOf(SeedKeywordCategory("Dining", SpendCategory.FOOD.keywords))

        assertEquals(
            CategoryResolution("FOOD", CategorySource.LEARNED),
            MerchantRuleResolver.resolveWithSource("Starbucks", rules, keywords, seeds),
        )
        assertEquals(
            CategoryResolution("SHOPPING", CategorySource.LEARNED),
            MerchantRuleResolver.resolveWithSource("market", emptyList(), keywords, seeds),
        )
        assertEquals(
            CategoryResolution("Dining", CategorySource.OFFLINE),
            MerchantRuleResolver.resolveWithSource("pizza", emptyList(), emptyList(), seeds),
        )
        assertNull(MerchantRuleResolver.resolveWithSource("nothing", emptyList(), emptyList(), seeds))
    }

    @Test
    fun `backfill predicate skips locked rows and fills null or auto rows`() {
        assertTrue(MerchantRuleResolver.shouldBackfill(category = null, categoryLocked = false))
        assertTrue(MerchantRuleResolver.shouldBackfill(category = "AI", categoryLocked = false))
        assertFalse(MerchantRuleResolver.shouldBackfill(category = "FOOD", categoryLocked = true))

        assertEquals(
            "FOOD",
            MerchantRuleResolver.backfillTarget(category = "AI", categoryLocked = false, ruleCategory = "FOOD"),
        )
        assertNull(
            MerchantRuleResolver.backfillTarget(category = "FOOD", categoryLocked = true, ruleCategory = "FOOD"),
        )
        assertNull(
            MerchantRuleResolver.backfillTarget(category = "FOOD", categoryLocked = false, ruleCategory = "FOOD"),
        )
    }

    @Test
    fun `user correction always produces a locked user rule`() {
        val rule = MerchantRuleResolver.userRuleFor("Starbucks", " FOOD ")

        assertEquals("starbucks", rule?.pattern)
        assertEquals("FOOD", rule?.category)
        assertTrue(rule?.lockedByUser == true)
        assertEquals(MerchantRuleSource.USER, rule?.source)
    }

    @Test
    fun `ai rule can never replace a locked user rule`() {
        val locked = MerchantRuleCandidate("starbucks", "FOOD", true, MerchantRuleSource.USER)

        assertNull(MerchantRuleResolver.aiRuleFor("Starbucks", "OTHER", locked))
    }

    @Test
    fun `ai rule refines an unlocked rule without locking it`() {
        val unlocked = MerchantRuleCandidate("starbucks", "OTHER", false, MerchantRuleSource.AI)

        val refined = MerchantRuleResolver.aiRuleFor("Starbucks", "FOOD", unlocked)

        assertEquals("FOOD", refined?.category)
        assertFalse(refined?.lockedByUser == true)
        assertEquals(MerchantRuleSource.AI, refined?.source)
    }

    @Test
    fun `blank merchant or category is never learned`() {
        assertNull(MerchantRuleResolver.userRuleFor("   ", "FOOD"))
        assertNull(MerchantRuleResolver.userRuleFor("Starbucks", "   "))
        assertNull(MerchantRuleResolver.userRuleFor("x", "FOOD"))
        assertNull(MerchantRuleResolver.aiRuleFor("", "FOOD"))
    }

    @Test
    fun `multiple keyword rules for one category are deduplicated`() {
        val keywords = listOf(
            keyword("FOOD", "pizza", position = 0),
            keyword("FOOD", "Pizza", position = 1),
        )

        val groups = MerchantRuleResolver.keywordGroups(keywords)

        assertEquals(1, groups.size)
        assertEquals(listOf("pizza"), groups.single().includes)
    }
}
