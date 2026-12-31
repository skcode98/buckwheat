package com.danilkinkin.buckwheat.data.db

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Supplies the non-biometric AndroidKeyStore key that wraps the database passphrase.
 *
 * The interface exists so the key-handling logic below stays unit-testable on the JVM: the
 * production implementation talks to AndroidKeyStore, tests pass a plain AES [SecretKey].
 */
fun interface DatabaseKeyProvider {
    fun getOrCreateKey(): SecretKey?
}

/** The persisted form of the database passphrase. All fields are hex-encoded bytes. */
data class WrappedDatabaseKey(
    val ivHex: String,
    val wrappedHex: String,
    val keyCheckHex: String,
)

/** Outcome of reading the persisted database key. */
sealed interface DatabaseKeyResult {
    /** The passphrase was unwrapped and its key check matched. */
    class Available(val passphrase: ByteArray) : DatabaseKeyResult

    /** Nothing has been stored yet (first run). */
    data object Missing : DatabaseKeyResult

    /** The AndroidKeyStore entry is gone or was invalidated. The DB key is lost for good. */
    data object KeystoreKeyUnavailable : DatabaseKeyResult

    /** The stored values are not valid hex or have the wrong length. */
    data object Malformed : DatabaseKeyResult

    /** The wrapped bytes could not be decrypted (wrong keystore key / tampered data). */
    data object Undecryptable : DatabaseKeyResult

    /** Decryption worked but the passphrase does not match the stored key check. */
    data object KeyCheckMismatch : DatabaseKeyResult
}

/**
 * Phase A database key handling: wraps a random 32-byte passphrase with an AES-GCM keystore key
 * and verifies it with HMAC-SHA256 before the database is opened.
 *
 * No SQLCipher dependency is involved yet; this class only produces/validates the key material
 * and classifies open failures, so the Phase B encrypted database can reuse it unchanged.
 */
class DatabaseKeyManager(
    private val keyProvider: DatabaseKeyProvider,
    private val random: SecureRandom = SecureRandom(),
) {
    /** Creates a fresh passphrase and wraps it. Returns null when no keystore key is available. */
    fun createWrappedKey(): WrappedDatabaseKey? {
        val key = keyProvider.getOrCreateKey() ?: return null
        val passphrase = ByteArray(PASSPHRASE_BYTES).also { random.nextBytes(it) }

        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val wrapped = cipher.doFinal(passphrase)
            return WrappedDatabaseKey(
                ivHex = Hex.encode(cipher.iv),
                wrappedHex = Hex.encode(wrapped),
                keyCheckHex = keyCheck(passphrase),
            )
        } finally {
            passphrase.fill(0)
        }
    }

    /**
     * Unwraps the stored passphrase. Key loss (missing keystore entry, undecryptable bytes,
     * check mismatch) is returned as a typed result instead of an exception, so the caller
     * can show a recovery dialog and keep the database file untouched.
     */
    fun unwrapKey(stored: WrappedDatabaseKey?): DatabaseKeyResult {
        if (stored == null) return DatabaseKeyResult.Missing
        if (stored.ivHex.length != 24 ||
            stored.wrappedHex.length != 2 * (PASSPHRASE_BYTES + GCM_TAG_BITS / 8)
        ) return DatabaseKeyResult.Malformed

        val iv = Hex.decode(stored.ivHex) ?: return DatabaseKeyResult.Malformed
        val wrapped = Hex.decode(stored.wrappedHex) ?: return DatabaseKeyResult.Malformed
        if (stored.keyCheckHex.length != KEY_CHECK_HEX_LENGTH) return DatabaseKeyResult.Malformed
        if (Hex.decode(stored.keyCheckHex) == null) return DatabaseKeyResult.Malformed

        val key = keyProvider.getOrCreateKey() ?: return DatabaseKeyResult.KeystoreKeyUnavailable

        val passphrase = runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(wrapped)
        }.getOrNull() ?: return DatabaseKeyResult.Undecryptable

        var accepted = false
        try {
            if (keyCheck(passphrase) != stored.keyCheckHex) return DatabaseKeyResult.KeyCheckMismatch
            accepted = true
            return DatabaseKeyResult.Available(passphrase)
        } finally {
            if (!accepted) passphrase.fill(0)
        }
    }

    /** HMAC-SHA256(passphrase, "buckwheat-db-key-check"), hex encoded. */
    fun keyCheck(passphrase: ByteArray): String {
        val mac = Mac.getInstance(KEY_CHECK_ALGORITHM)
        mac.init(SecretKeySpec(passphrase, KEY_CHECK_ALGORITHM))
        return Hex.encode(mac.doFinal(KEY_CHECK_CONTEXT))
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val PASSPHRASE_BYTES = 32
        const val KEY_CHECK_ALGORITHM = "HmacSHA256"
        const val KEY_CHECK_HEX_LENGTH = 64
        val KEY_CHECK_CONTEXT = "buckwheat-db-key-check".toByteArray(Charsets.UTF_8)
    }
}

/**
 * How a database open failure should be handled:
 * - [CORRUPTED]: rename the unreadable file aside and start a fresh DB (never delete).
 * - [KEY_UNAVAILABLE]: rename aside too, keep the wrapped key, explain and offer a backup
 *   restore so a later keystore recovery can still reach the old file.
 * - [SCHEMA_MISMATCH]: a migration is missing/broken; fail loudly instead of hiding the bug.
 * - [UNKNOWN]: fail loudly.
 */
enum class DatabaseOpenFailure {
    CORRUPTED,
    KEY_UNAVAILABLE,
    SCHEMA_MISMATCH,
    UNKNOWN,
}

/**
 * Classifies exceptions thrown while Room/SQLite opens the database. Message matching keeps
 * this pure JVM code (no android.database stubs in unit tests) while still covering the
 * exception types SQLite and Room actually throw on device.
 */
object DatabaseOpenFailureClassifier {
    fun classify(cause: Throwable): DatabaseOpenFailure {
        val chain = causeChain(cause)
        val classNames = chain.joinToString(" ") { it.javaClass.name }
        val text = chain.joinToString(" ") { it.message.orEmpty() }.lowercase()

        return when {
            classNames.contains("SQLiteDatabaseCorruptException", ignoreCase = true) ||
                CORRUPTION_MARKERS.any(text::contains) -> DatabaseOpenFailure.CORRUPTED

            KEY_MARKERS.any(text::contains) -> DatabaseOpenFailure.KEY_UNAVAILABLE

            MIGRATION_MARKERS.any(text::contains) -> DatabaseOpenFailure.SCHEMA_MISMATCH

            else -> DatabaseOpenFailure.UNKNOWN
        }
    }

    /** True when the database file can be moved aside and a fresh one started. */
    fun isRecoverable(cause: Throwable): Boolean = when (classify(cause)) {
        DatabaseOpenFailure.CORRUPTED,
        DatabaseOpenFailure.KEY_UNAVAILABLE,
        -> true

        DatabaseOpenFailure.SCHEMA_MISMATCH,
        DatabaseOpenFailure.UNKNOWN,
        -> false
    }

    private fun causeChain(cause: Throwable): List<Throwable> {
        val chain = mutableListOf<Throwable>()
        var current: Throwable? = cause
        while (current != null && chain.size < MAX_CAUSE_DEPTH && chain.none { it === current }) {
            chain += current
            current = current.cause
        }
        return chain
    }

    private const val MAX_CAUSE_DEPTH = 20

    private val CORRUPTION_MARKERS = listOf(
        "file is not a database",
        "file is encrypted or is not a database",
        "database disk image is malformed",
        "sqlite_corrupt",
        "sqlite_notadb",
        "database corruption",
    )
    private val KEY_MARKERS = listOf(
        "keystore",
        "key store",
        "key permanently invalidated",
        "invalidkeyexception",
        "aeadbadtag",
        "unable to decrypt",
        "user not authenticated",
        "operation requires authentication",
    )
    private val MIGRATION_MARKERS = listOf(
        "migration didn't properly handle",
        "migration from",
        "was required but not found",
        "migration not found",
        "room cannot verify the data integrity",
    )
}

internal object Hex {
    fun encode(bytes: ByteArray): String = buildString(bytes.size * 2) {
        bytes.forEach { byte ->
            val value = byte.toInt() and 0xFF
            append(HEX_DIGITS[value ushr 4])
            append(HEX_DIGITS[value and 0x0F])
        }
    }

    fun decode(value: String): ByteArray? {
        if (value.length % 2 != 0) return null
        val result = ByteArray(value.length / 2)
        for (index in result.indices) {
            val high = value[index * 2].digitToIntOrNull(16) ?: return null
            val low = value[index * 2 + 1].digitToIntOrNull(16) ?: return null
            result[index] = ((high shl 4) or low).toByte()
        }
        return result
    }

    private const val HEX_DIGITS = "0123456789abcdef"
}
