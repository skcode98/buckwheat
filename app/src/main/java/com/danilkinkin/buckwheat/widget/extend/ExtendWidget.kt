package com.danilkinkin.buckwheat.widget.extend

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Box
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition

class ExtendWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    companion object {
        // Canonical launcher sizes: every declared size must span the provider min..max
        // range (see extend_app_widget_provider.xml), otherwise Glance falls back to the
        // smallest one and the layout never adapts. Widths mirror a ~70dp cell grid.
        val tinyMode = DpSize(70.dp, 70.dp)         // 1x1
        val pillMode = DpSize(150.dp, 70.dp)        // 2x1
        val widePillMode = DpSize(320.dp, 70.dp)    // 4x1
        val cardMode = DpSize(150.dp, 150.dp)       // 2x2
        val wideCardMode = DpSize(320.dp, 150.dp)   // 4x2
        val tallCardMode = DpSize(150.dp, 320.dp)   // 2x4
        val dashboardMode = DpSize(320.dp, 320.dp)  // 4x4
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(tinyMode, pillMode, widePillMode, cardMode, wideCardMode, tallCardMode, dashboardMode)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                Box(GlanceModifier.appWidgetBackground().cornerRadius(32.dp)){
                    ExtendWidgetContent()
                }
            }
        }
    }
}