package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.settings.LandingScreen
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LandingScreenRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun defaultsToHome() = runTest {
        val screen = SettingsRepository(context).getLandingScreen().first()
        assertEquals(LandingScreen.HOME, screen)
    }

    @Test
    fun persistsSelectedScreen() = runTest {
        val repository = SettingsRepository(context)

        repository.setLandingScreen(LandingScreen.ANALYTICS)
        assertEquals(LandingScreen.ANALYTICS, repository.getLandingScreen().first())

        repository.setLandingScreen(LandingScreen.SETTINGS)
        assertEquals(LandingScreen.SETTINGS, repository.getLandingScreen().first())
    }

    @Test
    fun selectingHomeClearsTheStoredValue() = runTest {
        val repository = SettingsRepository(context)

        repository.setLandingScreen(LandingScreen.BUDGET)
        repository.setLandingScreen(LandingScreen.HOME)

        assertEquals(LandingScreen.HOME, repository.getLandingScreen().first())
        assertNull(context.settingsDataStore.data.first()[landingScreenStoreKey])
    }

    @Test
    fun unknownStoredValueFallsBackToHome() = runTest {
        context.settingsDataStore.edit { it[landingScreenStoreKey] = "NOT_A_SCREEN" }

        assertEquals(LandingScreen.HOME, SettingsRepository(context).getLandingScreen().first())
    }
}
