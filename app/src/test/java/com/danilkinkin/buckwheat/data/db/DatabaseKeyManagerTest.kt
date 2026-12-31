package com.danilkinkin.buckwheat.data.db

import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseKeyManagerTest {

    private class FakeKeyProvider(var key: SecretKey?) : DatabaseKeyProvider {
        override fun getOrCreateKey(): SecretKey? = key
    }

    private fun aesKey(fill: Byte = 1): SecretKey =
        SecretKeySpec(ByteArray(32) { fill }, "AES")

    @Test
    fun wrapUnwrapRoundTripReturnsSamePassphrase() {
        val manager = DatabaseKeyManager(FakeKeyProvider(aesKey()))
        val wrapped = manager.createWrappedKey()

        assertNotNull(wrapped)
        val result = manager.unwrapKey(wrapped)

        assertTrue(result is DatabaseKeyResult.Available)
        val passphrase = (result as DatabaseKeyResult.Available).passphrase
        assertEquals(32, passphrase.size)
        assertEquals(wrapped!!.keyCheckHex, manager.keyCheck(passphrase))
    }

    @Test
    fun createWrappedKeyWithoutKeystoreKeyReturnsNull() {
        val manager = DatabaseKeyManager(FakeKeyProvider(null))
        assertNull(manager.createWrappedKey())
    }

    @Test
    fun unwrapWithMissingKeystoreEntryIsTypedKeyLoss() {
        val manager = DatabaseKeyManager(FakeKeyProvider(aesKey()))
        val wrapped = manager.createWrappedKey()

        val result = DatabaseKeyManager(FakeKeyProvider(null)).unwrapKey(wrapped)

        assertEquals(DatabaseKeyResult.KeystoreKeyUnavailable, result)
    }

    @Test
    fun unwrapWithWrongKeystoreKeyIsUndecryptable() {
        val wrapped = DatabaseKeyManager(FakeKeyProvider(aesKey(1))).createWrappedKey()

        val result = DatabaseKeyManager(FakeKeyProvider(aesKey(2))).unwrapKey(wrapped)

        assertEquals(DatabaseKeyResult.Undecryptable, result)
    }

    @Test
    fun unwrapWithTamperedKeyCheckIsMismatch() {
        val manager = DatabaseKeyManager(FakeKeyProvider(aesKey()))
        val wrapped = manager.createWrappedKey()!!
            .copy(keyCheckHex = "0".repeat(64))

        val result = manager.unwrapKey(wrapped)

        assertEquals(DatabaseKeyResult.KeyCheckMismatch, result)
    }

    @Test
    fun unwrapMalformedValuesIsMalformed() {
        val manager = DatabaseKeyManager(FakeKeyProvider(aesKey()))
        val wrapped = manager.createWrappedKey()!!

        assertEquals(
            DatabaseKeyResult.Malformed,
            manager.unwrapKey(wrapped.copy(ivHex = "zz")),
        )
        assertEquals(
            DatabaseKeyResult.Malformed,
            manager.unwrapKey(wrapped.copy(wrappedHex = "abc")),
        )
    }

    @Test
    fun rejectTruncatedRecordsBeforeAccessingKeystore() {
        val wrapped = DatabaseKeyManager(FakeKeyProvider(aesKey())).createWrappedKey()!!
        val manager = DatabaseKeyManager(DatabaseKeyProvider { error("Unexpected keystore access") })
        for (invalid in listOf(
            wrapped.copy(ivHex = ""),
            wrapped.copy(wrappedHex = wrapped.wrappedHex.dropLast(2)),
            wrapped.copy(keyCheckHex = "a".repeat(62)),
        )) assertEquals(DatabaseKeyResult.Malformed, manager.unwrapKey(invalid))
    }

    @Test
    fun unwrapNothingStoredIsMissing() {
        val manager = DatabaseKeyManager(FakeKeyProvider(aesKey()))
        assertEquals(DatabaseKeyResult.Missing, manager.unwrapKey(null))
    }

    @Test
    fun classifierRecognizesCorruption() {
        assertEquals(
            DatabaseOpenFailure.CORRUPTED,
            DatabaseOpenFailureClassifier.classify(
                RuntimeException("file is not a database (code 26 SQLITE_NOTADB)")
            ),
        )
        assertEquals(
            DatabaseOpenFailure.CORRUPTED,
            DatabaseOpenFailureClassifier.classify(
                RuntimeException("database disk image is malformed (code 11 SQLITE_CORRUPT)")
            ),
        )
        assertTrue(
            DatabaseOpenFailureClassifier.isRecoverable(
                RuntimeException("database disk image is malformed")
            )
        )
    }

    @Test
    fun classifierRecognizesKeyLoss() {
        assertEquals(
            DatabaseOpenFailure.KEY_UNAVAILABLE,
            DatabaseOpenFailureClassifier.classify(
                RuntimeException("Key permanently invalidated")
            ),
        )
        assertEquals(
            DatabaseOpenFailure.KEY_UNAVAILABLE,
            DatabaseOpenFailureClassifier.classify(
                IllegalStateException("keystore entry missing", RuntimeException("boom"))
            ),
        )
        assertTrue(
            DatabaseOpenFailureClassifier.isRecoverable(
                RuntimeException("Key permanently invalidated")
            )
        )
    }

    @Test
    fun classifierKeepsSchemaMismatchLoud() {
        assertEquals(
            DatabaseOpenFailure.SCHEMA_MISMATCH,
            DatabaseOpenFailureClassifier.classify(
                IllegalStateException(
                    "A migration from 25 to 26 was required but not found. " +
                        "Please provide the necessary Migration path via RoomDatabase.Builder.addMigration"
                )
            ),
        )
        assertEquals(
            DatabaseOpenFailure.SCHEMA_MISMATCH,
            DatabaseOpenFailureClassifier.classify(
                IllegalStateException(
                    "Migration didn't properly handle transaction(com.danilkinkin.buckwheat.data.entities.Transaction)."
                )
            ),
        )
        assertTrue(
            !DatabaseOpenFailureClassifier.isRecoverable(
                IllegalStateException("A migration from 25 to 26 was required but not found")
            )
        )
    }

    @Test
    fun classifierUnknownFailureIsNotRecoverable() {
        val failure = DatabaseOpenFailureClassifier.classify(
            RuntimeException("disk I/O error")
        )
        assertEquals(DatabaseOpenFailure.UNKNOWN, failure)
        assertTrue(
            !DatabaseOpenFailureClassifier.isRecoverable(RuntimeException("disk I/O error"))
        )
    }
}
