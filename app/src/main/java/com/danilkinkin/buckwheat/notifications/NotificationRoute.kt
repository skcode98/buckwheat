package com.danilkinkin.buckwheat.notifications

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.danilkinkin.buckwheat.MainActivity

// One deep-link contract shared by every notification and the detail sheet that opens
// from it. A notification tap used to start MainActivity with no payload, which
// dropped the user on the home screen with no idea what the notification was about.
// Now each notification carries a small self-describing payload (kind, title, full
// text, optional detail rows and one follow-up sheet) and MainActivity opens the
// matching detail page instead.
object NotificationRoute {
    const val EXTRA_OPEN_NOTIFICATION = "open_notification"
    const val EXTRA_KIND = "notification_kind"
    const val EXTRA_TITLE = "notification_title"
    const val EXTRA_TEXT = "notification_text"
    const val EXTRA_ACTION_SHEET = "notification_action_sheet"
    const val EXTRA_DETAIL_LABELS = "notification_detail_labels"
    const val EXTRA_DETAIL_VALUES = "notification_detail_values"

    // The kind decides the icon and the tone of the detail page. It is deliberately
    // coarse: anything new that does not fit falls back to GENERIC.
    enum class Kind {
        OVERSPENDING,
        DAILY_REMINDER,
        ON_TRACK,
        RECURRING_DUE,
        GOAL_PROGRESS,
        CATEGORY_CAP,
        BUDGET_ALERT,
        SPEND_DIGEST,
        PERIOD_FINISH,
        AUTO_EXPORT,
        PENDING_CAPTURE,
        AI_RESULT,
        AI_INSIGHT,
        MODEL_DOWNLOAD,
        VOICE_RESULT,
        GENERIC,
    }

    data class Payload(
        val kind: Kind,
        val title: String,
        val text: String,
        val details: List<Pair<String, String>> = emptyList(),
        val actionSheet: String? = null,
    )

    fun payload(
        kind: Kind,
        title: String,
        text: String,
        details: List<Pair<String, String>> = emptyList(),
        actionSheet: String? = null,
    ): Payload = Payload(kind, title, text, details, actionSheet)

    fun openIntent(context: Context, payload: Payload): Intent =
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_NOTIFICATION, true)
            putExtra(EXTRA_KIND, payload.kind.name)
            putExtra(EXTRA_TITLE, payload.title)
            putExtra(EXTRA_TEXT, payload.text)
            putExtra(EXTRA_ACTION_SHEET, payload.actionSheet)
            putStringArrayListExtra(
                EXTRA_DETAIL_LABELS,
                ArrayList(payload.details.map { it.first }),
            )
            putStringArrayListExtra(
                EXTRA_DETAIL_VALUES,
                ArrayList(payload.details.map { it.second }),
            )
        }

    fun pendingIntent(
        context: Context,
        requestCode: Int,
        payload: Payload,
    ): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        openIntent(context, payload),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun fromIntent(intent: Intent?): Payload? {
        if (intent?.getBooleanExtra(EXTRA_OPEN_NOTIFICATION, false) != true) return null
        val kind = intent.getStringExtra(EXTRA_KIND)
            ?.let { raw -> Kind.entries.firstOrNull { it.name == raw } }
            ?: Kind.GENERIC
        val labels = intent.getStringArrayListExtra(EXTRA_DETAIL_LABELS).orEmpty()
        val values = intent.getStringArrayListExtra(EXTRA_DETAIL_VALUES).orEmpty()
        return Payload(
            kind = kind,
            title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
            text = intent.getStringExtra(EXTRA_TEXT).orEmpty(),
            details = labels.zip(values),
            actionSheet = intent.getStringExtra(EXTRA_ACTION_SHEET),
        )
    }

    // Removes every routing extra so a configuration change or a re-delivered intent
    // does not reopen the sheet the user already dismissed.
    fun clear(intent: Intent) {
        intent.removeExtra(EXTRA_OPEN_NOTIFICATION)
        intent.removeExtra(EXTRA_KIND)
        intent.removeExtra(EXTRA_TITLE)
        intent.removeExtra(EXTRA_TEXT)
        intent.removeExtra(EXTRA_ACTION_SHEET)
        intent.removeExtra(EXTRA_DETAIL_LABELS)
        intent.removeExtra(EXTRA_DETAIL_VALUES)
    }
}
