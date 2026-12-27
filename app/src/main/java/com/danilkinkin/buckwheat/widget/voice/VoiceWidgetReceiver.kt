package com.danilkinkin.buckwheat.widget.voice

import android.content.Context
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.widget.RemoteViews
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.widget.WidgetIntents
import com.danilkinkin.buckwheat.widget.WidgetReceiver
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class VoiceWidgetReceiver : WidgetReceiver() {
    companion object {
        fun requestUpdateData(context: Context) {
            requestUpdateData(context, VoiceWidgetReceiver::class.java)
        }
    }

    override val glanceAppWidget = VoiceWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { showVoiceFallback(context, it) }
        super.onUpdate(context, appWidgetManager, appWidgetIds)
    }
}

// Keep both actions available even if a launcher rejects the richer Glance layout.
internal fun showVoiceFallback(context: Context, id: Int) {
    AppWidgetManager.getInstance(context).updateAppWidget(id, voiceFallbackViews(context, id))
}

internal fun voiceFallbackViews(context: Context, id: Int): RemoteViews {
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    val views = RemoteViews(context.packageName, R.layout.voice_widget_fallback)
    views.setOnClickPendingIntent(R.id.voice_open, PendingIntent.getActivity(
        context, id, WidgetIntents.openAnalytics(context).setAction("buckwheat.widget.voice.open"), flags))
    views.setOnClickPendingIntent(R.id.voice_record, PendingIntent.getBroadcast(
        context, id, Intent(context, VoiceTapReceiver::class.java), flags))
    return views
}
