package com.danilkinkin.buckwheat.notifications

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.settings.AGENT_CHAT_SHEET
import com.danilkinkin.buckwheat.agent.settings.LOCAL_AI_SETTINGS_SHEET
import com.danilkinkin.buckwheat.agent.settings.plainMarkdownLite
import com.danilkinkin.buckwheat.island.DynamicIslandController
import com.danilkinkin.buckwheat.island.DynamicIslandTone

// Background results from the on-device AI: an answer that finished while the chat is
// not on screen, and a model download that completed or failed outside the settings
// screen. Taps open the notification detail page, which links to the matching sheet.
object LocalAiNotifier {
    const val CHANNEL_ID = "local_ai"
    const val NOTIFICATION_ID_ANSWER = NotificationIds.LOCAL_AI_ANSWER
    const val NOTIFICATION_ID_MODEL = NotificationIds.LOCAL_AI_MODEL
    private const val PREVIEW_CHARS = 160

    fun notifyAnswerReady(context: Context, answer: String, publishIsland: Boolean = true) {
        if (answer.isBlank()) return
        post(
            context = context,
            notificationId = NOTIFICATION_ID_ANSWER,
            payload = NotificationRoute.payload(
                kind = NotificationRoute.Kind.AI_RESULT,
                title = context.getString(R.string.local_ai_answer_title),
                // System surfaces cannot render markdown spans: ship plain text.
                text = plainMarkdownLite(answer),
                actionSheet = AGENT_CHAT_SHEET,
            ),
            preview = notificationPreview(answer),
            tone = DynamicIslandTone.SUCCESS,
            publishIsland = publishIsland,
        )
    }

    fun notifyModelDownloaded(context: Context, modelName: String, bytes: Long) {
        post(
            context = context,
            notificationId = NOTIFICATION_ID_MODEL,
            payload = NotificationRoute.payload(
                kind = NotificationRoute.Kind.MODEL_DOWNLOAD,
                title = context.getString(R.string.local_ai_model_ready_title),
                text = context.getString(R.string.local_ai_model_ready_text, modelName),
                details = listOfNotNull(
                    context.getString(R.string.notification_detail_model) to modelName,
                    bytes.takeIf { it > 0 }?.let { size ->
                        context.getString(R.string.notification_detail_size) to
                            Formatter.formatFileSize(context, size)
                    },
                ),
                actionSheet = LOCAL_AI_SETTINGS_SHEET,
            ),
            tone = DynamicIslandTone.SUCCESS,
        )
    }

    fun notifyModelDownloadFailed(context: Context, modelName: String, reason: String) {
        post(
            context = context,
            notificationId = NOTIFICATION_ID_MODEL,
            payload = NotificationRoute.payload(
                kind = NotificationRoute.Kind.MODEL_DOWNLOAD,
                title = context.getString(R.string.local_ai_model_failed_title),
                text = reason,
                details = listOf(context.getString(R.string.notification_detail_model) to modelName),
                actionSheet = LOCAL_AI_SETTINGS_SHEET,
            ),
            preview = reason,
            tone = DynamicIslandTone.ERROR,
        )
    }

    // The engine can fail to load (missing native library, out of memory, corrupt file)
    // after a download looked fine. Tapping opens the local AI settings to retry or pick
    // another model, instead of leaving the chat banner as the only clue.
    fun notifyModelLoadFailed(context: Context, modelName: String, reason: String) {
        post(
            context = context,
            notificationId = NOTIFICATION_ID_MODEL,
            payload = NotificationRoute.payload(
                kind = NotificationRoute.Kind.MODEL_DOWNLOAD,
                title = context.getString(R.string.local_ai_model_load_failed_title),
                text = reason,
                details = listOf(context.getString(R.string.notification_detail_model) to modelName),
                actionSheet = LOCAL_AI_SETTINGS_SHEET,
            ),
            preview = reason,
            tone = DynamicIslandTone.ERROR,
        )
    }

    // Android 13+ silently drops notifications without the runtime permission; the
    // background workers have no UI to ask for it, so they just skip quietly.
    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

    // One-line notification preview: markdown stripped, whitespace collapsed, and
    // truncation at the last word boundary inside the limit — never mid-word/number.
    internal fun notificationPreview(text: String, maxChars: Int = PREVIEW_CHARS): String {
        val oneLine = plainMarkdownLite(text).replace(Regex("\\s+"), " ").trim()
        if (oneLine.length <= maxChars) return oneLine
        val boundary = oneLine.lastIndexOf(' ', maxChars)
        val cut = if (boundary > 0) boundary else maxChars
        return oneLine.take(cut).trimEnd() + "…"
    }

    private fun post(
        context: Context,
        notificationId: Int,
        payload: NotificationRoute.Payload,
        preview: String = payload.text,
        tone: DynamicIslandTone = DynamicIslandTone.INFO,
        publishIsland: Boolean = true,
    ) {
        // Island feedback is in-app only, so it must not depend on notification permission.
        if (publishIsland) {
            DynamicIslandController.publish(context, payload, tone)
        }
        if (!canPost(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(payload.title)
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setContentIntent(NotificationRoute.pendingIntent(context, notificationId, payload))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }
}
