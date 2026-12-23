package com.danilkinkin.buckwheat.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.util.APP_LOCK_PIN_MAX_LENGTH
import com.danilkinkin.buckwheat.util.AppLockBiometricKey
import com.danilkinkin.buckwheat.util.appLockLockoutMillis
import com.danilkinkin.buckwheat.util.generatePinHash
import com.danilkinkin.buckwheat.util.isLegacyPinHash
import com.danilkinkin.buckwheat.util.verifyPinHash
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class AppLockViewModel @Inject constructor(
    val repository: AppLockRepository,
) : ViewModel() {
    var isLocked by mutableStateOf(false)
        private set
    // False until the first refresh() has read the persisted lock state. The UI must
    // not render MainScreen before this flips, or locked content flashes on cold start
    // (isLocked defaults to false while DataStore is still loading).
    var isInitialized by mutableStateOf(false)
        private set
    var hasPin by mutableStateOf(false)
        private set
    var appLockEnabled by mutableStateOf(false)
        private set
    var biometricEnabled by mutableStateOf(false)
        private set
    var biometricKeyLost by mutableStateOf(false)
        private set
    var pinInput by mutableStateOf("")
        private set
    var unlockError by mutableStateOf<String?>(null)
        private set
    var lockoutSecondsLeft by mutableStateOf(0)
        private set
    var verifying by mutableStateOf(false)
        private set
    var biometricIv by mutableStateOf<String?>(null)
        private set
    var biometricSecret by mutableStateOf<String?>(null)
        private set
    var showBiometricButton by mutableStateOf(false)
        private set

    private var storedPinHash: String? = null
    private var lockoutUntilMillis = 0L
    private var lockoutTickerJob: Job? = null

    private val initialRefresh = viewModelScope.launch {
        try {
            refresh()
        } finally {
            isInitialized = true
        }
    }

    /**
     * Suspends until the state loaded in [init] has been applied. Tests and callers that need
     * the persisted lock state can await it instead of racing the initial [refresh].
     */
    suspend fun awaitInitialized() {
        initialRefresh.join()
    }

    suspend fun refresh() {
        storedPinHash = repository.getPinHash()
        hasPin = storedPinHash != null
        biometricIv = repository.getBiometricIv()
        biometricSecret = repository.getBiometricSecret()
        val enroll = repository.isBiometricEnabled().first()
        val keystoreKeyAvailable = AppLockBiometricKey.hasKey()
        biometricEnabled = enroll &&
            biometricIv != null &&
            biometricSecret != null &&
            keystoreKeyAvailable
        showBiometricButton = biometricEnabled
        if (enroll && !biometricEnabled) {
            repository.setBiometricEnabled(false)
            repository.setBiometricSecret(null, null)
            // Explain the opt-out instead of silently dropping biometrics: the keystore
            // key can disappear after a backup restore or a factory reset of secure data.
            if (!keystoreKeyAvailable) repository.setBiometricKeyLost(true)
        }
        biometricKeyLost = repository.isBiometricKeyLost()
        val enabled = repository.isAppLockEnabled().first()
        appLockEnabled = enabled
        isLocked = enabled && hasPin
        lockoutUntilMillis = repository.getLockoutUntil()
        startLockoutTicker()
    }

    fun armLock() {
        viewModelScope.launch {
            repository.setLastBackgroundTime(System.currentTimeMillis())
            // Persist the state BEFORE this trip locks: the smart timeout may only skip
            // the lock for a session that left unlocked. Without this, going to the lock
            // screen and returning within the timeout window unlocks the app.
            repository.setWasLockedOnBackground(isLocked)
            val hash = repository.getPinHash()
            storedPinHash = hash
            val enabled = repository.isAppLockEnabled().first()
            if (enabled && hash != null) {
                isLocked = true
            }
            lockoutUntilMillis = repository.getLockoutUntil()
            startLockoutTicker()
        }
    }

    fun checkSmartTimeout() {
        viewModelScope.launch {
            val smartEnabled = repository.getSmartTimeoutEnabled().first()
            val timeout = repository.getSmartTimeoutSeconds().first()
            val lastBg = repository.getLastBackgroundTime()
            val elapsed = System.currentTimeMillis() - lastBg
            val wasLocked = repository.wasLockedOnBackground()
            val lockoutUntil = repository.getLockoutUntil()

            // Never bypass a session that was already locked (lock screen return) and
            // never bypass an active lockout, whatever the elapsed time says.
            if (smartEnabled && !wasLocked && lockoutUntil <= System.currentTimeMillis() &&
                elapsed < timeout * 1000L
            ) {
                isLocked = false
            }
        }
    }

    private fun startLockoutTicker() {
        lockoutTickerJob?.cancel()
        lockoutTickerJob = viewModelScope.launch {
            // Count down from the remaining lockout instead of re-reading the wall clock on every
            // tick. The loop therefore always terminates once the lockout elapses, which also keeps
            // it from spinning forever under virtual-time test dispatchers.
            var remaining = ((lockoutUntilMillis - System.currentTimeMillis()) / 1000L)
                .toInt()
                .coerceAtLeast(0)
            lockoutSecondsLeft = remaining
            while (remaining > 0 && isLocked) {
                delay(1_000)
                remaining -= 1
                lockoutSecondsLeft = remaining
            }
        }
    }

    fun onPinChange(value: String) {
        pinInput = value.filter { it.isDigit() }.take(APP_LOCK_PIN_MAX_LENGTH)
        unlockError = null
    }

    private var verifyJob: Job? = null

    /**
     * Joins the in-flight PIN verification, if any. Tests await this instead of polling the
     * persisted state while the launched coroutine is still writing.
     */
    suspend fun awaitVerification() {
        verifyJob?.join()
    }

    fun verifyPin() {
        // Rapid Done taps must not race the failed-attempt read-modify-write below.
        if (verifyJob?.isActive == true) return
        verifyJob = viewModelScope.launch {
            verifying = true
            try {
                val now = System.currentTimeMillis()
            if (lockoutUntilMillis > now) {
                lockoutSecondsLeft = ((lockoutUntilMillis - now) / 1000L).toInt()
                pinInput = ""
                return@launch
            }

            val hash = storedPinHash
            val pin = pinInput
            // PBKDF2 (120k iterations) must not run on the main thread.
            val matches = hash != null && withContext(Dispatchers.Default) { verifyPinHash(pin, hash) }
            if (matches) {
                repository.setFailedAttempts(0)
                repository.setLockoutUntil(0L)
                lockoutUntilMillis = 0L
                lockoutSecondsLeft = 0
                if (isLegacyPinHash(hash)) {
                    val upgradedHash = withContext(Dispatchers.Default) { generatePinHash(pin) }
                    storedPinHash = upgradedHash
                    repository.setPinHash(upgradedHash)
                }
                isLocked = false
                pinInput = ""
                unlockError = null
            } else {
                val attempts = repository.getFailedAttempts() + 1
                repository.setFailedAttempts(attempts)
                if (attempts >= 3) {
                    lockoutUntilMillis = now + appLockLockoutMillis(attempts)
                    repository.setLockoutUntil(lockoutUntilMillis)
                    lockoutSecondsLeft = (appLockLockoutMillis(attempts) / 1000L).toInt()
                    unlockError = "Too many attempts. Locked for 5 minutes."
                } else {
                    val remaining = 3 - attempts
                    unlockError = "Invalid PIN. $remaining attempt${if (remaining > 1) "s" else ""} left."
                }
                pinInput = ""
            }
            } finally {
                verifying = false
            }
        }
    }

    fun unlockWithBiometric() {
        viewModelScope.launch {
            repository.setFailedAttempts(0)
            repository.setLockoutUntil(0L)
            lockoutUntilMillis = 0L
            lockoutSecondsLeft = 0
            isLocked = false
            pinInput = ""
            unlockError = null
        }
    }

    fun disableBiometric(keyLost: Boolean = false) = viewModelScope.launch {
        biometricEnabled = false
        showBiometricButton = false
        repository.setBiometricEnabled(false)
        repository.setBiometricSecret(null, null)
        if (keyLost) {
            repository.setBiometricKeyLost(true)
            biometricKeyLost = true
        }
    }

    fun hideBiometricButton() {
        showBiometricButton = false
    }
}
