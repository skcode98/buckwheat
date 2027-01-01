package com.danilkinkin.buckwheat.widget.minimal

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceComposable
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.preview.ExperimentalGlancePreviewApi
import androidx.glance.preview.Preview
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.danilkinkin.buckwheat.MainActivity
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.widget.CanvasText
import com.danilkinkin.buckwheat.widget.LocalAccentColor
import com.danilkinkin.buckwheat.widget.LocalContentColor
import com.danilkinkin.buckwheat.widget.WidgetReceiver
import com.danilkinkin.buckwheat.widget.WidgetSizeClass
import com.danilkinkin.buckwheat.widget.widgetSizeClass
import com.danilkinkin.buckwheat.widget.widgetCornerRadius

@Composable
@GlanceComposable
fun MinimalWidgetContent() {
    val size = LocalSize.current
    val sizeClass = widgetSizeClass(size)
    val context = LocalContext.current
    val intent = Intent(context, MainActivity::class.java)

    val prefs = currentState<Preferences>()
    val stateBudget = WidgetReceiver.StateBudget.valueOf(
        prefs[WidgetReceiver.stateBudgetPreferenceKey]
            ?: WidgetReceiver.StateBudget.NOT_SET.name
    )
    val stateSet = stateBudget !== WidgetReceiver.StateBudget.NOT_SET &&
        stateBudget !== WidgetReceiver.StateBudget.END_PERIOD

    CompositionLocalProvider(
        LocalContentColor provides GlanceTheme.colors.onSurface,
        LocalAccentColor provides GlanceTheme.colors.primary,
    ) {
        Box(
            modifier = GlanceModifier
                .cornerRadius(widgetCornerRadius(sizeClass, size))
                .fillMaxSize()
                .background(ImageProvider(R.drawable.minimal_widget_preview_background))
                .clickable(actionStartActivity(intent)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = GlanceModifier.padding(
                    horizontal = when (sizeClass) {
                        WidgetSizeClass.TINY -> 6.dp
                        WidgetSizeClass.PILL -> 10.dp
                        else -> 14.dp
                    },
                    vertical = 8.dp,
                ),
                horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                if (stateSet) {
                    Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                        if (sizeClass != WidgetSizeClass.TINY) {
                            CanvasText(
                                modifier = GlanceModifier.padding(end = 6.dp),
                                text = context.resources.getString(
                                    if (sizeClass.isWide) R.string.add_spent else R.string.add_spent_short
                                ),
                                style = TextStyle(
                                    color = LocalContentColor.current,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = if (sizeClass.isWide) 20.sp else 16.sp,
                                ),
                            )
                        }

                        MinimalAddIcon(
                            size = when (sizeClass) {
                                WidgetSizeClass.TINY -> 28.dp
                                WidgetSizeClass.PILL -> 22.dp
                                else -> 28.dp
                            },
                            color = LocalContentColor.current,
                        )
                    }
                } else {
                    if (sizeClass != WidgetSizeClass.TINY) {
                        CanvasText(
                            text = context.resources.getString(
                                if (stateBudget === WidgetReceiver.StateBudget.NOT_SET) {
                                    R.string.budget_not_set
                                } else {
                                    R.string.finish_period_title
                                }
                            ),
                            style = TextStyle(
                                color = LocalContentColor.current,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (sizeClass.isWide) 18.sp else 14.sp,
                            ),
                        )
                    }

                    Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                        if (sizeClass != WidgetSizeClass.TINY) {
                            CanvasText(
                                modifier = GlanceModifier.padding(end = 4.dp),
                                text = context.resources.getString(R.string.set_period_title),
                                style = TextStyle(
                                    color = GlanceTheme.colors.primary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (sizeClass.isWide) 14.sp else 12.sp,
                                ),
                            )
                        }
                        MinimalArrowIcon(
                            size = if (sizeClass == WidgetSizeClass.TINY) 28.dp else 16.dp,
                            color = GlanceTheme.colors.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
@GlanceComposable
private fun MinimalAddIcon(size: Dp, color: ColorProvider) {
    val context = LocalContext.current
    val drawable = ResourcesCompat.getDrawable(context.resources, R.drawable.ic_add, null) ?: return
    Image(
        modifier = GlanceModifier.size(size),
        provider = ImageProvider(drawable.toBitmap()),
        colorFilter = ColorFilter.tint(color),
        contentDescription = null,
    )
}

@Composable
@GlanceComposable
private fun MinimalArrowIcon(size: Dp, color: ColorProvider) {
    val context = LocalContext.current
    val drawable = ResourcesCompat.getDrawable(
        context.resources,
        R.drawable.ic_arrow_forward,
        null,
    ) ?: return
    Image(
        modifier = GlanceModifier.size(size),
        provider = ImageProvider(drawable.toBitmap()),
        colorFilter = ColorFilter.tint(color),
        contentDescription = null,
    )
}

@OptIn(ExperimentalGlancePreviewApi::class)
@Preview(400, 300)
@Composable
@GlanceComposable
private fun Preview() {
    GlanceTheme {
        MinimalWidgetContent()
    }
}
