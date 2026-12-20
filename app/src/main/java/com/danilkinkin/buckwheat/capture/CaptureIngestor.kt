package com.danilkinkin.buckwheat.capture

import android.content.Context
import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.dao.PendingCaptureDao
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import com.danilkinkin.buckwheat.data.entities.toTransactionType
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.parser.MoneyNotificationParser
import kotlinx.coroutines.flow.first
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ingest path for notification auto-capture. Gates in order: central user toggle
 * (re-checked here even though the listener checks it first) then the parser, which
 * rejects OTP/CVV/card/PIN texts. Raw text is used in memory only and never stored —
 * only parsed amount/merchant/type land in `pending_captures`.
 */
@Singleton
class CaptureIngestor @Inject constructor(
    private val pendingCaptureDao: PendingCaptureDao,
    private val accountDao: AccountDao,
    private val settingsRepository: SettingsRepository,
) {

    /** @return true when a new pending capture was stored (duplicate alerts return false). */
    suspend fun ingest(
        context: Context,
        packageName: String,
        title: String,
        text: String,
        detectedAtEpochMillis: Long,
    ): Boolean = ingest(context, packageName, title, listOf(text), detectedAtEpochMillis)

    /**
     * Candidate-based ingest: each text slot is parsed and the highest-confidence result
     * wins (a promotional bigText must not beat the real amount in text). Raw candidates
     * stay in memory.
     *
     * @return true when a new pending capture was stored (duplicate alerts return false).
     */
    suspend fun ingest(
        context: Context,
        packageName: String,
        title: String,
        texts: List<String>,
        detectedAtEpochMillis: Long,
    ): Boolean {
        if (!settingsRepository.isNotificationAutoCaptureEnabled().first()) return false
        val knownSource = CaptureSourcePolicy.isKnownFinanceSource(packageName)
        val parsed = texts.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .mapNotNull { candidate ->
                MoneyNotificationParser.parse(
                    packageName = packageName,
                    title = title,
                    text = candidate,
                    detectedAtEpochMillis = detectedAtEpochMillis,
                    knownSource = knownSource,
                )
            }
            .maxByOrNull { it.confidence } ?: return false

        // Semantic dedup: same amount+type+merchant in a tight window is the same bank alert reposted
        // (listener reconnect / summary+text duplicate / minute-bucket edge). Raw text is not stored.
        val normalizedMerchant = parsed.merchant.trim().lowercase(Locale.ROOT)
        val recentSame = pendingCaptureDao.countRecentSameAmountMerchant(
            packageName = packageName,
            type = parsed.type.toTransactionType(),
            amount = parsed.amount,
            merchantLower = normalizedMerchant,
            fromEpochMillis = detectedAtEpochMillis - SEMANTIC_DEDUP_WINDOW_MS,
            toEpochMillis = detectedAtEpochMillis + SEMANTIC_DEDUP_WINDOW_MS,
        )
        if (recentSame > 0) return false

        // Single-account mode: no auto-matching (captures confirm to the default account).
        val matchedAccountId = if (settingsRepository.isMultiAccountEnabled().first()) {
            parsed.accountHintDigits?.let { hint ->
                accountDao.getAllNow()
                    .firstOrNull { !it.archived && it.last4Digits.isNotBlank() && it.last4Digits == hint }
                    ?.id
            }
        } else {
            null
        }

        val inserted = pendingCaptureDao.insert(
            PendingCapture(
                packageName = packageName,
                amount = parsed.amount,
                type = parsed.type.toTransactionType(),
                merchant = parsed.merchant,
                currencyCode = parsed.currencyCode,
                detectedAt = Date(detectedAtEpochMillis),
                dedupKey = parsed.dedupKey,
                accountId = matchedAccountId,
            ),
        )
        val stored = inserted != -1L
        if (stored) {
            PendingCaptureNotifier.notify(context, parsed.amount, parsed.merchant)
        }
        return stored
    }

    private companion object {
        const val SEMANTIC_DEDUP_WINDOW_MS = 2L * 60L * 1000L
    }
}
