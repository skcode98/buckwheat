package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.analytics.VIEWER_HISTORY_SHEET
import com.danilkinkin.buckwheat.wallet.WALLET_SHEET

/**
 * Top-level destinations the app can open on a cold start.
 *
 * [sheet] is the bottom-sheet name registered in
 * [com.danilkinkin.buckwheat.home.BottomSheets]; null means the base Home screen
 * (editor + history), which is today's launch behaviour and therefore the default.
 *
 * Bills is intentionally absent: the bill breakdown needs a transaction argument and
 * bill analytics is reached from a bill item search, so neither is a standalone
 * landing surface.
 */
enum class LandingScreen(val sheet: String?) {
    HOME(null),
    HISTORY(VIEWER_HISTORY_SHEET),
    ANALYTICS(ANALYTICS_SHEET),
    BUDGET(WALLET_SHEET),
    SETTINGS(SETTINGS_SHEET),
    ;

    companion object {
        val DEFAULT = HOME

        /**
         * Tolerant read of the stored value: a missing, blank, unknown or legacy value
         * falls back to [DEFAULT] instead of failing.
         */
        fun parse(raw: String?): LandingScreen =
            LandingScreen.entries.firstOrNull {
                it.name.equals(raw?.trim(), ignoreCase = true)
            } ?: DEFAULT
    }
}
