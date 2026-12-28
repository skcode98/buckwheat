package com.danilkinkin.buckwheat.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSwipeConfigTest {

    @Test
    fun defaultsAreDownHistoryUpBudgetRightAnalyticsLeftSettings() {
        val config = HomeSwipeConfig.DEFAULT
        assertEquals(HomeSwipeDestination.HISTORY, config.destination(HomeSwipeDirection.DOWN))
        assertEquals(HomeSwipeDestination.BUDGET, config.destination(HomeSwipeDirection.UP))
        assertEquals(HomeSwipeDestination.ANALYTICS, config.destination(HomeSwipeDirection.RIGHT))
        assertEquals(HomeSwipeDestination.SETTINGS, config.destination(HomeSwipeDirection.LEFT))
    }

    @Test
    fun downIsAlwaysHistoryEvenIfStoredOtherwise() {
        val config = HomeSwipeConfig.parse("BUDGET", "SETTINGS", "SETTINGS", "ANALYTICS")
        assertEquals(HomeSwipeDestination.HISTORY, config.destination(HomeSwipeDirection.DOWN))
        val changed = HomeSwipeConfig.DEFAULT.with(HomeSwipeDirection.DOWN, HomeSwipeDestination.GOALS)
        assertEquals(HomeSwipeDestination.HISTORY, changed.destination(HomeSwipeDirection.DOWN))
    }

    @Test
    fun parseKeepsUnknownValuesAtPerDirectionDefaults() {
        val config = HomeSwipeConfig.parse("goals", "bogus", null, "NONE")
        assertEquals(HomeSwipeDestination.GOALS, config.up)
        assertEquals(HomeSwipeDestination.HISTORY, config.down)
        assertEquals(HomeSwipeDestination.SETTINGS, config.left)
        assertEquals(HomeSwipeDestination.NONE, config.right)
    }

    @Test
    fun withReplacesOnlyOneDirection() {
        val config = HomeSwipeConfig.DEFAULT.with(HomeSwipeDirection.UP, HomeSwipeDestination.FORECAST)
        assertEquals(HomeSwipeDestination.FORECAST, config.up)
        assertEquals(HomeSwipeDestination.HISTORY, config.down)
        assertEquals(HomeSwipeDestination.ANALYTICS, config.right)
        assertEquals(HomeSwipeDestination.SETTINGS, config.left)
        assertEquals(FORECAST_SHEET_FOR_TEST, config.up.sheet)
    }

    private companion object {
        const val FORECAST_SHEET_FOR_TEST = "budgetForecast"
    }
}
