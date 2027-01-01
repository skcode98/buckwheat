package com.danilkinkin.buckwheat.widget.extend

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.TextUnit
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
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.preview.ExperimentalGlancePreviewApi
import androidx.glance.preview.Preview
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.danilkinkin.buckwheat.MainActivity
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.widget.CanvasText
import com.danilkinkin.buckwheat.widget.LocalAccentColor
import com.danilkinkin.buckwheat.widget.LocalContentColor
import com.danilkinkin.buckwheat.widget.WidgetProgressBar
import com.danilkinkin.buckwheat.widget.WidgetReceiver
import com.danilkinkin.buckwheat.widget.WidgetSizeClass
import com.danilkinkin.buckwheat.widget.WidgetNarrowWidth
import com.danilkinkin.buckwheat.widget.widgetSizeClass
import com.danilkinkin.buckwheat.widget.widgetCornerRadius
import java.math.BigDecimal
import kotlin.math.roundToInt

@Composable
@GlanceComposable
fun ExtendWidgetContent() {
    val size = LocalSize.current
    val sizeClass = widgetSizeClass(size)
    val context = LocalContext.current
    val intent = Intent(context, MainActivity::class.java)

    val prefs = currentState<Preferences>()
    val todayBudget = BigDecimal(prefs[WidgetReceiver.todayBudgetPreferenceKey] ?: "0")
    val currency = prefs[WidgetReceiver.currencyPreferenceKey]
    val stateBudget = WidgetReceiver.StateBudget.valueOf(
        prefs[WidgetReceiver.stateBudgetPreferenceKey]
            ?: WidgetReceiver.StateBudget.NOT_SET.name
    )
    val remainingFraction = (prefs[WidgetReceiver.spentPercentPreferenceKey] ?: 0f)
        .coerceIn(0f, 1f)

    // Same last-7-days series the receiver writes for every placed widget; used only by
    // the richer card/dashboard layouts for the daily-budget summary line.
    val series = prefs[WidgetReceiver.voiceChartSeriesPreferenceKey]
        ?.split(",")
        ?.mapNotNull { it.toBigDecimalOrNull() }
        ?: emptyList()
    val dailyBudget = prefs[WidgetReceiver.voiceDailyBudgetPreferenceKey]
        ?.toBigDecimalOrNull()
        ?: BigDecimal.ZERO
    val todaySpent = series.lastOrNull() ?: BigDecimal.ZERO
    val dailyRemaining = (dailyBudget - todaySpent).coerceAtLeast(BigDecimal.ZERO)

    CompositionLocalProvider(
        LocalContentColor provides GlanceTheme.colors.onSurface,
        LocalAccentColor provides GlanceTheme.colors.primary,
    ) {
        Box(
            modifier = GlanceModifier
                .cornerRadius(widgetCornerRadius(sizeClass, size))
                .fillMaxSize()
                .background(ImageProvider(R.drawable.extend_widget_background))
                .clickable(actionStartActivity(intent)),
        ) {
            when (sizeClass) {
                WidgetSizeClass.TINY,
                WidgetSizeClass.PILL,
                WidgetSizeClass.WIDE_PILL,
                -> ExtendPill(
                    context = context,
                    stateBudget = stateBudget,
                    todayBudget = todayBudget,
                    currency = currency,
                    remainingFraction = remainingFraction,
                    wide = sizeClass.isWide,
                    compact = sizeClass == WidgetSizeClass.TINY,
                )

                WidgetSizeClass.CARD,
                WidgetSizeClass.WIDE_CARD,
                -> ExtendCard(
                    context = context,
                    stateBudget = stateBudget,
                    todayBudget = todayBudget,
                    currency = currency,
                    remainingFraction = remainingFraction,
                    wide = sizeClass == WidgetSizeClass.WIDE_CARD,
                    dailyBudget = dailyBudget,
                )

                WidgetSizeClass.DASHBOARD -> ExtendDashboard(
                    context = context,
                    stateBudget = stateBudget,
                    todayBudget = todayBudget,
                    currency = currency,
                    remainingFraction = remainingFraction,
                    dailyBudget = dailyBudget,
                    todaySpent = todaySpent,
                    dailyRemaining = dailyRemaining,
                    narrow = size.width < WidgetNarrowWidth,
                )
            }
        }
    }
}

// One row high. The width decides what fits: a 2-cell pill keeps only the amount and the
// add affordance, a 4-cell pill adds the status caption and the remaining-budget bar.
@Composable
@GlanceComposable
private fun ExtendPill(
    context: Context,
    stateBudget: WidgetReceiver.StateBudget,
    todayBudget: BigDecimal,
    currency: String?,
    remainingFraction: Float,
    wide: Boolean,
    compact: Boolean = false,
) {
    val contentColor = LocalContentColor.current
    val accentColor = LocalAccentColor.current
    val stateSet = stateBudget.isSet()

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(
                horizontal = if (compact) 10.dp else if (wide) 20.dp else 14.dp,
                vertical = if (compact) 6.dp else 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (stateSet && !compact) {
            ExtendStatusCaption(
                context = context,
                stateBudget = stateBudget,
                fontSize = 11.sp,
                contentColor = contentColor,
            )
            Spacer(GlanceModifier.height(2.dp))
        }
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier.defaultWeight(),
                contentAlignment = Alignment.CenterStart,
            ) {
                ExtendHeadline(
                    context = context,
                    stateBudget = stateBudget,
                    todayBudget = todayBudget,
                    currency = currency,
                    fontSize = if (compact) 18.sp else if (wide) 28.sp else 22.sp,
                )
            }
            ExtendAddButton(size = if (wide) 24.dp else 20.dp, accentColor = accentColor)
        }
        if (stateSet && !compact) {
            Spacer(GlanceModifier.height(6.dp))
            WidgetProgressBar(
                fraction = remainingFraction,
                fillColor = accentColor,
                trackColor = contentColor.faded(context, 0.15f),
                height = 4.dp,
            )
        }
    }
}

// Two rows high. A compact card stacks caption, amount, bar and actions; the wide card is
// the same content with a larger amount and the daily-budget line underneath.
@Composable
@GlanceComposable
private fun ExtendCard(
    context: Context,
    stateBudget: WidgetReceiver.StateBudget,
    todayBudget: BigDecimal,
    currency: String?,
    remainingFraction: Float,
    wide: Boolean,
    dailyBudget: BigDecimal,
) {
    val contentColor = LocalContentColor.current
    val accentColor = LocalAccentColor.current
    val secondaryColor = GlanceTheme.colors.onSurfaceVariant
    val stateSet = stateBudget.isSet()

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        if (stateSet) {
            ExtendStatusCaption(
                context = context,
                stateBudget = stateBudget,
                fontSize = 12.sp,
                contentColor = contentColor,
            )
            Spacer(GlanceModifier.height(4.dp))
        }
        Box(modifier = GlanceModifier.fillMaxWidth()) {
            ExtendHeadline(
                context = context,
                stateBudget = stateBudget,
                todayBudget = todayBudget,
                currency = currency,
                fontSize = if (wide) 34.sp else 30.sp,
            )
        }

        if (stateSet) {
            Spacer(GlanceModifier.height(8.dp))
            WidgetProgressBar(
                fraction = remainingFraction,
                fillColor = accentColor,
                trackColor = contentColor.faded(context, 0.15f),
                height = 6.dp,
            )
            Spacer(GlanceModifier.height(6.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = GlanceModifier.defaultWeight()) {
                    CanvasText(
                        text = context.getString(
                            R.string.voice_widget_left_percent,
                            (remainingFraction * 100).roundToInt(),
                        ),
                        style = TextStyle(
                            color = contentColor,
                            fontWeight = FontWeight.Medium,
                            fontSize = 10.sp,
                        ),
                    )
                }
                ExtendAddButton(size = 20.dp, accentColor = accentColor)
            }
            if (wide) {
                Spacer(GlanceModifier.height(2.dp))
                CanvasText(
                    text = context.getString(
                        R.string.voice_widget_of_daily,
                        numberFormat(context, dailyBudget, ExtendCurrency.getInstance(currency)),
                    ),
                    style = TextStyle(
                        color = secondaryColor,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp,
                    ),
                )
            }
        } else {
            Spacer(GlanceModifier.defaultWeight())
            ExtendSetPeriodAction(context)
        }
    }
}

// Four cells tall: the full picture - amount, bar, remaining percent, daily-budget line and
// the budget/spent/left summary. Works narrow (2x4) and wide (4x4): sections stack, only the
// amount shrinks with the width.
@Composable
@GlanceComposable
private fun ExtendDashboard(
    context: Context,
    stateBudget: WidgetReceiver.StateBudget,
    todayBudget: BigDecimal,
    currency: String?,
    remainingFraction: Float,
    dailyBudget: BigDecimal,
    todaySpent: BigDecimal,
    dailyRemaining: BigDecimal,
    narrow: Boolean,
) {
    val contentColor = LocalContentColor.current
    val accentColor = LocalAccentColor.current
    val secondaryColor = GlanceTheme.colors.onSurfaceVariant
    val stateSet = stateBudget.isSet()

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = if (narrow) 16.dp else 24.dp, vertical = 20.dp),
    ) {
        if (stateSet) {
            ExtendStatusCaption(
                context = context,
                stateBudget = stateBudget,
                fontSize = 12.sp,
                contentColor = contentColor,
            )
            Spacer(GlanceModifier.height(4.dp))
        }
        Box(modifier = GlanceModifier.fillMaxWidth()) {
            ExtendHeadline(
                context = context,
                stateBudget = stateBudget,
                todayBudget = todayBudget,
                currency = currency,
                fontSize = if (narrow) 34.sp else 44.sp,
            )
        }

        if (stateSet) {
            Spacer(GlanceModifier.height(10.dp))
            WidgetProgressBar(
                fraction = remainingFraction,
                fillColor = accentColor,
                trackColor = contentColor.faded(context, 0.15f),
                height = 6.dp,
            )
            Spacer(GlanceModifier.height(6.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = GlanceModifier.defaultWeight()) {
                    CanvasText(
                        text = context.getString(
                            R.string.voice_widget_left_percent,
                            (remainingFraction * 100).roundToInt(),
                        ),
                        style = TextStyle(
                            color = contentColor,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                        ),
                    )
                }
                ExtendAddButton(size = 22.dp, accentColor = accentColor)
            }
            Spacer(GlanceModifier.defaultWeight())
            CanvasText(
                text = context.getString(
                    R.string.voice_widget_of_daily,
                    numberFormat(context, dailyBudget, ExtendCurrency.getInstance(currency)),
                ),
                style = TextStyle(
                    color = secondaryColor,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                ),
            )
            Spacer(GlanceModifier.height(2.dp))
            CanvasText(
                text = context.getString(
                    R.string.voice_widget_today_summary,
                    numberFormat(context, dailyBudget, ExtendCurrency.getInstance(currency)),
                    numberFormat(context, todaySpent, ExtendCurrency.getInstance(currency)),
                    numberFormat(context, dailyRemaining, ExtendCurrency.getInstance(currency)),
                ),
                style = TextStyle(
                    color = secondaryColor,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                ),
            )
        } else {
            Spacer(GlanceModifier.defaultWeight())
            ExtendSetPeriodAction(context)
        }
    }
}

// The status line above the amount: what the number means right now.
@Composable
@GlanceComposable
private fun ExtendStatusCaption(
    context: Context,
    stateBudget: WidgetReceiver.StateBudget,
    fontSize: TextUnit,
    contentColor: ColorProvider,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (stateBudget) {
            WidgetReceiver.StateBudget.NORMAL -> CanvasText(
                text = context.resources.getString(R.string.rest_budget_for_today),
                style = TextStyle(
                    color = contentColor,
                    fontWeight = FontWeight.Medium,
                    fontSize = fontSize,
                ),
            )

            WidgetReceiver.StateBudget.NEW_DAILY -> {
                ExtendInfoIcon(
                    context = context,
                    size = if (fontSize.value >= 14f) 16.dp else 14.dp,
                    color = contentColor,
                )
                CanvasText(
                    modifier = GlanceModifier.padding(start = 4.dp),
                    text = context.resources.getString(R.string.new_daily_budget_short),
                    style = TextStyle(
                        color = contentColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = fontSize,
                    ),
                )
            }

            // The headline already says "The budget is over" for this state.
            else -> {}
        }
    }
}

@Composable
@GlanceComposable
private fun ExtendInfoIcon(
    context: Context,
    size: androidx.compose.ui.unit.Dp,
    color: ColorProvider,
) {
    val drawable = ResourcesCompat.getDrawable(context.resources, R.drawable.ic_info, null) ?: return
    Image(
        modifier = GlanceModifier.size(size),
        provider = ImageProvider(drawable.toBitmap()),
        colorFilter = ColorFilter.tint(color),
        contentDescription = null,
    )
}

// The amount (split so emoji currency glyphs keep their own colors), or the message that
// explains why there is no amount to show.
@Composable
@GlanceComposable
private fun ExtendHeadline(
    context: Context,
    stateBudget: WidgetReceiver.StateBudget,
    todayBudget: BigDecimal,
    currency: String?,
    fontSize: TextUnit,
) {
    val contentColor = LocalContentColor.current
    val style = TextStyle(
        color = contentColor,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize,
    )
    when (stateBudget) {
        WidgetReceiver.StateBudget.NOT_SET -> CanvasText(
            text = context.resources.getString(R.string.budget_not_set),
            style = style,
        )

        WidgetReceiver.StateBudget.END_PERIOD -> CanvasText(
            text = context.resources.getString(R.string.finish_period_title),
            style = style,
        )

        WidgetReceiver.StateBudget.IS_OVER -> CanvasText(
            text = context.resources.getString(R.string.budget_end),
            style = style,
        )

        else -> Row(verticalAlignment = Alignment.CenterVertically) {
            splitBySurrogate(
                numberFormat(context, todayBudget, ExtendCurrency.getInstance(currency))
            ).forEach { part ->
                CanvasText(
                    text = part,
                    style = style,
                    noTint = part.toCharArray().any { char -> char.isSurrogate() },
                )
            }
        }
    }
}

@Composable
@GlanceComposable
private fun ExtendAddButton(
    size: androidx.compose.ui.unit.Dp,
    accentColor: ColorProvider,
) {
    val context = LocalContext.current
    val drawable = ResourcesCompat.getDrawable(context.resources, R.drawable.ic_add, null) ?: return
    Image(
        modifier = GlanceModifier.size(size),
        provider = ImageProvider(drawable.toBitmap()),
        colorFilter = ColorFilter.tint(accentColor),
        contentDescription = null,
    )
}

@Composable
@GlanceComposable
private fun ExtendSetPeriodAction(context: Context) {
    val accentColor = LocalAccentColor.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        CanvasText(
            modifier = GlanceModifier.padding(end = 6.dp),
            text = context.resources.getString(R.string.set_period_title),
            style = TextStyle(
                color = accentColor,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            ),
        )
        val drawable = ResourcesCompat.getDrawable(
            context.resources,
            R.drawable.ic_arrow_forward,
            null,
        ) ?: return@Row
        Image(
            modifier = GlanceModifier.size(18.dp),
            provider = ImageProvider(drawable.toBitmap()),
            colorFilter = ColorFilter.tint(accentColor),
            contentDescription = null,
        )
    }
}

private fun WidgetReceiver.StateBudget.isSet(): Boolean =
    this !== WidgetReceiver.StateBudget.NOT_SET &&
        this !== WidgetReceiver.StateBudget.END_PERIOD

private fun ColorProvider.faded(context: Context, alpha: Float): ColorProvider =
    ColorProvider(getColor(context).copy(alpha = alpha))

/**
 * Splits a formatted amount into runs of "plain" characters and runs containing surrogate
 * pairs (emoji currency glyphs), so the emoji runs can be rendered without a tint that would
 * recolor them. Concatenating the result always returns the original string.
 */
internal fun splitBySurrogate(value: String): List<String> {
    if (value.isEmpty()) return emptyList()

    val parts = mutableListOf<String>()
    val buffer = StringBuilder()
    var runHasSurrogate = false
    var index = 0

    while (index < value.length) {
        val codePoint = value.codePointAt(index)
        val charCount = Character.charCount(codePoint)
        val chunk = value.substring(index, index + charCount)
        val chunkHasSurrogate = charCount > 1 || chunk.any { it.isSurrogate() }

        if (buffer.isNotEmpty() && chunkHasSurrogate != runHasSurrogate) {
            parts.add(buffer.toString())
            buffer.clear()
            runHasSurrogate = false
        }

        buffer.append(chunk)
        runHasSurrogate = runHasSurrogate || chunkHasSurrogate
        index += charCount
    }
    if (buffer.isNotEmpty()) parts.add(buffer.toString())

    return parts
}

@OptIn(ExperimentalGlancePreviewApi::class)
@Preview(400, 300)
@Composable
@GlanceComposable
private fun Preview() {
    GlanceTheme {
        ExtendWidgetContent()
    }
}
