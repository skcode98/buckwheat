package com.danilkinkin.buckwheat.widget

import android.content.Context
import android.content.Intent
import com.danilkinkin.buckwheat.MainActivity

// Deep links from home-screen widgets into the app. Glance/RemoteViews cannot host real
// in-widget navigation, so the interaction a widget supports is a tap that starts
// MainActivity with one of these extras; MainActivity routes it to the matching sheet.
object WidgetIntents {
    const val EXTRA_ROUTE = "com.danilkinkin.buckwheat.extra.WIDGET_ROUTE"
    const val EXTRA_OPEN = "com.danilkinkin.buckwheat.extra.WIDGET_OPEN"
    const val OPEN_ANALYTICS = "analytics"

    fun openAnalytics(context: Context): Intent =
        Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN, OPEN_ANALYTICS)
}
