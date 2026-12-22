package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.analytics.VIEWER_HISTORY_SHEET
import com.danilkinkin.buckwheat.wallet.WALLET_SHEET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LandingScreenTest {

    @Test
    fun missingOrBlankValueDefaultsToHome() {
        assertEquals(LandingScreen.HOME, LandingScreen.parse(null))
        assertEquals(LandingScreen.HOME, LandingScreen.parse(""))
        assertEquals(LandingScreen.HOME, LandingScreen.parse("   "))
    }

    @Test
    fun unknownValueFallsBackToHome() {
        assertEquals(LandingScreen.HOME, LandingScreen.parse("MOON"))
        assertEquals(LandingScreen.HOME, LandingScreen.parse("ANALYTICS_SCREEN"))
        assertEquals(LandingScreen.HOME, LandingScreen.parse("123"))
    }

    @Test
    fun parsesEveryStoredValue() {
        LandingScreen.entries.forEach { screen ->
            assertEquals(screen, LandingScreen.parse(screen.name))
        }
    }

    @Test
    fun parseToleratesCaseAndWhitespace() {
        assertEquals(LandingScreen.ANALYTICS, LandingScreen.parse(" analytics "))
        assertEquals(LandingScreen.SETTINGS, LandingScreen.parse("Settings"))
        assertEquals(LandingScreen.BUDGET, LandingScreen.parse("\tbudget\n"))
    }

    @Test
    fun homeOpensNoSheetAndEveryOtherDestinationHasOne() {
        assertNull(LandingScreen.HOME.sheet)
        assertEquals(VIEWER_HISTORY_SHEET, LandingScreen.HISTORY.sheet)
        assertEquals(ANALYTICS_SHEET, LandingScreen.ANALYTICS.sheet)
        assertEquals(WALLET_SHEET, LandingScreen.BUDGET.sheet)
        assertEquals(SETTINGS_SHEET, LandingScreen.SETTINGS.sheet)
    }

    @Test
    fun defaultIsTheHomeScreen() {
        assertEquals(LandingScreen.HOME, LandingScreen.DEFAULT)
        assertNull(LandingScreen.DEFAULT.sheet)
    }
}
