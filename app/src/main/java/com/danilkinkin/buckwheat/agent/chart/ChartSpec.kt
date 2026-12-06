package com.danilkinkin.buckwheat.agent.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

// ── Chart specification (plan §9) ────────────────────────────────────────────────────
// A tiny validated JSON shape for charts attached to assistant answers:
//   {"kind":"bar"|"line"|"pie","title":"...","labels":[...],
//    "series":[{"name":"...","values":[...]}]}
// Specs are built by deterministic Kotlin tools (or validated before rendering when they
// come from elsewhere); rendering never trusts raw input — anything that fails validation
// in ChartSpecParser falls back to a plain table.
data class ChartSpec(
    val kind: String,
    val title: String,
    val labels: List<String>,
    val series: List<ChartSeries>,
)

data class ChartSeries(
    val name: String,
    val values: List<Double>,
)

enum class ChartKind {
    BAR,
    LINE,
    PIE,

    // Internal: used when rendering falls back to a table
    TABLE;

    companion object {
        fun from(raw: String?): ChartKind? = when (raw?.trim()?.lowercase()) {
            "bar" -> BAR
            "line" -> LINE
            "pie" -> PIE
            "table" -> TABLE
            else -> null
        }
    }
}

// ── Parser/validator ─────────────────────────────────────────────────────────────────
object ChartSpecParser {

    const val MAX_LABELS = 12
    private const val MAX_ABS_VALUE = 1e12

    // Parse and validate a spec, returning null when anything is off. Callers render the
    // table fallback (or no chart) for null instead of guessing.
    fun parse(json: String?): ChartSpec? {
        if (json.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(json)

            val kind = obj.optString("kind", "").trim().lowercase()
            if (kind != "bar" && kind != "line" && kind != "pie") return null

            val labelsArray = obj.optJSONArray("labels") ?: return null
            if (labelsArray.length() !in 1..MAX_LABELS) return null
            val labels = List(labelsArray.length()) { i ->
                labelsArray.optString(i, "").trim().takeIf { it.isNotEmpty() } ?: return null
            }

            val seriesArray = obj.optJSONArray("series") ?: return null
            if (seriesArray.length() == 0) return null
            val series = List(seriesArray.length()) { i ->
                val s = seriesArray.optJSONObject(i) ?: return null
                val valuesArray = s.optJSONArray("values") ?: return null
                if (valuesArray.length() != labels.size) return null
                val values = List(valuesArray.length()) { j ->
                    val v = valuesArray.optDouble(j, Double.NaN)
                    if (!v.isFinite() || abs(v) >= MAX_ABS_VALUE) return null
                    v
                }
                ChartSeries(name = s.optString("name", "").trim(), values = values)
            }

            ChartSpec(
                kind = kind,
                title = obj.optString("title", "").trim(),
                labels = labels,
                series = series,
            )
        }.getOrNull()
    }

    fun toJson(spec: ChartSpec): String {
        val seriesArray = JSONArray()
        spec.series.forEach { s ->
            val valuesArray = JSONArray()
            s.values.forEach { valuesArray.put(it) }
            seriesArray.put(
                JSONObject()
                    .put("name", s.name)
                    .put("values", valuesArray)
            )
        }
        val labelsArray = JSONArray()
        spec.labels.forEach { labelsArray.put(it) }
        return JSONObject()
            .put("kind", spec.kind.lowercase())
            .put("title", spec.title)
            .put("labels", labelsArray)
            .put("series", seriesArray)
            .toString()
    }
}

// ── Renderer ─────────────────────────────────────────────────────────────────────────
private val chartColors: List<Color> = listOf(
    Color(0xFF4F7CAC),
    Color(0xFFE07A5F),
    Color(0xFF81B29A),
    Color(0xFFF2CC8F),
    Color(0xFF9B7EBD),
    Color(0xFF5FB4AE),
)

private fun seriesColor(index: Int): Color = chartColors[index % chartColors.size]

@Composable
fun ChartSpecView(
    spec: ChartSpec,
    modifier: Modifier = Modifier,
    kindOverride: ChartKind? = null,
) {
    val kind = kindOverride ?: ChartKind.from(spec.kind) ?: ChartKind.TABLE
    Column(modifier = modifier.fillMaxWidth()) {
        if (spec.title.isNotBlank()) {
            Text(
                text = spec.title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        when (kind) {
            ChartKind.BAR -> BarChart(spec)
            ChartKind.LINE -> LineChart(spec)
            ChartKind.PIE -> PieChart(spec)
            ChartKind.TABLE -> TableChart(spec)
        }
        // Series legend (pie uses it too, with values).
        if (spec.series.size > 1 || kind == ChartKind.PIE) {
            Spacer(Modifier.height(8.dp))
            spec.series.forEachIndexed { index, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .background(seriesColor(index), MaterialTheme.shapes.extraSmall)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = s.name.ifBlank { "Series ${index + 1}" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun BarChart(spec: ChartSpec) {
    val allValues = spec.series.flatMap { it.values }
    val maxAbs = (allValues.map { abs(it) }.maxOrNull() ?: 1.0).takeIf { it > 0.0 } ?: 1.0
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom,
        ) {
            spec.labels.indices.forEach { labelIndex ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        spec.series.forEachIndexed { seriesIndex, s ->
                            val fraction = (abs(s.values[labelIndex]) / maxAbs).toFloat().coerceIn(0f, 1f)
                            Box(
                                Modifier
                                    .width(12.dp)
                                    .height((fraction * 140f).dp.coerceAtLeast(2.dp))
                                    .background(
                                        seriesColor(seriesIndex),
                                        MaterialTheme.shapes.extraSmall,
                                    )
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = spec.labels[labelIndex],
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val first = spec.series.firstOrNull()
        if (first != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = first.values.joinToString(" · ") { formatValue(it) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LineChart(spec: ChartSpec) {
    val allValues = spec.series.flatMap { it.values }
    val min = allValues.minOrNull() ?: 0.0
    val max = allValues.maxOrNull() ?: 1.0
    val range = (max - min).takeIf { it > 0.0 } ?: 1.0
    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(160.dp)
        ) {
            val w = size.width
            val h = size.height
            val stepX = if (spec.labels.size > 1) {
                w / (spec.labels.size - 1).toFloat()
            } else {
                w
            }
            spec.series.forEachIndexed { seriesIndex, s ->
                val color = seriesColor(seriesIndex)
                val path = Path()
                s.values.forEachIndexed { i, v ->
                    val x = i * stepX
                    val y = h - (((v - min) / range) * (h * 0.9f)).toFloat() - h * 0.05f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    drawCircle(color = color, radius = 4f, center = Offset(x, y))
                }
                drawPath(path = path, color = color, style = Stroke(width = 3f))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            spec.labels.forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PieChart(spec: ChartSpec) {
    val first = spec.series.firstOrNull() ?: return TableChart(spec)
    val values = first.values.map { abs(it) }
    val total = values.sum().takeIf { it > 0.0 } ?: return TableChart(spec)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(170.dp)) {
            var startAngle = -90f
            values.forEachIndexed { index, v ->
                val sweep = (v / total * 360.0).toFloat()
                drawArc(
                    color = seriesColor(index),
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = true,
                    size = Size(size.width, size.height),
                )
                startAngle += sweep
            }
        }
        Spacer(Modifier.height(8.dp))
        spec.labels.forEachIndexed { index, label ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .background(seriesColor(index), MaterialTheme.shapes.extraSmall)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "$label — ${formatValue(values[index])}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun TableChart(spec: ChartSpec) {
    Column {
        spec.labels.forEachIndexed { index, label ->
            val rowValues = spec.series.mapNotNull { it.values.getOrNull(index) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = label, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = rowValues.joinToString(" · ") { formatValue(it) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatValue(v: Double): String =
    if (v == v.toLong().toDouble() && abs(v) < 1e15) {
        v.toLong().toString()
    } else {
        String.format("%.2f", v)
    }
