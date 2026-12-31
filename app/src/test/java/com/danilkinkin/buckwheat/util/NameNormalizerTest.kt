package com.danilkinkin.buckwheat.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NameNormalizerTest {
    @Test
    fun titleCaseCapitalizesEachWord() {
        assertEquals("Milk", NameNormalizer.titleCaseName("  milk  "))
        assertEquals("Milk Product", NameNormalizer.titleCaseName("milk   product"))
        assertEquals("Milk Bus-Ticket", NameNormalizer.titleCaseName("milk bus-ticket"))
        assertEquals("Milk 2l", NameNormalizer.titleCaseName("milk 2L"))
        assertEquals("Mycategory", NameNormalizer.titleCaseName("MyCategory"))
        assertEquals("Milk", NameNormalizer.titleCaseName("mILk"))
    }

    @Test
    fun canonicalizeReusesExistingSpelling() {
        val existing = listOf("Milk", "Bus Ticket")
        assertEquals("Milk", NameNormalizer.canonicalizeName("milk", existing))
        assertEquals("Milk", NameNormalizer.canonicalizeName("  MILK ", existing))
        assertEquals("Coffee", NameNormalizer.canonicalizeName("coffee", existing))
    }

    @Test
    fun canonicalizeCategoryUsesBuiltinAndPreservesCustom() {
        val existing = listOf("MyCategory")
        assertEquals("FOOD", NameNormalizer.canonicalizeCategory("food", existing))
        assertEquals("MyCategory", NameNormalizer.canonicalizeCategory("mycategory", existing))
        assertEquals("New Category", NameNormalizer.canonicalizeCategory("new category", existing))
    }

    @Test
    fun canonicalizeCommentKeepsNotePart() {
        val existing = listOf("Milk")
        assertEquals("Milk", NameNormalizer.canonicalizeComment("milk", existing))
        assertEquals("Milk - 2L", NameNormalizer.canonicalizeComment("milk - 2L", existing))
        assertEquals("Milk - keep  exact  spacing", NameNormalizer.canonicalizeComment("milk - keep  exact  spacing", existing))
        assertEquals("Coffee - Oat Milk", NameNormalizer.canonicalizeComment("coffee - Oat Milk", existing))
    }

    @Test
    fun explicitNoteAndDisabledSplittingTreatWholeCommentAsTag() {
        assertEquals("Milk - Oat", NameNormalizer.canonicalizeComment("milk - oat", emptyList(), note = ""))
        assertEquals("Milk - Oat", NameNormalizer.canonicalizeComment("milk - oat", emptyList(), splitNotes = false))
        assertEquals("Milk - keep  CASE ", NameNormalizer.canonicalizeComment("milk - keep  CASE ", emptyList()))
        val replacements = mapOf("milk" to "Milk")
        assertEquals("Milk - keep  CASE ", NameNormalizer.replaceStoredTag("milk - keep  CASE ", null, true, replacements))
        assertEquals("milk - oat", NameNormalizer.replaceStoredTag("milk - oat", "", true, replacements))
        assertEquals("milk - oat", NameNormalizer.replaceStoredTag("milk - oat", null, false, replacements))
    }

    @Test
    fun exactDuplicatesAreGroupedAndSuggestedTitleCase() {
        val groups = buildNormalizationGroups(
            listOf(
                NameUsage("milk", 3),
                NameUsage("Milk", 2),
                NameUsage("MILK", 1),
                NameUsage("Other", 5),
            )
        )
        assertEquals(1, groups.size)
        val group = groups.single()
        assertTrue(group.exactCaseOnly)
        assertEquals("Milk", group.suggested)
        assertEquals(listOf("milk", "Milk", "MILK"), group.variants.map { it.name })
    }

    @Test
    fun fuzzyNeighborsAboveThresholdOnly() {
        assertTrue(NameNormalizer.isNearDuplicate("Transport", "Transports"))
        assertTrue(NameNormalizer.similarity("Transport", "Transports") >= 0.80)
        assertFalse(NameNormalizer.isNearDuplicate("Milk", "Bread"))
        assertFalse(NameNormalizer.isNearDuplicate("Groceries", "Grocery"))
        val groups = buildNormalizationGroups(
            listOf(
                NameUsage("Transport", 4),
                NameUsage("Transports", 2),
                NameUsage("Bread", 9),
            )
        )
        assertEquals(1, groups.size)
        assertFalse(groups.single().exactCaseOnly)
        assertEquals(listOf("Transport", "Transports"), groups.single().variants.map { it.name })
    }

    @Test
    fun groupingKeepsWhitespaceVariantsAndAvoidsFuzzyChains() {
        val spaces = buildNormalizationGroups(listOf(NameUsage("Milk"), NameUsage(" Milk ")))
        assertEquals(setOf("Milk", " Milk "), spaces.single().variants.map { it.name }.toSet())
        val chain = buildNormalizationGroups(listOf(NameUsage("abcde"), NameUsage("abcdf"), NameUsage("abcff")))
        assertTrue(chain.all { it.similarity >= NameNormalizer.FUZZY_THRESHOLD })
    }

    @Test
    fun reviewsSingleLegacyNamesWithoutRepeatedlySuggestingBuiltinChanges() {
        assertEquals("Milk", buildNormalizationGroups(listOf(NameUsage("milk"))).single().suggested)
        assertTrue(buildNormalizationGroups(listOf(NameUsage("FOOD")), categories = true).isEmpty())
        assertEquals("FOOD", buildNormalizationGroups(listOf(NameUsage("food")), categories = true).single().suggested)
    }
}
