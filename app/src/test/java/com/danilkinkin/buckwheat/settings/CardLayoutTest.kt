package com.danilkinkin.buckwheat.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardLayoutTest {
    @Test
    fun legacyHomeLayoutKeepsBudgetHiddenAndNewControlsAreIndependent() {
        val legacy = CardLayout.parse("BUDGET:0", HOME_CARD_DEFAULT_ORDER)
        assertEquals(HOME_CARD_DEFAULT_ORDER - HomeCard.BUDGET, legacy.visibleInOrder())
        for (control in legacy.visibleInOrder()) {
            val saved = legacy.toggle(control).encode()
            val restored = CardLayout.parse(saved, HOME_CARD_DEFAULT_ORDER)
            assertEquals(setOf(HomeCard.BUDGET, control), restored.hidden)
            assertEquals(legacy, restored.toggle(control))
        }
    }

    private enum class Card { A, B, C }

    private val defaults = listOf(Card.A, Card.B, Card.C)

    private fun layout(raw: String? = null) = CardLayout.parse(raw, defaults)

    @Test
    fun defaultsShowEveryCardInDefaultOrder() {
        val layout = CardLayout.defaultLayout(defaults)

        assertEquals(defaults, layout.order)
        assertEquals(defaults, layout.visibleInOrder())
        assertEquals(emptySet<Card>(), layout.hidden)
        assertEquals("A:1,B:1,C:1", layout.encode())
    }

    @Test
    fun blankOrMissingValueFallsBackToDefaults() {
        assertEquals(CardLayout.defaultLayout(defaults), layout(null))
        assertEquals(CardLayout.defaultLayout(defaults), layout(""))
        assertEquals(CardLayout.defaultLayout(defaults), layout("   "))
    }

    @Test
    fun parseKeepsStoredOrderAndVisibility() {
        val layout = layout("C:0,A:1,B:0")

        assertEquals(listOf(Card.C, Card.A, Card.B), layout.order)
        assertEquals(setOf(Card.C, Card.B), layout.hidden)
        assertEquals(listOf(Card.A), layout.visibleInOrder())
    }

    @Test
    fun parseDropsUnknownIds() {
        val layout = layout("B:1,DELETED:0,A:0")

        assertEquals(listOf(Card.B, Card.A, Card.C), layout.order)
        assertEquals(setOf(Card.A), layout.hidden)
    }

    @Test
    fun parseKeepsFirstDuplicateOccurrence() {
        val layout = layout("B:0,A:1,B:1")

        assertEquals(listOf(Card.B, Card.A, Card.C), layout.order)
        // The first B wins, including its hidden flag.
        assertEquals(setOf(Card.B), layout.hidden)
    }

    @Test
    fun parseAppendsMissingCardsInDefaultOrder() {
        val layout = layout("C:0")

        assertEquals(listOf(Card.C, Card.A, Card.B), layout.order)
        assertEquals(setOf(Card.C), layout.hidden)
    }

    @Test
    fun parseTreatsMalformedFlagsAsVisible() {
        assertEquals(emptySet<Card>(), layout("A,B:junk,C:").hidden)
    }

    @Test
    fun parseIsCaseInsensitive() {
        assertEquals(listOf(Card.B, Card.A, Card.C), layout("b:0").order)
    }

    @Test
    fun encodeRoundTripsThroughParse() {
        val original = layout("C:0,A:1,B:0")

        assertEquals(original, CardLayout.parse(original.encode(), defaults))
    }

    @Test
    fun moveUpAtTopIsNoOp() {
        val layout = layout()

        assertEquals(layout, layout.moveUp(Card.A))
    }

    @Test
    fun moveDownAtBottomIsNoOp() {
        val layout = layout()

        assertEquals(layout, layout.moveDown(Card.C))
    }

    @Test
    fun moveUpAndDownReorder() {
        val layout = layout()

        assertEquals(listOf(Card.B, Card.A, Card.C), layout.moveUp(Card.B).order)
        assertEquals(listOf(Card.A, Card.C, Card.B), layout.moveDown(Card.B).order)
        // Moving keeps the hidden state of every card.
        val hidden = layout("A:0,B:1,C:1")
        assertEquals(listOf(Card.B, Card.A, Card.C), hidden.moveUp(Card.B).order)
        assertEquals(setOf(Card.A), hidden.moveUp(Card.B).hidden)
    }

    @Test
    fun toggleHidesAndShows() {
        val hidden = layout().toggle(Card.B)

        assertFalse(hidden.isVisible(Card.B))
        assertEquals(setOf(Card.B), hidden.hidden)
        assertEquals(listOf(Card.A, Card.C), hidden.visibleInOrder())

        val shown = hidden.toggle(Card.B)
        assertTrue(shown.isVisible(Card.B))
        assertEquals(CardLayout.defaultLayout(defaults), shown)
    }

    @Test
    fun resetRestoresDefaults() {
        val changed = layout("C:0,B:0").moveDown(Card.A)

        assertEquals(CardLayout.defaultLayout(defaults), changed.reset(defaults))
    }

    @Test
    fun productDefaultsCoverEveryCardExactlyOnce() {
        assertEquals(HomeCard.entries.toSet(), HOME_CARD_DEFAULT_ORDER.toSet())
        assertEquals(HomeCard.entries.size, HOME_CARD_DEFAULT_ORDER.size)
        assertEquals(AnalyticsCard.entries.toSet(), ANALYTICS_CARD_DEFAULT_ORDER.toSet())
        assertEquals(AnalyticsCard.entries.size, ANALYTICS_CARD_DEFAULT_ORDER.size)
    }
}
