package com.danilkinkin.buckwheat.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.layout.*
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.danilkinkin.buckwheat.MainActivity
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.settings.*
import com.danilkinkin.buckwheat.widget.voice.VoiceWidgetMicCallback
import org.json.JSONObject
import kotlin.math.min

internal data class TilePalette(val surface: Color, val ink: Color, val accent: Color)

internal fun TileOptions.palette(surface: Color, ink: Color, accent: Color): TilePalette {
    val colors = when (style) {
        TileStyle.MATERIAL, TileStyle.LINE -> TilePalette(surface, ink, accent)
        TileStyle.DARK -> TilePalette(Color(0xff17222c), Color.White, Color(0xff87e4ca))
        TileStyle.SOFT -> TilePalette(Color(0xffd8f1e7), Color(0xff123930), Color(0xff006b57))
    }
    return colors.copy(surface = colors.surface.copy(alpha = opacity / 100f))
}

@Composable
@GlanceComposable
internal fun TileOptions.glancePalette(): TilePalette {
    val context = LocalContext.current
    return palette(GlanceTheme.colors.surface.getColor(context),
        GlanceTheme.colors.onSurface.getColor(context), GlanceTheme.colors.primary.getColor(context))
}

internal fun GlanceModifier.tileSurface(
    context: Context, size: DpSize, options: TileOptions, colors: TilePalette,
): GlanceModifier = background(ImageProvider(tileBitmap(
    context, WidgetKind.QUICK, JSONObject(), options, colors,
    size.width.value.coerceAtLeast(1f), size.height.value.coerceAtLeast(1f), surfaceOnly = true,
)))

// The gallery uses the same drawing pass as the launcher. Keep binder payloads bounded.
internal fun tileBitmap(
    context: Context, kind: WidgetKind, data: JSONObject, options: TileOptions,
    colors: TilePalette, width: Float, height: Float, surfaceOnly: Boolean = false,
): Bitmap {
    val scale = min(context.resources.displayMetrics.density, (if (surfaceOnly) 240f else 480f) / maxOf(width, height))
    val bitmap = Bitmap.createBitmap((width * scale).toInt().coerceAtLeast(1),
        (height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(scale, scale)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    val radius = options.radius.toFloat()
    val bounds = RectF(1f, 1f, width - 1, height - 1)
    paint.color = colors.surface.toArgb()
    canvas.drawRoundRect(bounds, radius, radius, paint)
    if (options.style == TileStyle.LINE) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        paint.color = colors.accent.toArgb()
        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.style = Paint.Style.FILL
    }
    if (surfaceOnly) return bitmap
    val pad = if (width < 160) 12f else 16f
    val content = width - 2 * pad
    val font = context.resources.configuration.fontScale.coerceIn(1f, 1.35f)
    var y = if (height < 90) 6f else 11f
    fun text(value: String, size: Float, bold: Boolean, color: Color, limit: Float = content) {
        if (value.isBlank() || limit < 8) return
        paint.color = color.toArgb()
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.textSize = size * font
        while (paint.textSize > 12 && paint.measureText(value) > limit) paint.textSize -= 1
        val baseline = y - paint.ascent()
        if (baseline + paint.descent() > height - 5) return
        val label = TextUtils.ellipsize(value, paint, limit, TextUtils.TruncateAt.END).toString()
        canvas.drawText(label, pad, baseline, paint)
        y = baseline + paint.descent() + 4
    }
    val scope = data.optString("scope")
    val title = when {
        kind == WidgetKind.SAVINGS && data.has("fraction") -> R.string.widget_goal_left
        kind in listOf(WidgetKind.EXTEND, WidgetKind.DASHBOARD, WidgetKind.VOICE) &&
            scope.isNotEmpty() -> R.string.widget_scope_spent
        kind == WidgetKind.EXTEND -> R.string.voice_widget_left_today
        kind == WidgetKind.DASHBOARD -> R.string.widget_safe
        else -> kind.label
    }
    val fraction = data.optDouble("fraction", -1.0).toFloat()
    val ring = fraction >= 0 && width >= 136 && height >= 90
    val diameter = if (width < 196) 34f else 48f
    val limit = if (ring) content - diameter - 10 else content
    if (height >= 60 || !data.has("value")) text(context.getString(title), 13f, true, colors.accent, limit)
    if (scope.isNotEmpty() && height >= 96) text(scope, 12f, false, colors.ink, limit)
    text(data.optString("value"), if (width > 190) 26f else 21f, true, colors.ink, limit)
    if (ring) {
        val arc = RectF(width - pad - diameter, 15f, width - pad, 15f + diameter)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 6f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = colors.accent.copy(alpha = .18f).toArgb()
        canvas.drawOval(arc, paint)
        paint.color = colors.accent.toArgb()
        canvas.drawArc(arc, -90f, fraction * 360, false, paint)
        paint.style = Paint.Style.FILL
        y = maxOf(y, 69f)
    } else if (fraction >= 0 && y + 10 < height) {
        paint.color = colors.accent.copy(alpha = .18f).toArgb()
        canvas.drawRoundRect(pad, y, width - pad, y + 6, 3f, 3f, paint)
        paint.color = colors.accent.toArgb()
        canvas.drawRoundRect(pad, y, pad + content * fraction, y + 6, 3f, 3f, paint)
        y += 13
    }
    data.optJSONArray("bars")?.let { bars ->
        val bottom = min(height - 29, y + 78)
        if (bottom > y + 10) {
            val step = content / 7
            for (i in 0..6) {
                val x = pad + step * i
                paint.color = colors.accent.copy(alpha = if (i == 6) 1f else .55f).toArgb()
                val h = (bottom - y) * bars.optDouble(i, 0.0).toFloat()
                canvas.drawRoundRect(x, bottom - maxOf(2f, h), x + step - 5, bottom, 4f, 4f, paint)
            }
            y = bottom + 5
        }
    }
    data.optJSONArray("lines")?.let { lines ->
        for (i in 0 until lines.length()) {
            text(lines.getString(i), 13f, kind == WidgetKind.UPCOMING && i == 0, colors.ink)
        }
    }
    return bitmap
}

@Composable
@GlanceComposable
internal fun WidgetTile() {
    val context = LocalContext.current
    val size = LocalSize.current
    val raw = currentState<Preferences>()[WidgetReceiver.snapshotKey]
    if (raw == null) {
        Text(context.getString(R.string.app_name), GlanceModifier.clickable(
            actionStartActivity(Intent(context, MainActivity::class.java))))
        return
    }
    val data = JSONObject(raw)
    val kind = WidgetKind.valueOf(data.getString("kind"))
    val options = TileOptions.parse(data.optJSONObject("options")?.toString())
    val colors = options.glancePalette()
    val simple = kind == WidgetKind.QUICK || kind == WidgetKind.MINIMAL
    val voiceOnly = kind == WidgetKind.VOICE && size.height < 100.dp
    val actions = simple || kind == WidgetKind.VOICE || kind == WidgetKind.DASHBOARD && size.height >= 175.dp
    val intent = Intent(context, MainActivity::class.java).putExtra(WidgetIntents.EXTRA_OPEN, when (kind) {
        WidgetKind.UPCOMING -> RECURRING_PAYMENTS_SHEET
        WidgetKind.SAVINGS -> GOALS_SHEET
        WidgetKind.LEFTOVER -> LEFTOVER_LOG_SHEET
        else -> WidgetIntents.OPEN_ANALYTICS
    })
    val frame = GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(options.radius.dp)
    Column(frame.tileSurface(context, size, options, colors).then(
        if (simple) GlanceModifier.padding(4.dp) else GlanceModifier)) {
        if (!simple && !voiceOnly) {
            val height = (size.height.value - if (actions) 50 else 0).coerceAtLeast(1f)
            val bitmap = tileBitmap(context, kind, data, options.copy(style = TileStyle.MATERIAL),
                colors.copy(surface = Color.Transparent), size.width.value.coerceAtLeast(1f), height)
            val description = buildList {
                add(context.getString(kind.label))
                add(data.optString("scope"))
                add(data.optString("value"))
                val lines = data.optJSONArray("lines")
                if (lines != null) for (i in 0 until lines.length()) add(lines.getString(i))
            }.joinToString(" ")
            Image(ImageProvider(bitmap), description, GlanceModifier.fillMaxWidth().defaultWeight()
                .clickable(actionStartActivity(intent)), contentScale = ContentScale.FillBounds)
        }
        if (actions) {
            val slots = (size.width.value / 68).toInt().coerceIn(2, 6)
            val routes = data.optJSONArray("routes")
            val count = min(routes?.length() ?: 0, slots - 1)
            val style = TextStyle(color = colors.ink.toColorProvider(), fontSize = 12.sp, textAlign = TextAlign.Center)
            Row(GlanceModifier.fillMaxWidth().then(if (simple || voiceOnly) GlanceModifier.fillMaxHeight()
                else GlanceModifier.height(50.dp)),
                verticalAlignment = Alignment.Vertical.CenterVertically) {
                if (kind != WidgetKind.VOICE) {
                    val amount = if (kind == WidgetKind.MINIMAL) 1 else maxOf(1, count)
                    for (i in 0 until amount) {
                        val route = routes?.optJSONObject(i)?.takeIf { kind != WidgetKind.MINIMAL || options.account != null }
                        val launch = Intent(context, MainActivity::class.java).putExtra(WidgetIntents.EXTRA_OPEN, "entry")
                        if (route != null) {
                            launch.identifier = "payment-$i"
                            launch.putExtra(WidgetIntents.EXTRA_ROUTE,
                                "${route.getLong("id")}:${route.getString("key")}")
                        }
                        val label = when {
                            size.width < 110.dp -> "+"
                            route != null -> "${route.getString("name")}\n${route.getString("method")}"
                            else -> context.getString(R.string.widget_add_expense)
                        }
                        Box(GlanceModifier.defaultWeight().fillMaxHeight().clickable(actionStartActivity(launch)),
                            contentAlignment = Alignment.Center) {
                            Text(label, style = style, maxLines = 2)
                        }
                    }
                }
                if (kind != WidgetKind.MINIMAL) {
                    Box(GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(20.dp)
                        .background(colors.accent).clickable(actionRunCallback<VoiceWidgetMicCallback>()),
                        contentAlignment = Alignment.Center) {
                        Text(context.getString(R.string.widget_voice), style = TextStyle(
                            color = colors.surface.copy(alpha = 1f).toColorProvider(), fontSize = 13.sp))
                    }
                }
            }
        }
    }
}
