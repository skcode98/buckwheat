package com.danilkinkin.buckwheat.widget

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * Coarse layout bucket shared by every Buckwheat home-screen widget.
 *
 * Launchers size widgets in cells (one cell is roughly 70dp), and the exact dp a widget
 * receives differs per launcher, density and grid. Widget content therefore must not compare
 * against one exact DpSize: it branches on these buckets and then lays out fluidly (weights,
 * fillMaxSize) so every size between the provider min and max renders without clipping.
 *
 * The buckets line up with the canonical sizes declared in each widget's SizeMode.Responsive
 * set (see ExtendWidget, MinimalWidget, VoiceWidget, CategoryWidget) and with the
 * targetCellWidth/Height values in the *_app_widget_provider.xml files.
 */
enum class WidgetSizeClass {
    /** 1x1 cell: icon-only affordance. */
    TINY,

    /** One row high, narrow: a compact pill. */
    PILL,

    /** One row high, wide: a full-width pill. */
    WIDE_PILL,

    /** Two rows high, narrow: a compact card. */
    CARD,

    /** Two rows high, wide: a wide card. */
    WIDE_CARD,

    /** Tall (three or more rows): a dashboard. */
    DASHBOARD;

    /** One row high, so only a single line of content fits. */
    val isPill: Boolean
        get() = this == PILL || this == WIDE_PILL

    /** Wide enough for a horizontal layout (about four launcher cells). */
    val isWide: Boolean
        get() = this == WIDE_PILL || this == WIDE_CARD || this == DASHBOARD

    /** Tall enough for stacked sections. */
    val isTall: Boolean
        get() = this == CARD || this == WIDE_CARD || this == DASHBOARD
}

/** Width below which layouts stack vertically instead of placing sections side by side. */
val WidgetNarrowWidth = 240.dp

/**
 * Corner radius of the widget surface: one-row pills (and the 1x1 square) are fully
 * rounded, cards and dashboards use the shared 16dp card radius. Keeps every widget's
 * chrome consistent instead of each one hardcoding its own value.
 */
fun widgetCornerRadius(sizeClass: WidgetSizeClass, size: DpSize): Dp =
    if (sizeClass.isPill || sizeClass == WidgetSizeClass.TINY) {
        minOf(size.width, size.height) / 2
    } else {
        16.dp
    }

/**
 * Maps the size Glance reports for a widget instance to its layout bucket.
 *
 * Thresholds are deliberately loose: a 1-row widget is 70-110dp tall on most launchers, a
 * 2-row one 130-170dp, and anything 240dp or taller has room for a dashboard.
 */
fun widgetSizeClass(size: DpSize): WidgetSizeClass = when {
    size.width < 100.dp && size.height < 100.dp -> WidgetSizeClass.TINY
    size.height < 120.dp ->
        if (size.width < WidgetNarrowWidth) WidgetSizeClass.PILL else WidgetSizeClass.WIDE_PILL
    size.height < 240.dp ->
        if (size.width < WidgetNarrowWidth) WidgetSizeClass.CARD else WidgetSizeClass.WIDE_CARD
    else -> WidgetSizeClass.DASHBOARD
}
