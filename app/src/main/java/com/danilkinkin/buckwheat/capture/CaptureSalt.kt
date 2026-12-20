package com.danilkinkin.buckwheat.capture

import java.security.SecureRandom

/**
 * Per-install HMAC salt for capture body fingerprints (F2).
 *
 * 32 random bytes generated once with [SecureRandom] and kept in the settings DataStore
 * (see `SettingsRepository.getOrCreateCaptureFingerprintSalt`). The value is key
 * material, never notification content: it is never logged, shown or exported. Losing
 * it only breaks fingerprint continuity (older capture rows stop matching), which is
 * why it deliberately stays out of backups.
 */
object CaptureSalt {
    const val SALT_BYTES = 32

    fun generate(random: SecureRandom = SecureRandom()): ByteArray =
        ByteArray(SALT_BYTES).also(random::nextBytes)

    /** Hex, matching the fingerprint encoding used in `:parser`. Never log the result. */
    fun encode(salt: ByteArray): String = salt.joinToString("") { "%02x".format(it) }

    /** @return the salt bytes, or null when missing/malformed (caller regenerates). */
    fun decode(stored: String?): ByteArray? {
        val value = stored?.trim().orEmpty()
        if (value.length != SALT_BYTES * 2) return null
        if (!value.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        return ByteArray(SALT_BYTES) { i -> value.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}
