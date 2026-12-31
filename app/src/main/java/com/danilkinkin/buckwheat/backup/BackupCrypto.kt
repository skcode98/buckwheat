package com.danilkinkin.buckwheat.backup

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// Password-encrypted backup container: MAGIC || salt(16) || iv(12) || AES-GCM ciphertext.
// Key derivation is PBKDF2-HMAC-SHA256 (120k iterations, 256-bit key); GCM authentication
// makes a wrong password fail loudly instead of producing garbage JSON.
object BackupCrypto {

    val MAGIC = byteArrayOf('B'.code.toByte(), 'W'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'C'.code.toByte(), '1'.code.toByte())

    private const val SALT_LENGTH = 16
    private const val IV_LENGTH = 12
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val TAG_BITS = 128

    fun isEncrypted(bytes: ByteArray): Boolean =
        bytes.size >= MAGIC.size && MAGIC.indices.all { bytes[it] == MAGIC[it] }

    fun encrypt(plain: ByteArray, password: String, random: SecureRandom = SecureRandom()): ByteArray {
        val salt = ByteArray(SALT_LENGTH).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LENGTH).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt), GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plain)
        return MAGIC + salt + iv + ciphertext
    }

    fun decrypt(bytes: ByteArray, password: String): ByteArray {
        require(isEncrypted(bytes)) { "Not an encrypted backup" }
        require(bytes.size >= MAGIC.size + SALT_LENGTH + IV_LENGTH + TAG_BITS / 8) {
            "Truncated encrypted backup"
        }
        val salt = bytes.copyOfRange(MAGIC.size, MAGIC.size + SALT_LENGTH)
        val iv = bytes.copyOfRange(MAGIC.size + SALT_LENGTH, MAGIC.size + SALT_LENGTH + IV_LENGTH)
        val ciphertext = bytes.copyOfRange(MAGIC.size + SALT_LENGTH + IV_LENGTH, bytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val chars = password.toCharArray()
        val spec = try {
            PBEKeySpec(chars, salt, ITERATIONS, KEY_LENGTH_BITS)
        } finally {
            chars.fill('\u0000')
        }
        try {
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return try {
                SecretKeySpec(key, "AES")
            } finally {
                key.fill(0)
            }
        } finally {
            spec.clearPassword()
        }
    }
}
