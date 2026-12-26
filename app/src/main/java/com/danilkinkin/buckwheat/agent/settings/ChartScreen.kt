package com.danilkinkin.buckwheat.agent.settings

import com.danilkinkin.buckwheat.ui.PrimaryAction
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.agent.chart.ChartKind
import com.danilkinkin.buckwheat.agent.chart.ChartSpecParser
import com.danilkinkin.buckwheat.agent.chart.ChartSpecView
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

const val AGENT_CHART_SHEET = "agent_chart"

// Chart sheet (plan §9): parses the persisted spec with the same validator used for any
// external JSON, lets the user switch bar/line/pie/table over the same Kotlin-supplied
// data, and exports a real PNG of the rendered chart via FileProvider.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalAiChartSheet(specJson: String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spec = remember(specJson) { ChartSpecParser.parse(specJson) }
    var kindOverride by remember { mutableStateOf<ChartKind?>(null) }
    var exportError by remember { mutableStateOf(false) }
    val graphicsLayer = rememberGraphicsLayer()

    Surface(Modifier.padding(top = LocalBottomSheetScrollState.current.topPadding)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.local_ai_chart_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(bottom = 16.dp),
            )

            if (spec == null) {
                Text(
                    text = stringResource(R.string.local_ai_chart_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                )
                return@Column
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val currentKind = kindOverride ?: ChartKind.from(spec.kind) ?: ChartKind.TABLE
                ChartKind.entries.forEach { kind ->
                    FilterChip(
                        selected = currentKind == kind,
                        onClick = { kindOverride = kind },
                        label = { Text(kind.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    )
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp)
                    .drawWithContent {
                        graphicsLayer.record(
                            IntSize(size.width.roundToInt(), size.height.roundToInt())
                        ) {
                            with(this@drawWithContent) {
                                drawContent()
                            }
                        }
                        drawContent()
                    }
            ) {
                ChartSpecView(spec = spec, kindOverride = kindOverride)
            }

            PrimaryAction(
                onClick = {
                    scope.launch {
                        exportError = false
                        try {
                            val layer = graphicsLayer
                            if (layer.size.width <= 0 || layer.size.height <= 0) {
                                exportError = true
                                return@launch
                            }
                            val bitmap = layer.toImageBitmap().asAndroidBitmap()
                        withContext(Dispatchers.IO) {
                            val file = File(context.cacheDir, "chart-${System.currentTimeMillis()}.png")
                            file.outputStream().use { out ->
                                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                            }
                            val uri = FileProvider.getUriForFile(
                                context,
                                context.packageName + ".fileprovider",
                                file,
                            )
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "image/png"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, null))
                            }
                        } catch (e: Exception) {
                            exportError = true
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.local_ai_chart_export_png))
            }

            if (exportError) {
                Text(
                    text = stringResource(R.string.local_ai_chart_export_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}
