package com.danilkinkin.buckwheat.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import javax.crypto.AEADBadTagException

class BackupCryptoTest {

    private val fixedRandom = object : SecureRandom() {
        override fun nextBytes(bytes: ByteArray) {
            bytes.indices.forEach { bytes[it] = (it + 1).toByte() }
        }
    }

    @Test
    fun roundTripRestoresPlaintext() {
        val plain = "{\"budget\":50000}".toByteArray(Charsets.UTF_8)

        val encrypted = BackupCrypto.encrypt(plain, "correct horse", fixedRandom)
        val decrypted = BackupCrypto.decrypt(encrypted, "correct horse")

        assertArrayEquals(plain, decrypted)
    }

    @Test
    fun ciphertextDoesNotContainPlaintext() {
        val plain = "top-secret-backup-marker".toByteArray(Charsets.UTF_8)

        val encrypted = BackupCrypto.encrypt(plain, "pw", fixedRandom)

        assertFalse(String(encrypted, Charsets.ISO_8859_1).contains("top-secret-backup-marker"))
    }

    @Test
    fun wrongPasswordFails() {
        val encrypted = BackupCrypto.encrypt("data".toByteArray(), "right", fixedRandom)

        assertThrows(AEADBadTagException::class.java) {
            BackupCrypto.decrypt(encrypted, "wrong")
        }
    }

    @Test
    fun tamperedCiphertextFails() {
        val encrypted = BackupCrypto.encrypt("data".toByteArray(), "pw", fixedRandom)
        encrypted[encrypted.lastIndex] = (encrypted[encrypted.lastIndex] + 1).toByte()

        assertThrows(AEADBadTagException::class.java) {
            BackupCrypto.decrypt(encrypted, "pw")
        }
    }

    @Test
    fun truncatedEncryptedContainersFailValidation() {
        val smallest = BackupCrypto.encrypt(byteArrayOf(), "password", fixedRandom)
        assertArrayEquals(byteArrayOf(), BackupCrypto.decrypt(smallest, "password"))
        for (length in BackupCrypto.MAGIC.size until smallest.size) {
            val partial = smallest.copyOf(length)
            assertTrue(BackupCrypto.isEncrypted(partial))
            assertThrows(IllegalArgumentException::class.java) {
                BackupCrypto.decrypt(partial, "password")
            }
        }
    }

    @Test
    fun magicDetection() {
        val plain = "{}".toByteArray(Charsets.UTF_8)
        assertFalse(BackupCrypto.isEncrypted(plain))

        val encrypted = BackupCrypto.encrypt(plain, "pw", fixedRandom)
        assertTrue(BackupCrypto.isEncrypted(encrypted))
    }
}
