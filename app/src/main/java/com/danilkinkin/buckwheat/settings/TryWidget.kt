package com.danilkinkin.buckwheat.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.widget.category.CategoryWidgetReceiver
import com.danilkinkin.buckwheat.widget.extend.ExtendWidgetReceiver
import com.danilkinkin.buckwheat.widget.minimal.MinimalWidgetReceiver
import com.danilkinkin.buckwheat.widget.voice.VoiceWidgetReceiver

const val SETTINGS_TRY_WIDGET_SHEET = "settings.tryWidget"

@Composable
fun TryWidget(appViewModel: AppViewModel = hiltViewModel(), onTried: () -> Unit) {

    Box(contentAlignment = Alignment.TopStart) {
        ButtonRow(
            icon = painterResource(R.drawable.ic_widgets),
            text = stringResource(R.string.home_widgets_label),
            onClick = {
                appViewModel.openSheet(PathState(SETTINGS_TRY_WIDGET_SHEET))
                onTried()
            },
        )
    }

}

@Composable
fun TryWidgetDialog() {
    val context = LocalContext.current
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = navigationBarHeight),
        ) {
            SheetHeading(stringResource(R.string.home_widgets_label))

            // Size simulator: the widgets are resizable on the launcher, so show the same
            // previews at a small, medium and large footprint before pinning.
            var previewSize by remember { mutableStateOf(WidgetPreviewSize.MEDIUM) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WidgetPreviewSize.entries.forEach { option ->
                    FilterChip(
                        selected = previewSize == option,
                        onClick = { previewSize = option },
                        label = { Text(option.label) },
                    )
                }
            }

            val appWidgetManager = AppWidgetManager.getInstance(context)

            if (appWidgetManager.isRequestPinAppWidgetSupported) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    WidgetRow(
                        preview = WidgetPreviewKind.MINIMAL,
                        size = previewSize,
                        description = stringResource(R.string.app_widget_minimal_name),
                        onClick = {
                            appWidgetManager.requestPinAppWidget(
                                ComponentName(context, MinimalWidgetReceiver::class.java),
                                null,
                                null
                            )
                        },
                    )

                    WidgetRow(
                        preview = WidgetPreviewKind.EXTEND,
                        size = previewSize,
                        description = stringResource(R.string.app_widget_extend_name),
                        onClick = {
                            appWidgetManager.requestPinAppWidget(
                                ComponentName(context, ExtendWidgetReceiver::class.java),
                                null,
                                null
                            )
                        },
                    )

                    WidgetRow(
                        preview = WidgetPreviewKind.VOICE,
                        size = previewSize,
                        description = stringResource(R.string.app_widget_voice_name),
                        onClick = {
                            appWidgetManager.requestPinAppWidget(
                                ComponentName(context, VoiceWidgetReceiver::class.java),
                                null,
                                null
                            )
                        },
                    )

                    WidgetRow(
                        preview = WidgetPreviewKind.CATEGORY,
                        size = previewSize,
                        description = stringResource(R.string.app_widget_category_name),
                        onClick = {
                            appWidgetManager.requestPinAppWidget(
                                ComponentName(context, CategoryWidgetReceiver::class.java),
                                null,
                                null
                            )
                        },
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                    ) {
                        WidgetPreview(
                            kind = WidgetPreviewKind.MINIMAL,
                            size = previewSize,
                            modifier = Modifier
                                .offset((-20).dp, 0.dp)
                                .rotate(-8f),
                        )
                        WidgetPreview(
                            kind = WidgetPreviewKind.EXTEND,
                            size = previewSize,
                            modifier = Modifier
                                .offset(60.dp, (-24).dp)
                                .rotate(8f),
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))

                }
            }

            Text(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                text = stringResource(R.string.try_home_widgets_desc),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium
                    .copy(color = LocalContentColor.current.copy(alpha = 0.6f)),
            )
        }
    }
}

@Composable
fun WidgetRow(
    preview: WidgetPreviewKind,
    description: String,
    onClick: () -> Unit,
    size: WidgetPreviewSize = WidgetPreviewSize.MEDIUM,
) {
    Column(
        modifier = Modifier
            .clickable { onClick() }
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WidgetPreview(kind = preview, size = size)
        Text(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            textAlign = TextAlign.Center,
            text = description,
            style = MaterialTheme.typography.bodyMedium
                .copy(color = LocalContentColor.current.copy(alpha = 0.6f)),
        )
    }
}