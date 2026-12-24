package com.danilkinkin.buckwheat.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppLockRepositoryTest {

    private lateinit var context: Context
    private lateinit var repo: AppLockRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        repo = AppLockRepository(context.settingsDataStore)
        runTest {
            context.settingsDataStore.edit { it.clear() }
        }
    }

    @After
    fun teardown() {
        runTest {
            context.settingsDataStore.edit { it.clear() }
        }
    }

    @Test
    fun setPinHash_storesHash() = runTest {
        repo.setPinHash("v1\$salt\$hash")
        assertEquals("v1\$salt\$hash", repo.getPinHash())
    }

    @Test
    fun setPinHash_null_removesHashAndLegacyBiometricData() = runTest {
        repo.setPinHash("v1\$salt\$hash")
        writeLegacyBiometricData()

        repo.setPinHash(null)

        assertNull(repo.getPinHash())
        assertFalse(hasLegacyBiometricData())
    }

    @Test
    fun setEnabled_false_clearsLegacyBiometricData() = runTest {
        writeLegacyBiometricData()
        repo.setEnabled(false)

        assertFalse(hasLegacyBiometricData())
    }

    @Test
    fun failedAttempts_roundTrip() = runTest {
        assertEquals(0, repo.getFailedAttempts())
        repo.setFailedAttempts(3)
        assertEquals(3, repo.getFailedAttempts())
        repo.setFailedAttempts(0)
        assertEquals(0, repo.getFailedAttempts())
    }

    @Test
    fun lockout_roundTrip() = runTest {
        assertEquals(0L, repo.getLockoutUntil())
        repo.setLockoutUntil(12345L)
        assertEquals(12345L, repo.getLockoutUntil())
        repo.setLockoutUntil(0L)
        assertEquals(0L, repo.getLockoutUntil())
    }

    @Test
    fun smartTimeout_defaults() = runTest {
        assertTrue(repo.getSmartTimeoutEnabled().first())
        assertEquals(30, repo.getSmartTimeoutSeconds().first())
    }

    @Test
    fun smartTimeout_roundTrip() = runTest {
        repo.setSmartTimeoutEnabled(false)
        repo.setSmartTimeoutSeconds(60)

        assertFalse(repo.getSmartTimeoutEnabled().first())
        assertEquals(60, repo.getSmartTimeoutSeconds().first())
    }

    @Test
    fun clearAll_removesEverything() = runTest {
        repo.setPinHash("hash")
        repo.setEnabled(true)
        writeLegacyBiometricData()
        repo.setFailedAttempts(5)
        repo.setLockoutUntil(99999L)
        repo.setLastBackgroundTime(11111L)

        repo.clearAll()

        assertNull(repo.getPinHash())
        assertFalse(repo.isAppLockEnabled().first())
        assertFalse(hasLegacyBiometricData())
        assertEquals(0, repo.getFailedAttempts())
        assertEquals(0L, repo.getLockoutUntil())
        assertEquals(0L, repo.getLastBackgroundTime())
    }

    private suspend fun writeLegacyBiometricData() {
        context.settingsDataStore.edit {
            it[booleanPreferencesKey("appLockBiometricEnabled")] = true
            it[stringPreferencesKey("appLockBiometricIv")] = "iv"
            it[stringPreferencesKey("appLockBiometricSecret")] = "secret"
            it[booleanPreferencesKey("appLockBiometricKeyLost")] = true
        }
    }

    private suspend fun hasLegacyBiometricData(): Boolean =
        context.settingsDataStore.data.first().asMap().keys.any {
            it.name.startsWith("appLockBiometric")
        }

    @Test
    fun backgroundLockFlag_roundTripAndCleared() = runTest {
        assertFalse(repo.wasLockedOnBackground())
        repo.setWasLockedOnBackground(true)
        assertTrue(repo.wasLockedOnBackground())
        repo.setWasLockedOnBackground(false)
        assertFalse(repo.wasLockedOnBackground())

        repo.setWasLockedOnBackground(true)
        repo.clearAll()
        assertFalse(repo.wasLockedOnBackground())
    }
}
