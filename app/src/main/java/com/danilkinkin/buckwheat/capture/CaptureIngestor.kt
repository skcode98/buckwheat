package com.danilkinkin.buckwheat.capture

import android.content.Context
import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.dao.CaptureRejectionDao
import com.danilkinkin.buckwheat.data.dao.PendingCaptureDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.CaptureRejection
import com.danilkinkin.buckwheat.data.entities.CaptureStatus
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransactionType
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.parser.CaptureOutcome
import com.danilkinkin.buckwheat.parser.MoneyDirection
import com.danilkinkin.buckwheat.parser.MoneyNotificationParser
import com.danilkinkin.buckwheat.parser.ParsedCapture
import com.danilkinkin.buckwheat.parser.dedup.CaptureFingerprint
import com.danilkinkin.buckwheat.parser.dedup.MatchCandidate
import kotlinx.coroutines.flow.first
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Ingest path for notification auto-capture (F2 hybrid dedup, F3 evidence lifecycle).
 * Gates in order: central user toggle (re-checked here even though the listener checks
 * it first) then the parser, which rejects OTP/CVV/card/PIN texts.
 *
 * Raw text is used in memory only and never stored: rows keep the parsed fields, a
 * one-way HMAC fingerprint and a timestamp-free dedup key. Duplicate handling is
 * tombstone-first (a resolved row never resurfaces), reference-window aware (the same
 * UPI payment enriches one row) and fuzzy-matched against recent transactions without
 * ever deleting a money record.
 */
@Singleton
class CaptureIngestor @Inject constructor(
    private val pendingCaptureDao: PendingCaptureDao,
    private val accountDao: AccountDao,
    private val settingsRepository: SettingsRepository,
    // Optional only so pure capture tests can construct the ingestor without a database;
    // Hilt always provides both in production.
    private val transactionDao: TransactionDao? = null,
    private val captureRejectionDao: CaptureRejectionDao? = null,
) {

    /** @return true when a new pending capture was stored (duplicates return false). */
    suspend fun ingest(
        context: Context,
        packageName: String,
        title: String,
        text: String,
        detectedAtEpochMillis: Long,
        notificationKey: String? = null,
    ): Boolean = ingest(
        context = context,
        packageName = packageName,
        title = title,
        texts = listOf(text),
        detectedAtEpochMillis = detectedAtEpochMillis,
        notificationKey = notificationKey,
    )

    /**
     * Candidate-based ingest: each text slot is classified and the highest-confidence
     * capture wins (a promotional bigText must not beat the real amount in text). Raw
     * candidates stay in memory.
     *
     * @param notificationKey opaque platform key, stored only on rejection rows.
     * @return true when a new pending capture was stored (duplicates return false).
     */
    suspend fun ingest(
        context: Context,
        packageName: String,
        title: String,
        texts: List<String>,
        detectedAtEpochMillis: Long,
        notificationKey: String? = null,
    ): Boolean {
        if (!settingsRepository.isNotificationAutoCaptureEnabled().first()) return false
        val knownSource = CaptureSourcePolicy.isKnownFinanceSource(packageName)

        val outcomes = texts.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .map { candidate ->
                candidate to MoneyNotificationParser.classify(
                    packageName = packageName,
                    title = title,
                    text = candidate,
                    detectedAtEpochMillis = detectedAtEpochMillis,
                    knownSource = knownSource,
                )
            }
            .toList()

        val winner = outcomes
            .mapNotNull { (text, outcome) ->
                (outcome as? CaptureOutcome.Parsed)?.let { text to it.capture }
            }
            .maxByOrNull { (_, capture) -> capture.confidence }
            ?: run {
                persistRejection(packageName, outcomes.map { it.second }, detectedAtEpochMillis, notificationKey)
                return false
            }
        val (winningText, parsed) = winner
        val type = parsed.type.toTransactionType()

        // One-way identity: HMAC of the winning text with a per-install salt. Without a
        // salt (storage failure) fall back to the parser's timestamp-bucketed key.
        val fingerprint = CaptureFingerprint.bodyFingerprint(
            salt = settingsRepository.getOrCreateCaptureFingerprintSalt(),
            text = winningText,
        )
        val dedupKey = if (fingerprint != null) {
            CaptureFingerprint.stableDedupKey(
                packageName = packageName,
                amount = parsed.amount,
                type = parsed.type,
                merchant = parsed.merchant,
                bodyFingerprint = fingerprint,
            )
        } else {
            parsed.dedupKey
        }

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

        // Strong signal: same UPI/UTR reference, type and amount within ±3 min is the same
        // payment seen twice (two apps, or a repost with a different body). Keep one row
        // and enrich it with the better copy instead of inserting a worse duplicate.
        val reference = parsed.reference
        if (reference != null) {
            val existing = pendingCaptureDao.findRecentByReference(
                reference = reference,
                type = type,
                amount = parsed.amount,
                fromEpochMillis = detectedAtEpochMillis - REFERENCE_WINDOW_MS,
                toEpochMillis = detectedAtEpochMillis + REFERENCE_WINDOW_MS,
            )
            if (existing != null) {
                keepBetterCopy(existing, parsed, matchedAccountId, detectedAtEpochMillis)
                return false
            }
        }

        // Secondary semantic guard: same amount+type+merchant in a tight window is the same
        // bank alert reposted with a changed body. Raw text is not stored.
        val normalizedMerchant = parsed.merchant.trim().lowercase(Locale.ROOT)
        val recentSame = pendingCaptureDao.countRecentSameAmountMerchant(
            packageName = packageName,
            type = type,
            amount = parsed.amount,
            merchantLower = normalizedMerchant,
            fromEpochMillis = detectedAtEpochMillis - SEMANTIC_DEDUP_WINDOW_MS,
            toEpochMillis = detectedAtEpochMillis + SEMANTIC_DEDUP_WINDOW_MS,
        )
        if (recentSame > 0) return false

        // The stable key is timestamp-free on purpose. An open row holding it inside the
        // repost window is the same alert; outside the window it is a genuinely new
        // payment with an identical body (two identical coffees), so the key is
        // qualified with the detection time instead of being silently collapsed by the
        // unique index. Terminal rows stay tombstones: repost counter only.
        val existingForKey = pendingCaptureDao.findByDedupKey(dedupKey)
        val storedDedupKey = when {
            existingForKey == null -> dedupKey
            CaptureDedupPolicy.isTerminal(existingForKey.status) -> {
                pendingCaptureDao.incrementRepostCount(existingForKey.id)
                return false
            }
            abs(detectedAtEpochMillis - existingForKey.detectedAt.time) <= SEMANTIC_DEDUP_WINDOW_MS ->
                return false
            else -> "$dedupKey@$detectedAtEpochMillis"
        }

        val capture = PendingCapture(
            packageName = packageName,
            amount = parsed.amount,
            type = type,
            merchant = parsed.merchant,
            currencyCode = parsed.currencyCode,
            detectedAt = Date(detectedAtEpochMillis),
            dedupKey = storedDedupKey,
            accountId = matchedAccountId,
            reference = reference,
            fingerprint = fingerprint,
        )
        val insertedId = pendingCaptureDao.insert(capture)
        if (insertedId == -1L) {
            // Unique key hit: either a live copy (reuse it silently) or a tombstone
            // (bump the repost counter; a dismissed/captured alert never resurfaces).
            val existing = pendingCaptureDao.findByDedupKey(storedDedupKey)
            if (existing != null && CaptureDedupPolicy.isTerminal(existing.status)) {
                pendingCaptureDao.incrementRepostCount(existing.id)
            }
            return false
        }
        capture.id = insertedId.toInt()

        // Fuzzy pass against real transactions: auto-link only on an equal reference,
        // otherwise flag for review. Nothing here deletes or edits a money record.
        when (val resolution = resolveDuplicate(parsed, matchedAccountId, detectedAtEpochMillis)) {
            is CaptureMatchResolution.Duplicate -> {
                pendingCaptureDao.markDuplicate(
                    id = capture.id,
                    transactionId = resolution.transactionId,
                    mergeScore = resolution.score,
                    resolvedAt = Date(),
                )
                return false
            }

            is CaptureMatchResolution.NeedsReview -> {
                pendingCaptureDao.updateMergeScore(capture.id, resolution.score)
                pendingCaptureDao.updateStatus(capture.id, CaptureStatus.NEEDS_REVIEW)
            }

            CaptureMatchResolution.None -> Unit
        }

        PendingCaptureNotifier.notify(context, parsed.amount, parsed.merchant)
        return true
    }

    /**
     * Same-reference repost: update the stored row when the incoming copy is better
     * (account hint > currency > longer merchant > earlier time), otherwise leave it.
     */
    private suspend fun keepBetterCopy(
        existing: PendingCapture,
        incoming: ParsedCapture,
        incomingAccountId: Long?,
        detectedAtEpochMillis: Long,
    ) {
        val existingCopy = CaptureDedupPolicy.CaptureCopy(
            hasAccountHint = existing.accountId != null,
            hasCurrency = existing.currencyCode != null,
            merchant = existing.merchant,
            detectedAtEpochMillis = existing.detectedAt.time,
        )
        val incomingCopy = CaptureDedupPolicy.CaptureCopy(
            hasAccountHint = incoming.accountHintDigits != null,
            hasCurrency = incoming.currencyCode != null,
            merchant = incoming.merchant,
            detectedAtEpochMillis = detectedAtEpochMillis,
        )
        if (!CaptureDedupPolicy.isIncomingBetter(existingCopy, incomingCopy)) return
        pendingCaptureDao.enrich(
            id = existing.id,
            merchant = incoming.merchant,
            accountId = incomingAccountId,
            currencyCode = incoming.currencyCode,
            reference = incoming.reference,
        )
    }

    /**
     * Metadata-only rejection inbox: package, curated reason, time and the opaque
     * notification key. Never text, title, body or fingerprint, and never anything for
     * OTP/secret notifications.
     */
    private suspend fun persistRejection(
        packageName: String,
        outcomes: List<CaptureOutcome>,
        detectedAtEpochMillis: Long,
        notificationKey: String?,
    ) {
        val dao = captureRejectionDao ?: return
        val reason = CaptureRejectionPolicy.reasonToPersist(
            outcomes.mapNotNull { (it as? CaptureOutcome.Rejected)?.reason },
        ) ?: return
        dao.insert(
            CaptureRejection(
                packageName = packageName,
                reason = reason.name,
                detectedAt = Date(detectedAtEpochMillis),
                notificationKey = notificationKey,
            ),
        )
    }

    /**
     * Scores the new capture against transactions within ±48 h. Auto-merge needs an
     * equal reference on both sides; Buckwheat transactions store no payment reference
     * yet, so in practice this can only flag review - which is the safe direction.
     */
    private suspend fun resolveDuplicate(
        parsed: ParsedCapture,
        matchedAccountId: Long?,
        detectedAtEpochMillis: Long,
    ): CaptureMatchResolution {
        val dao = transactionDao ?: return CaptureMatchResolution.None
        val transactions = dao.getAllNowInRange(
            detectedAtEpochMillis - MATCH_WINDOW_MS,
            detectedAtEpochMillis + MATCH_WINDOW_MS,
        )
        if (transactions.isEmpty()) return CaptureMatchResolution.None
        val accountsById = accountDao.getAllNow().associateBy { it.id }
        val incoming = MatchCandidate(
            amount = parsed.amount,
            direction = parsed.type,
            reference = parsed.reference,
            accountLast4 = parsed.accountHintDigits
                ?: matchedAccountId?.let { id -> accountsById[id]?.last4Digits?.takeIf { it.isNotBlank() } },
            epochMillis = detectedAtEpochMillis,
            merchant = parsed.merchant,
        )
        val candidates = transactions.mapNotNull { transaction ->
            val direction = transaction.type.toMoneyDirectionOrNull() ?: return@mapNotNull null
            transaction.uid to MatchCandidate(
                amount = transaction.value,
                direction = direction,
                // transactions store no payment reference in Buckwheat.
                reference = null,
                accountLast4 = transaction.accountId
                    ?.let { id -> accountsById[id]?.last4Digits }
                    ?.takeIf { it.isNotBlank() },
                epochMillis = transaction.date.time,
                merchant = transaction.comment,
            )
        }
        return CaptureMatchResolver.resolve(incoming, candidates)
    }

    private fun TransactionType.toMoneyDirectionOrNull(): MoneyDirection? = when (this) {
        TransactionType.SPENT -> MoneyDirection.SPENT
        TransactionType.INCOME -> MoneyDirection.INCOME
        TransactionType.TRANSFER, TransactionType.SET_DAILY_BUDGET -> null
    }

    private companion object {
        const val SEMANTIC_DEDUP_WINDOW_MS = 2L * 60L * 1000L
        const val REFERENCE_WINDOW_MS = 3L * 60L * 1000L
        const val MATCH_WINDOW_MS = 48L * 60L * 60L * 1000L
    }
}
