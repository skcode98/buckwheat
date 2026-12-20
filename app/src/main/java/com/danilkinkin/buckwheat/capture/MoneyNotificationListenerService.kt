package com.danilkinkin.buckwheat.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.danilkinkin.buckwheat.di.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * Notification listener for auto-capture. Inert unless both user-controlled gates pass:
 * 1. the central "Auto-capture payments" toggle in settings (off by default), and
 * 2. notification-listener access granted in system settings (without it the system
 *    never calls [onNotificationPosted]).
 *
 * Privacy order of operations: the toggle is checked BEFORE any notification text is
 * extracted; then a cheap money-cue prefilter drops unrelated notifications; only
 * related ones reach [CaptureIngestor], which re-checks the toggle and parses in
 * memory. Raw text is never stored or logged — only parsed amount/merchant/type land
 * in `pending_captures`, pending explicit confirmation. No SMS permission is used
 * (Google Play restricts RECEIVE_SMS); bank alerts arrive as notifications.
 */
@AndroidEntryPoint
class MoneyNotificationListenerService : NotificationListenerService() {

    @Inject lateinit var captureIngestor: CaptureIngestor
    @Inject lateinit var settingsRepository: SettingsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        if (posted.packageName == packageName) return
        if (!posted.isClearable) return
        if ((posted.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (!CaptureSourcePolicy.isKnownFinanceSource(posted.packageName)) return

        scope.launch {
            // Central master toggle first: with it off, no text is even extracted.
            if (!settingsRepository.isNotificationAutoCaptureEnabled().first()) return@launch

            val notification: Notification = posted.notification ?: return@launch
            val extras = notification.extras ?: return@launch
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            // Collect every text slot, including EXTRA_INFO_TEXT, instead of a fixed
            // priority chain: some banks put the amount only in bigText/infoText.
            val candidates = listOf(
                Notification.EXTRA_TEXT,
                Notification.EXTRA_BIG_TEXT,
                Notification.EXTRA_SUB_TEXT,
                Notification.EXTRA_INFO_TEXT,
            )
                .mapNotNull { extras.getCharSequence(it)?.toString()?.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            if (title.isBlank() && candidates.isEmpty()) return@launch

            // Related check happens AFTER candidate collection so an infoText-only
            // amount is not dropped. The parser stays authoritative.
            val probe = (title + " " + candidates.joinToString(" ")).lowercase(Locale.ROOT)
            if (MONEY_CUES.none { it in probe }) return@launch

            captureIngestor.ingest(
                context = applicationContext,
                packageName = posted.packageName,
                title = title,
                texts = candidates,
                detectedAtEpochMillis = posted.postTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
                // Opaque platform key: only stored on metadata-only rejection rows.
                notificationKey = posted.key,
            )
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        // Cheap related-notification prefilter. The parser stays authoritative
        // (it also rejects OTP/CVV/card/PIN texts before any amount scan).
        val MONEY_CUES = listOf(
            "₹", "$", "€", "£", "rs.", "rs ", "inr", "usd", "eur", "gbp",
            "debit", "credit", "spent", "paid", "payment", "sent", "refund",
            "salary", "transfer", "balance", "withdraw",
        )
    }
}
