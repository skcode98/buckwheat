package com.danilkinkin.buckwheat.widget.category

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.AppWidgetId
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.lifecycleScope
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.CheckedRow
import com.danilkinkin.buckwheat.di.categoryWidgetDesignStoreKey
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.settings.CategoryDesignMini
import com.danilkinkin.buckwheat.settings.CategoryWidgetPreview
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.widget.WidgetReceiver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// Launched by the launcher when a category widget is placed (android:configure on the
// CategoryWidgetReceiver). Picks the design for THIS widget instance only: the choice is
// stored per-instance in the widget's own Glance state and overrides the global "Category
// widget design" setting, so several placed widgets can each keep their own design. "Follow
// global" clears the override and keeps the instance linked to the Settings choice.
class CategoryWidgetConfigureActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        setContent {
            BuckwheatTheme {
                CategoryWidgetConfigureScreen(
                    onApply = { design ->
                        lifecycleScope.launch {
                            updateAppWidgetState(applicationContext, AppWidgetId(appWidgetId)) {
                                it[WidgetReceiver.categoryDesignOverridePreferenceKey] =
                                    design?.name ?: ""
                            }
                            CategoryWidgetReceiver.requestUpdateData(applicationContext)
                            setResult(
                                RESULT_OK,
                                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                            )
                            finish()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun CategoryWidgetConfigureScreen(
    onApply: (CategoryWidgetDesign?) -> Unit,
) {
    val context = LocalContext.current
    // null = "follow global" (no per-instance override).
    var selected by remember { mutableStateOf<CategoryWidgetDesign?>(null) }

    LaunchedEffect(Unit) {
        val saved = context.settingsDataStore.data.first()[categoryWidgetDesignStoreKey]
        selected = runCatching {
            CategoryWidgetDesign.valueOf(saved ?: "")
        }.getOrDefault(CategoryWidgetDesign.BATTERY)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.category_widget_configure_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.category_widget_configure_hint),
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
            Spacer(Modifier.height(16.dp))
            CategoryWidgetPreview()
            Spacer(Modifier.height(16.dp))
            CheckedRow(
                checked = selected == null,
                onValueChange = { selected = null },
                text = stringResource(R.string.category_widget_configure_default),
                description = stringResource(R.string.category_widget_configure_default_desc),
            )
            CategoryWidgetDesign.entries.forEach { option ->
                CheckedRow(
                    checked = selected == option,
                    onValueChange = { selected = option },
                    text = stringResource(
                        when (option) {
                            CategoryWidgetDesign.BATTERY -> R.string.category_widget_design_battery
                            CategoryWidgetDesign.COMPACT -> R.string.category_widget_design_compact
                        }
                    ),
                    description = stringResource(
                        when (option) {
                            CategoryWidgetDesign.BATTERY ->
                                R.string.category_widget_design_battery_desc
                            CategoryWidgetDesign.COMPACT ->
                                R.string.category_widget_design_compact_desc
                        }
                    ),
                    endContent = { CategoryDesignMini(option) },
                )
            }
            Spacer(Modifier.height(24.dp))
            Button(
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                onClick = { onApply(selected) },
            ) {
                Text(stringResource(R.string.category_widget_configure_add))
            }
        }
    }
}
