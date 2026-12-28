package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.analytics.VIEWER_HISTORY_SHEET
import com.danilkinkin.buckwheat.patterns.PATTERN_INSIGHTS_SHEET
import com.danilkinkin.buckwheat.wallet.FORECAST_SHEET
import com.danilkinkin.buckwheat.wallet.WALLET_SHEET

/** Destinations a Home editor swipe can open. [sheet] null = no action. */
enum class HomeSwipeDestination(val sheet: String?) {
    NONE(null),
    HISTORY(VIEWER_HISTORY_SHEET),
    ANALYTICS(ANALYTICS_SHEET),
    BUDGET(WALLET_SHEET),
    SETTINGS(SETTINGS_SHEET),
    FORECAST(FORECAST_SHEET),
    REPORTS(PATTERN_INSIGHTS_SHEET),
    GOALS(GOALS_SHEET),
    SEARCH_HISTORY(SEARCH_HISTORY_SHEET),
    ;

    companion object {
        fun parse(raw: String?, fallback: HomeSwipeDestination): HomeSwipeDestination =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: fallback
    }
}

enum class HomeSwipeDirection {
    UP, DOWN, LEFT, RIGHT
}

/** Per-direction Home swipe mapping. Defaults: Down History, Up Budget, Right Analytics, Left Settings. */
data class HomeSwipeConfig(
    val up: HomeSwipeDestination = HomeSwipeDestination.BUDGET,
    val down: HomeSwipeDestination = HomeSwipeDestination.HISTORY,
    val left: HomeSwipeDestination = HomeSwipeDestination.SETTINGS,
    val right: HomeSwipeDestination = HomeSwipeDestination.ANALYTICS,
) {
    fun destination(direction: HomeSwipeDirection): HomeSwipeDestination = when (direction) {
        HomeSwipeDirection.UP -> up
        // Swipe down is fixed to History (the TopSheet panel, reachable from
        // anywhere on the sheet incl. the keyboard handle) and is not configurable.
        HomeSwipeDirection.DOWN -> HomeSwipeDestination.HISTORY
        HomeSwipeDirection.LEFT -> left
        HomeSwipeDirection.RIGHT -> right
    }

    fun with(direction: HomeSwipeDirection, destination: HomeSwipeDestination): HomeSwipeConfig =
        when (direction) {
            HomeSwipeDirection.UP -> copy(up = destination)
            HomeSwipeDirection.DOWN -> copy(down = destination)
            HomeSwipeDirection.LEFT -> copy(left = destination)
            HomeSwipeDirection.RIGHT -> copy(right = destination)
        }

    companion object {
        val DEFAULT = HomeSwipeConfig()

        fun parse(rawUp: String?, rawDown: String?, rawLeft: String?, rawRight: String?): HomeSwipeConfig =
            HomeSwipeConfig(
                up = HomeSwipeDestination.parse(rawUp, DEFAULT.up),
                down = HomeSwipeDestination.parse(rawDown, DEFAULT.down),
                left = HomeSwipeDestination.parse(rawLeft, DEFAULT.left),
                right = HomeSwipeDestination.parse(rawRight, DEFAULT.right),
            )
    }
}
