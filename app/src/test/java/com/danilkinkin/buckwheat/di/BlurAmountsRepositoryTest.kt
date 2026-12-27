package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class BlurAmountsRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun clearPreferences() = runTest {
        context.settingsDataStore.edit { it.clear() }
    }

    @Test
    fun defaultsToOff() = runTest {
        assertEquals(false, SettingsRepository(context).isBlurRecentsAmountsEnabled().first())
    }

    @Test
    fun persistsEnabled() = runTest {
        val repository = SettingsRepository(context)

        repository.switchBlurRecentsAmounts(true)
        assertEquals(true, repository.isBlurRecentsAmountsEnabled().first())

        repository.switchBlurRecentsAmounts(false)
        assertEquals(false, repository.isBlurRecentsAmountsEnabled().first())
    }
}
