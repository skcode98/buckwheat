package com.danilkinkin.buckwheat.util

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// AES/GCM-at-rest wrapper for secrets kept in DataStore. Encrypted values carry an
// "enc:" prefix; anything without it is legacy plain text and is returned unchanged
// (it gets encrypted on the next write, so migration needs no explicit step).
// The Keystore key never leaves the device - that is also why secrets are excluded
// from backups (an encrypted blob is useless on another device).
object SecurePreferences {
    private const val KEY_ALIAS = "buckwheat.preferences"
    private const val PREFIX = "enc:"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"

    fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)

    fun encrypt(value: String): String {
        if (value.isEmpty() || isEncrypted(value)) return value
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val combined = cipher.iv + encrypted
            PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            // Keystore unavailable: keep the value usable rather than losing it.
            value
        }
    }

    fun decrypt(value: String?): String {
        if (value.isNullOrEmpty() || !isEncrypted(value)) return value.orEmpty()
        return try {
            val combined = Base64.decode(value.removePrefix(PREFIX), Base64.NO_WRAP)
            if (combined.size <= IV_BYTES) return ""
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(TAG_BITS, combined, 0, IV_BYTES),
            )
            String(cipher.doFinal(combined, IV_BYTES, combined.size - IV_BYTES), Charsets.UTF_8)
        } catch (_: Exception) {
            // Wrong key / corrupted value (e.g. restored from another device): treat as unset.
            ""
        }
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }
}
