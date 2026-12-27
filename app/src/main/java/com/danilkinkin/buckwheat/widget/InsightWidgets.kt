package com.danilkinkin.buckwheat.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.state.PreferencesGlanceStateDefinition
import dagger.hilt.android.AndroidEntryPoint

abstract class InsightWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { GlanceTheme { WidgetTile() } }
    }
}

class SafeWidget : InsightWidget()

@AndroidEntryPoint
class SafeReceiver : WidgetReceiver() {
    override val glanceAppWidget = SafeWidget()
}

class QuickWidget : InsightWidget()

@AndroidEntryPoint
class QuickReceiver : WidgetReceiver() {
    override val glanceAppWidget = QuickWidget()
}

class WeeklyWidget : InsightWidget()

@AndroidEntryPoint
class WeeklyReceiver : WidgetReceiver() {
    override val glanceAppWidget = WeeklyWidget()
}

class UpcomingWidget : InsightWidget()

@AndroidEntryPoint
class UpcomingReceiver : WidgetReceiver() {
    override val glanceAppWidget = UpcomingWidget()
}

class SavingsWidget : InsightWidget()

@AndroidEntryPoint
class SavingsReceiver : WidgetReceiver() {
    override val glanceAppWidget = SavingsWidget()
}

class LeftoverWidget : InsightWidget()

@AndroidEntryPoint
class LeftoverReceiver : WidgetReceiver() {
    override val glanceAppWidget = LeftoverWidget()
}

class DashboardWidget : InsightWidget()

@AndroidEntryPoint
class DashboardReceiver : WidgetReceiver() {
    override val glanceAppWidget = DashboardWidget()
}
