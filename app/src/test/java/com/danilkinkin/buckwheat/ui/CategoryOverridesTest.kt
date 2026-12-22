package com.danilkinkin.buckwheat.ui

import com.danilkinkin.buckwheat.data.categories.SpendCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryOverridesTest {

    // Serialization / parsing ---------------------------------------------------------

    @Test
    fun emptyInputsParseToEmpty() {
        listOf(null, "", "   ", "not json", "[]", "{}", "{\"FOOD\":42}").forEach { raw ->
            assertTrue("raw=$raw", CategoryOverrides.parse(raw).isEmpty)
        }
    }

    @Test
    fun serializeEmptyIsEmptyString() {
        assertEquals("", CategoryOverrides.EMPTY.serialize())
        assertEquals("", CategoryOverrides.parse(null).serialize())
    }

    @Test
    fun roundTripKeepsColorAndEmoji() {
        val overrides = CategoryOverrides.EMPTY
            .withOverride("FOOD", CategoryOverride(colorIndex = 2, emoji = "🍕"))
            .withOverride("TRAVEL", CategoryOverride(colorIndex = 7))

        val parsed = CategoryOverrides.parse(overrides.serialize())

        assertEquals(overrides, parsed)
        assertEquals(CategoryOverride(colorIndex = 2, emoji = "🍕"), parsed["FOOD"])
        assertEquals(CategoryOverride(colorIndex = 7), parsed["TRAVEL"])
    }

    @Test
    fun serializationIsDeterministic() {
        val a = CategoryOverrides.EMPTY
            .withOverride("TRAVEL", CategoryOverride(colorIndex = 1))
            .withOverride("FOOD", CategoryOverride(emoji = "🍔"))
        val b = CategoryOverrides.EMPTY
            .withOverride("FOOD", CategoryOverride(emoji = "🍔"))
            .withOverride("TRAVEL", CategoryOverride(colorIndex = 1))
        assertEquals(a.serialize(), b.serialize())
    }

    @Test
    fun customNamesWithJsonSpecialCharactersRoundTrip() {
        val name = "Café: \"lunch\"; dinner\\set"
        val overrides = CategoryOverrides.EMPTY
            .withOverride(name, CategoryOverride(colorIndex = 4, emoji = "☕"))

        val parsed = CategoryOverrides.parse(overrides.serialize())

        assertEquals(CategoryOverride(colorIndex = 4, emoji = "☕"), parsed[name])
    }

    @Test
    fun invalidEntriesAreDroppedOnParse() {
        val raw = """
            {
              "FOOD": {"color": 99, "emoji": ""},
              "TRAVEL": {"color": -1},
              "HEALTH": {"color": "oops", "emoji": "   "},
              "BILLS": {"emoji": "🧾"},
              "SHOPPING": {"color": 3},
              "": {"color": 1}
            }
        """.trimIndent()

        val parsed = CategoryOverrides.parse(raw)

        assertNull(parsed["FOOD"])
        assertNull(parsed["TRAVEL"])
        assertNull(parsed["HEALTH"])
        assertNull(parsed[""])
        assertEquals(CategoryOverride(emoji = "🧾"), parsed["BILLS"])
        assertEquals(CategoryOverride(colorIndex = 3), parsed["SHOPPING"])
    }

    @Test
    fun outOfRangeColorIsRejectedWhenSet() {
        val overrides = CategoryOverrides.EMPTY
            .withOverride("FOOD", CategoryOverride(colorIndex = CATEGORY_OVERRIDE_COLOR_SLOTS))
        assertTrue(overrides.isEmpty)
    }

    // Resolution / precedence ----------------------------------------------------------

    @Test
    fun unsetCategoryKeepsAutomaticSlot() {
        val automatic = automaticCategoryColorIndex("FOOD")
        assertEquals(SpendCategory.FOOD.ordinal, automatic)
        assertEquals(automatic, CategoryOverrides.EMPTY.colorIndex("FOOD", automatic))
    }

    @Test
    fun automaticSlotsMatchTheLegacyAssignment() {
        SpendCategory.entries.forEach { category ->
            assertEquals(
                category.ordinal % CATEGORY_OVERRIDE_COLOR_SLOTS,
                automaticCategoryColorIndex(category.name),
            )
        }
        val custom = "Groceries"
        assertEquals(
            Math.floorMod(custom.hashCode(), CATEGORY_OVERRIDE_COLOR_SLOTS),
            automaticCategoryColorIndex(custom),
        )
        // Case-insensitive built-in lookup shares the enum slot; custom names stay verbatim.
        assertEquals(automaticCategoryColorIndex("food"), automaticCategoryColorIndex("FOOD"))
        assertEquals(automaticCategoryColorIndex("food "), automaticCategoryColorIndex("FOOD"))
    }

    @Test
    fun overrideWinsOverAutomaticSlot() {
        val overrides = CategoryOverrides.EMPTY
            .withOverride("FOOD", CategoryOverride(colorIndex = 5))
        assertEquals(5, overrides.colorIndex("FOOD", automatic = 6))
        assertEquals(6, overrides.colorIndex("TRAVEL", automatic = 6))
        // Other categories are untouched.
        assertEquals(automaticCategoryColorIndex("TRAVEL"), overrides.colorIndex("TRAVEL", automaticCategoryColorIndex("TRAVEL")))
    }

    @Test
    fun overrideWinsOverNeutralCatchAll() {
        val automatic = automaticCategoryColor("OTHER", darkTheme = false)
        assertEquals(CategoryPalette.neutralLight, automatic)
        val overridden = CategoryOverrides.EMPTY
            .withOverride("OTHER", CategoryOverride(colorIndex = 1))
        assertEquals(CategoryPalette.lightColors[1], overridden.colorFor("OTHER", darkTheme = false))
    }

    @Test
    fun colorForFallsBackToTheAutomaticPalette() {
        val overrides = CategoryOverrides.EMPTY
        assertEquals(
            CategoryPalette.lightColors[SpendCategory.FOOD.ordinal],
            overrides.colorFor("FOOD", darkTheme = false),
        )
        assertEquals(
            CategoryPalette.darkColors[SpendCategory.FOOD.ordinal],
            overrides.colorFor("FOOD", darkTheme = true),
        )
        assertEquals(CategoryPalette.neutralDark, overrides.colorFor("OTHER", darkTheme = true))
        assertEquals(
            CategoryPalette.lightColors[Math.floorMod("Groceries".hashCode(), CATEGORY_OVERRIDE_COLOR_SLOTS)],
            overrides.colorFor("Groceries", darkTheme = false),
        )
    }

    @Test
    fun highContrastOrderAppliesToOverriddenSlot() {
        val overrides = CategoryOverrides.EMPTY
            .withOverride("FOOD", CategoryOverride(colorIndex = 0))
        assertEquals(
            CategoryPalette.colors(darkTheme = false, highContrast = true)[0],
            overrides.colorFor("FOOD", darkTheme = false, highContrast = true),
        )
    }

    @Test
    fun emojiOverrideBeatsAutomaticEmoji() {
        val overrides = CategoryOverrides.EMPTY
            .withOverride("FOOD", CategoryOverride(emoji = "🍕"))
        assertEquals("🍕", overrides.categoryEmoji("FOOD"))
        assertEquals(SpendCategory.TRAVEL.emoji, overrides.categoryEmoji("TRAVEL", savedEmoji = null))
        assertEquals("🥨", overrides.categoryEmoji("Snacks", savedEmoji = "🥨"))
        // No saved emoji for an unknown custom category: generic fallback.
        assertEquals(SpendCategory.DEFAULT_EMOJI, overrides.categoryEmoji("Mystery"))
    }

    // Clearing -------------------------------------------------------------------------

    @Test
    fun clearingOneOverrideRestoresAutomaticLook() {
        val overrides = CategoryOverrides.EMPTY
            .withOverride("FOOD", CategoryOverride(colorIndex = 2, emoji = "🍕"))
            .withOverride("TRAVEL", CategoryOverride(colorIndex = 4))

        val cleared = overrides.without("FOOD")

        assertNull(cleared["FOOD"])
        assertEquals(automaticCategoryColorIndex("FOOD"), cleared.colorIndex("FOOD", automaticCategoryColorIndex("FOOD")))
        assertEquals(SpendCategory.FOOD.emoji, cleared.categoryEmoji("FOOD"))
        // Sibling override survives.
        assertEquals(4, cleared.colorIndex("TRAVEL", automatic = 0))
    }

    @Test
    fun clearingWithEmptyOverrideIsTheSameAsWithout() {
        val overrides = CategoryOverrides.EMPTY
            .withOverride("FOOD", CategoryOverride(colorIndex = 2))
        assertEquals(overrides.without("FOOD"), overrides.withOverride("FOOD", CategoryOverride()))
        assertEquals(overrides.without("FOOD"), overrides.withOverride("FOOD", null))
        assertTrue(overrides.withOverride("FOOD", null).isEmpty)
    }

    @Test
    fun clearingUnknownCategoryKeepsTheSameInstance() {
        val overrides = CategoryOverrides.EMPTY
            .withOverride("FOOD", CategoryOverride(colorIndex = 2))
        assertEquals(overrides, overrides.without("TRAVEL"))
        assertEquals(CategoryOverrides.EMPTY, CategoryOverrides.EMPTY.without("FOOD"))
    }
}
