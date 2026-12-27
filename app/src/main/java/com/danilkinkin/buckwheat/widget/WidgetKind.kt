package com.danilkinkin.buckwheat.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.widget.category.CategoryWidgetReceiver
import com.danilkinkin.buckwheat.widget.extend.ExtendWidgetReceiver
import com.danilkinkin.buckwheat.widget.minimal.MinimalWidgetReceiver
import com.danilkinkin.buckwheat.widget.voice.VoiceWidgetReceiver
import org.json.JSONObject

internal enum class WidgetKind(
    val label: Int, val provider: Class<out WidgetReceiver>, val columns: Int, val rows: Int,
) {
    SAFE(R.string.widget_safe, SafeReceiver::class.java, 2, 2),
    QUICK(R.string.widget_quick, QuickReceiver::class.java, 4, 1),
    WEEKLY(R.string.widget_weekly, WeeklyReceiver::class.java, 4, 2),
    UPCOMING(R.string.widget_upcoming, UpcomingReceiver::class.java, 4, 2),
    SAVINGS(R.string.widget_savings, SavingsReceiver::class.java, 2, 2),
    LEFTOVER(R.string.widget_leftover, LeftoverReceiver::class.java, 2, 2),
    DASHBOARD(R.string.widget_dashboard, DashboardReceiver::class.java, 4, 4),
    MINIMAL(R.string.app_widget_minimal_name, MinimalWidgetReceiver::class.java, 2, 1),
    EXTEND(R.string.app_widget_extend_name, ExtendWidgetReceiver::class.java, 4, 2),
    VOICE(R.string.app_widget_voice_name, VoiceWidgetReceiver::class.java, 4, 2),
    CATEGORY(R.string.app_widget_category_name, CategoryWidgetReceiver::class.java, 4, 2);

    fun ids(context: Context): IntArray = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, provider))

    fun refresh(context: Context) {
        if (ids(context).isNotEmpty()) WidgetReceiver.requestUpdateData(context, provider)
    }

    companion object {
        fun refreshInsights(context: Context) = entries.takeWhile { it != MINIMAL }.forEach { it.refresh(context) }
        fun refreshAll(context: Context) = entries.forEach { it.refresh(context) }
    }
}

internal enum class TileStyle(val title: Int) {
    MATERIAL(R.string.widget_style_system), DARK(R.string.widget_style_dark),
    SOFT(R.string.widget_style_soft), LINE(R.string.widget_style_line)
}

internal data class TileOptions(
    val style: TileStyle = TileStyle.MATERIAL,
    val opacity: Int = 100,
    val radius: Int = 24,
    val hidden: Boolean = false,
    val account: Long? = null,
    val category: String = "",
) {
    fun json(): JSONObject = JSONObject().put("style", style.name).put("opacity", opacity)
        .put("radius", radius).put("hidden", hidden).put("account", account).put("category", category)

    fun save(context: Context, kind: WidgetKind, id: Int) {
        store(context).edit().putString("${kind.name}:$id", json().toString()).apply()
    }

    companion object {
        private fun store(context: Context) = context.getSharedPreferences("widget_layouts", Context.MODE_PRIVATE)

        fun remove(context: Context, kind: WidgetKind, id: Int) {
            store(context).edit().remove("${kind.name}:$id").apply()
        }

        fun parse(raw: String?) = runCatching {
            val obj = JSONObject(raw ?: "{}")
            TileOptions(
                TileStyle.valueOf(obj.optString("style", "MATERIAL")),
                obj.optInt("opacity", 100).coerceIn(40, 100),
                obj.optInt("radius", 24).coerceIn(0, 40),
                obj.optBoolean("hidden"),
                if (obj.has("account")) obj.getLong("account") else null,
                obj.optString("category"),
            )
        }.getOrElse { TileOptions(hidden = true) }

        fun read(context: Context, kind: WidgetKind, id: Int): TileOptions {
            val raw = store(context).getString("${kind.name}:$id", null)
            if (raw != null || id == 0) return parse(raw)
            // Freeze each copy's defaults so pinning another never restyles it.
            return read(context, kind, 0).also { it.save(context, kind, id) }
        }
    }
}
