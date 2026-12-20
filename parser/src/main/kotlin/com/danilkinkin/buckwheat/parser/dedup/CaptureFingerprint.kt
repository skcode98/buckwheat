package com.danilkinkin.buckwheat.parser.dedup

import com.danilkinkin.buckwheat.parser.MoneyDirection
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Stable capture identity without storing text.
 *
 * The body fingerprint is an HMAC-SHA256 over normalized notification text with a
 * per-install salt, truncated to 16 hex chars. The salt makes the fingerprint useless
 * for dictionary-matching known bank templates; the text itself is never persisted.
 */
object CaptureFingerprint {

    /** Lowercase + collapse whitespace: reposts with cosmetic spacing diff match. */
    fun normalize(text: String): String =
        text.lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ").trim()

    /** @return 16 hex chars, or null when the salt is missing/blank. */
    fun bodyFingerprint(salt: ByteArray, text: String): String? {
        if (salt.isEmpty()) return null
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val digest = mac.doFinal(normalize(text).toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    /**
     * Timestamp-free key: a repost one minute later collides on purpose. The caller
     * pairs this with a time window/tombstone so two genuinely identical payments are
     * not silently collapsed.
     */
    fun stableDedupKey(
        packageName: String,
        amount: BigDecimal,
        type: MoneyDirection,
        merchant: String,
        bodyFingerprint: String,
    ): String {
        val payload = buildString {
            append(packageName).append('|')
            append(amount.toPlainString()).append('|')
            append(type.name).append('|')
            append(merchant.lowercase(Locale.ROOT).trim()).append('|')
            append(bodyFingerprint)
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
