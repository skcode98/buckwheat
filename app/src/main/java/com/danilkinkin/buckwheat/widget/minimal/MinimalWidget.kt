package com.danilkinkin.buckwheat.widget.minimal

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

class MinimalWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    companion object {
        // Canonical launcher sizes spanning the provider min..max range (see
        // minimal_app_widget_provider.xml). The widget is one row high; only width varies.
        val tinyMode = DpSize(70.dp, 70.dp)      // 1x1
        val pillMode = DpSize(150.dp, 70.dp)     // 2x1
        val widePillMode = DpSize(320.dp, 70.dp) // 4x1
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(tinyMode, pillMode, widePillMode)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                Box(GlanceModifier.appWidgetBackground().cornerRadius(48.dp)){
                    MinimalWidgetContent()
                }
            }
        }
    }
}

