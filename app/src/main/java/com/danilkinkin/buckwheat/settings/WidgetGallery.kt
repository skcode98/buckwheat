package com.danilkinkin.buckwheat.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.categories.categoryKey
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.util.AMOUNT_MASK
import com.danilkinkin.buckwheat.widget.*
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun WidgetGallery(vm: AccountsViewModel = hiltViewModel(), spends: SpendsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var kind by remember { mutableStateOf(WidgetKind.SAFE) }
    val accounts by vm.accounts.collectAsState(initial = emptyList())
    val multi by spends.multiAccountEnabled.collectAsState()
    val transactions by vm.allTransactions.collectAsState(initial = emptyList())
    val categories = remember(transactions, context) {
        (SpendCategory.entries.associate { it.name to context.getString(it.labelRes) } +
            transactions.map { categoryKey(it) }.distinct().associate { it.filterKey() to it.label(context) })
            .toList().sortedBy { it.second }
    }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GalleryPicker(R.string.widget_picker, kind, WidgetKind.entries.map {
            it to "${stringResource(it.label)}    ${stringResource(R.string.widget_size_label, it.columns, it.rows)}"
        }) { kind = it }
        key(kind) {
            var id by remember { mutableIntStateOf(0) }
            val ids = kind.ids(context)
            if (ids.isNotEmpty()) GalleryPicker(R.string.widget_instance, id,
                listOf(0 to stringResource(R.string.widget_new)) +
                    ids.map { it to stringResource(R.string.widget_existing, it) }) { id = it }
            var options by remember(id) { mutableStateOf(TileOptions.read(context, kind, id)) }
            var dimensions by remember { mutableStateOf(kind.columns to kind.rows) }
            val scope = listOfNotNull(
                accounts.find { it.id == options.account }?.name?.takeIf { multi },
                categories.find { it.first == options.category }?.second,
            ).joinToString(" · ")
            GalleryPreview(kind, options, dimensions, scope)
            Text(stringResource(R.string.widget_sample), style = MaterialTheme.typography.bodySmall)
            val sizes = listOf(kind.columns to kind.rows, 2 to 2, 4 to 2, 4 to 4).distinct()
            GalleryPicker(R.string.widget_preview_size, dimensions, sizes.map {
                it to stringResource(R.string.widget_size_label, it.first, it.second)
            }) { dimensions = it }
            TileStyle.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { style ->
                        FilterChip(options.style == style, { options = options.copy(style = style) },
                            { Text(stringResource(style.title)) }, Modifier.weight(1f))
                    }
                }
            }
            Text(stringResource(R.string.widget_opacity, options.opacity))
            Slider(options.opacity.toFloat(), { options = options.copy(opacity = it.toInt()) },
                valueRange = 40f..100f, steps = 11)
            Text(stringResource(R.string.widget_radius, options.radius))
            Slider(options.radius.toFloat(), { options = options.copy(radius = it.toInt()) },
                valueRange = 0f..40f, steps = 9)
            val scoped = kind in listOf(WidgetKind.EXTEND, WidgetKind.CATEGORY, WidgetKind.WEEKLY,
                WidgetKind.DASHBOARD, WidgetKind.VOICE)
            if (multi && (scoped || kind == WidgetKind.QUICK || kind == WidgetKind.MINIMAL)) {
                GalleryPicker(R.string.widget_account_filter, options.account,
                    listOf(null to stringResource(if (scoped) R.string.widget_scope else R.string.widget_all)) +
                        accounts.map { it.id to it.name }) { options = options.copy(account = it) }
            }
            if (scoped) {
                GalleryPicker(R.string.widget_category_filter, options.category,
                    listOf("" to stringResource(R.string.widget_categories_all)) + categories) {
                    options = options.copy(category = it)
                }
                Text(stringResource(R.string.widget_filtered_note), style = MaterialTheme.typography.bodySmall)
            }
            if (kind != WidgetKind.QUICK && kind != WidgetKind.MINIMAL) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.widget_hide), Modifier.weight(1f))
                    Switch(options.hidden, { options = options.copy(hidden = it) })
                }
                Text(stringResource(R.string.widget_privacy_hint), style = MaterialTheme.typography.bodySmall)
            }
            if (id == 0) Text(stringResource(R.string.widget_new_defaults), style = MaterialTheme.typography.bodySmall)
            Button(onClick = {
                // Preserve pre-upgrade copies before changing the provider's defaults.
                if (id == 0) kind.ids(context).forEach { TileOptions.read(context, kind, it) }
                options.save(context, kind, id)
                if (id != 0) {
                    kind.refresh(context)
                    Toast.makeText(context, R.string.widget_applied, Toast.LENGTH_SHORT).show()
                } else {
                    val manager = AppWidgetManager.getInstance(context)
                    val requested = runCatching {
                        manager.isRequestPinAppWidgetSupported &&
                            manager.requestPinAppWidget(ComponentName(context, kind.provider), null, null)
                    }.getOrDefault(false)
                    if (!requested) Toast.makeText(context, R.string.widget_manual, Toast.LENGTH_LONG).show()
                }
            }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (id == 0) R.string.widget_add else R.string.apply))
            }
            if (kind == WidgetKind.VOICE) VoiceWidgetDesignSetting()
            if (kind == WidgetKind.CATEGORY) CategoryWidgetDesignSetting()
        }
    }
}

@Composable
private fun <T> GalleryPicker(label: Int, selected: T, choices: List<Pair<T, String>>, select: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) {
            Text(stringResource(label), Modifier.weight(1f))
            Text(choices.find { it.first == selected }?.second ?: stringResource(R.string.widget_missing),
                Modifier.weight(1.4f))
        }
        DropdownMenu(open, { open = false }) {
            choices.forEach { (value, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; select(value) })
            }
        }
    }
}

@Composable
private fun GalleryPreview(kind: WidgetKind, options: TileOptions, size: Pair<Int, Int>, scope: String) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val palette = options.palette(scheme.surface, scheme.onSurface, scheme.primary)
    val bitmap = remember(kind, options, size, palette, context, scope) {
        val sample = JSONObject().put("scope", scope)
        val lines = JSONArray()
        fun money(amount: String) = if (options.hidden) AMOUNT_MASK else "₹$amount"
        fun line(label: Int, vararg args: String) { lines.put(context.getString(label, *args)) }
        val value = when (kind) {
            WidgetKind.QUICK -> scope.ifEmpty { context.getString(R.string.widget_sample_quick) }
            WidgetKind.MINIMAL -> context.getString(R.string.widget_add_expense)
            WidgetKind.UPCOMING -> {
                line(R.string.widget_card_due, context.getString(R.string.widget_sample_bank))
                "12   ${context.getString(R.string.widget_sample_bill)}   ${money("650")}"
            }
            WidgetKind.LEFTOVER -> {
                line(R.string.widget_saved)
                line(R.string.widget_debt, money("50"))
                money("1,250")
            }
            WidgetKind.WEEKLY -> {
                if (!options.hidden) sample.put("bars", JSONArray(listOf(.5, .8, .35, .65, .4, 1.0, .72)))
                line(R.string.widget_previous, money("2,800"))
                money("2,450")
            }
            WidgetKind.SAVINGS -> {
                sample.put("scope", context.getString(R.string.widget_sample_goal))
                line(R.string.widget_goal_target, money("10,000"))
                money("2,500")
            }
            WidgetKind.CATEGORY -> {
                line(R.string.widget_sample_category)
                money("1,200")
            }
            else -> {
                if (scope.isEmpty() && (kind == WidgetKind.SAFE || kind == WidgetKind.DASHBOARD)) {
                    line(R.string.widget_allowance, money("800"))
                }
                line(R.string.widget_today_spent, money("200"))
                if (scope.isEmpty() && kind != WidgetKind.SAFE) line(R.string.widget_balance, money("8,300"))
                if (kind == WidgetKind.DASHBOARD) {
                    line(R.string.widget_recent)
                    lines.put("${context.getString(R.string.widget_sample_category)}   ${money("120")}")
                    line(R.string.widget_sample_quick)
                }
                if (kind == WidgetKind.VOICE) line(R.string.widget_voice)
                money(if (scope.isEmpty()) "600" else "1,200")
            }
        }
        if (!options.hidden && scope.isEmpty() && kind !in listOf(WidgetKind.WEEKLY, WidgetKind.UPCOMING,
                WidgetKind.LEFTOVER, WidgetKind.QUICK, WidgetKind.MINIMAL)) sample.put("fraction", .75)
        tileBitmap(context, kind, sample.put("value", value).put("lines", lines), options, palette,
            size.first * 76f, size.second * 74f).asImageBitmap()
    }
    Box(Modifier.fillMaxWidth().background(scheme.secondaryContainer, MaterialTheme.shapes.large)
        .padding(12.dp), contentAlignment = Alignment.Center) {
        Image(bitmap, stringResource(kind.label), Modifier.widthIn(max = (size.first * 76).dp)
            .fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height))
    }
}
