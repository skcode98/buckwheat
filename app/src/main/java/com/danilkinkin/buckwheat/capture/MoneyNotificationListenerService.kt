package com.danilkinkin.buckwheat.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.dao.PendingCaptureDao
import com.danilkinkin.buckwheat.data.entities.PendingCapture
import com.danilkinkin.buckwheat.di.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Notification listener for auto-capture (Item 1). Inert unless BOTH gates pass:
 * 1. the user enabled "notification auto-capture" in app settings (off by default), and
 * 2. the user granted notification-listener access in system settings (without this the
 *    system never calls [onNotificationPosted]).
 *
 * Raw notification text is parsed in memory only and never stored or logged; only the
 * parsed amount/merchant/type land in `pending_captures`, pending explicit confirmation.
 */
@AndroidEntryPoint
class MoneyNotificationListenerService : NotificationListenerService() {

    @Inject lateinit var pendingCaptureDao: PendingCaptureDao
    @Inject lateinit var accountDao: AccountDao
    @Inject lateinit var settingsRepository: SettingsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        if (posted.packageName == packageName) return
        val notification: Notification = posted.notification ?: return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
            .orEmpty()
        if (title.isBlank() && text.isBlank()) return

        scope.launch {
            if (!settingsRepository.isNotificationAutoCaptureEnabled().first()) return@launch
            val detectedAt = System.currentTimeMillis()
            val parsed = MoneyNotificationParser.parse(
                packageName = posted.packageName,
                title = title,
                text = text,
                detectedAtEpochMillis = detectedAt,
            ) ?: return@launch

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
                    packageName = posted.packageName,
                    amount = parsed.amount,
                    type = parsed.type,
                    merchant = parsed.merchant,
                    currencyCode = parsed.currencyCode,
                    detectedAt = java.util.Date(detectedAt),
                    dedupKey = parsed.dedupKey,
                    accountId = matchedAccountId,
                ),
            )
            if (inserted != -1L) {
                PendingCaptureNotifier.notify(applicationContext, parsed.amount, parsed.merchant)
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
