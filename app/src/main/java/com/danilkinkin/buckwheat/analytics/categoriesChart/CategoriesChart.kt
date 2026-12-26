package com.danilkinkin.buckwheat.analytics.categoriesChart

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.CategoryPalette
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.isNightMode
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.util.HarmonizedColorPalette
import com.danilkinkin.buckwheat.util.combineColors
import com.danilkinkin.buckwheat.util.normalizeAggregateLabel
import com.danilkinkin.buckwheat.util.toPaletteWithTheme
import java.math.BigDecimal
import java.util.Date

data class TagUsage(
    val name: String,
    val amount: BigDecimal,
    var color: HarmonizedColorPalette? = null,
    var isSpecial: Boolean = false,
    var emoji: String = "",
)

// Maps one fixed CategoryPalette hue onto the HarmonizedColorPalette shape the chart, chips and
// timeline consume. The hue/tone is used exactly as validated; only the text color is derived
// from the theme (the light palette is dark-toned and vice versa).
internal fun categoryColorPalette(color: Color, darkTheme: Boolean): HarmonizedColorPalette =
    toPaletteWithTheme(color, darkTheme).copy(
        main = color,
        onSurface = if (darkTheme) Color(0xFF1A1A1A) else Color(0xFFF4F4F4),
    )

// Groups a donut's items into at most [maxSlices] slices: the largest entries stay as they are
// and the remaining amounts are summed into one neutral "everything else" slice. The special
// untagged bucket is moved to the end first (matching the old overflow behavior) so real tags
// keep the visible slots. Pure so it is unit-testable.
internal fun groupDonutSlices(
    items: List<TagUsage>,
    restLabel: String,
    restColor: HarmonizedColorPalette,
    maxSlices: Int = 5,
): List<TagUsage> {
    if (items.size <= maxSlices) return items
    val ordered = items.filterNot { it.isSpecial } + items.filter { it.isSpecial }
    val restAmount = ordered
        .drop(maxSlices)
        .fold(BigDecimal.ZERO) { acc, item -> acc + item.amount }
    return ordered.take(maxSlices) + TagUsage(
        name = restLabel,
        amount = restAmount,
        color = restColor,
        isSpecial = true,
    )
}

// Groups spends into one tag bucket per identity (trimmed, case-insensitive) summing the
// amounts and keeping the first spelling, then folds the overflowing tail into the neutral
// rest bucket. Each spend lands in exactly one bucket, so the rows (rest included) always
// add up to the card total - no double counting. Pure so it is unit-testable.
internal fun groupTagUsages(
    spends: List<Transaction>,
    withoutTagLabel: String,
    restLabel: String,
    maxDisplay: Int,
): List<TagUsage> {
    val untaggedIdentity = normalizeAggregateLabel(withoutTagLabel)
    val grouped = linkedMapOf<String, TagUsage>()
    spends.forEach { spend ->
        val label = spend.comment.trim().ifEmpty { withoutTagLabel }
        val identity = normalizeAggregateLabel(label)
        val existing = grouped[identity]
        grouped[identity] = if (existing == null) {
            TagUsage(
                name = label,
                amount = spend.value,
                isSpecial = identity == untaggedIdentity,
            )
        } else {
            existing.copy(amount = existing.amount + spend.value)
        }
    }

    val sorted = grouped.values.sortedByDescending { it.amount }
    // The untagged bucket stays neutral and is moved to the end before the overflow fold.
    val ordered = if (sorted.size > maxDisplay) {
        sorted.filterNot { it.isSpecial } + sorted.filter { it.isSpecial }
    } else {
        sorted
    }
    if (ordered.size <= maxDisplay) return ordered
    return ordered.take(maxDisplay) + TagUsage(
        name = restLabel,
        amount = ordered.drop(maxDisplay).fold(BigDecimal.ZERO) { acc, tag -> acc + tag.amount },
        isSpecial = true,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoriesChartCard(
    modifier: Modifier = Modifier,
    spends: List<Transaction>,
    currency: ExtendCurrency,
) {
    val darkTheme = isNightMode()
    val highContrast = LocalAppearance.current.highContrast
    val labelWithoutTag = stringResource(R.string.without_tag)
    val labelRest = stringResource(R.string.rest_tags)

    val colors = CategoryPalette.colors(darkTheme, highContrast).map { categoryColorPalette(it, darkTheme) }
    val restColor = categoryColorPalette(CategoryPalette.neutral(darkTheme), darkTheme)
    val stubColor = toPaletteWithTheme(MaterialTheme.colorScheme.surfaceVariant, darkTheme).copy(
        main = MaterialTheme.colorScheme.surfaceVariant,
    )
    val maxDisplay = colors.size

    val tags = remember(spends, labelWithoutTag, labelRest, maxDisplay, colors, restColor) {
        var colorIndex = 0
        groupTagUsages(spends, labelWithoutTag, labelRest, maxDisplay).map { tag ->
            tag.copy(
                color = if (tag.isSpecial) restColor else colors[colorIndex++ % colors.size],
            )
        }
    }

    // The donut is capped at five slices plus the neutral "Everything else" slice.
    val donutTags = remember(tags, labelRest, restColor) {
        groupDonutSlices(tags, restLabel = labelRest, restColor = restColor, maxSlices = 5)
    }

    Card(
        modifier = modifier,
        shape = featureCardShape,
        colors = CardDefaults.cardColors(
            containerColor = combineColors(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.surfaceVariant,
                angle = 0.3f,
            ),
        )
    ) {
        if (tags.isEmpty() || (tags.size == 1 && tags.first().name == labelWithoutTag)) {
            Box {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(Modifier.fillMaxWidth()) {
                        DonutChart(
                            modifier = Modifier
                                .padding(end = 16.dp, bottom = 8.dp)
                                .size(64.dp),
                            items = listOf(TagUsage("", BigDecimal(360), stubColor)),
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.categories_chart_no_categories),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(R.string.categories_chart_use_tags),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(0.8f),
                                    ),
                                )
                            }
                        }
                    }


                }
            }
        } else {
            val selected = remember(donutTags) { androidx.compose.runtime.mutableStateOf<TagUsage?>(null) }
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.chart_tags), style = MaterialTheme.typography.titleMedium)
                BreakdownLegend(donutTags, currency, selected.value)
                FlowRow {
                    donutTags.forEach { tag ->
                        TagAmount(
                            modifier = Modifier.padding(4.dp),
                            value = tag.name,
                            amount = tag.amount,
                            palette = tag.color,
                            isSpecial = tag.isSpecial,
                            currency = currency,
                            onClick = { selected.value = tag.takeUnless { it == selected.value } },
                        )
                    }
                }
                if (selected.value?.isSpecial == true && tags.size > 5) {
                    tags.filterNot { it in donutTags.take(5) }.forEach { tag ->
                        Text(stringResource(R.string.chart_detail, tag.name,
                            com.danilkinkin.buckwheat.util.numberFormat(
                                androidx.compose.ui.platform.LocalContext.current, tag.amount, currency,
                            )), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Preview(name = "With other", widthDp = 360)
@Composable
private fun PreviewWithOther() {
    val tags = listOf(
        "Food",
        "Transport",
        "Food",
        "",
        "Cinema",
        "Transport",
        "Food",
        "Entertainment",
        "Food",
        "",
        "Transport",
        "Food",
        "Cinema",
        "Transport",
        "Education"
    )

    BuckwheatTheme {
        CategoriesChartCard(
            modifier = Modifier.height(IntrinsicSize.Min),
            currency = ExtendCurrency.getInstance("EUR"),
            spends = tags.mapIndexed { index, it ->
                Transaction(
                    type = TransactionType.SPENT,
                    value = BigDecimal(50 + index),
                    date = Date(),
                    comment = it
                )
            },
        )
    }
}

@Preview(name = "Many tags", widthDp = 360)
@Preview(name = "Many tags (Dark mode)", widthDp = 360, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun PreviewManyTags() {
    val tags = listOf(
        "Food",
        "Alcohol",
        "Transport",
        "Plants",
        "Food",
        "Bar",
        "Lost",
        "",
        "Cinema",
        "Transport",
        "Food",
        "Subscriptions",
        "Tools",
        "Entertainment",
        "Food",
        "",
        "Transport",
        "Software",
        "Food",
        "Taxes",
        "Transport",
        "Education"
    )

    BuckwheatTheme {
        CategoriesChartCard(
            modifier = Modifier.height(IntrinsicSize.Min),
            currency = ExtendCurrency.getInstance("EUR"),
            spends = tags.mapIndexed { index, it ->
                Transaction(
                    type = TransactionType.SPENT,
                    value = BigDecimal(50 + index),
                    date = Date(),
                    comment = it
                )
            },
        )
    }
}

@Preview(name = "Without tags", widthDp = 360)
@Preview(name = "Without tags (Dark mode)", widthDp = 360, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun PreviewWithoutTags() {
    BuckwheatTheme {
        CategoriesChartCard(
            modifier = Modifier.height(IntrinsicSize.Min),
            currency = ExtendCurrency.getInstance("EUR"),
            spends = List(10) { "" }.mapIndexed { index, it ->
                Transaction(
                    type = TransactionType.SPENT,
                    value = BigDecimal(50 + index),
                    date = Date(),
                    comment = it
                )
            },
        )
    }
}

@Composable
internal fun BreakdownLegend(items: List<TagUsage>, currency: ExtendCurrency, selected: TagUsage? = null) {
    val total = items.sumOf { it.amount }
    val focus = selected ?: items.maxByOrNull { it.amount } ?: return
    val percent = if (total.signum() > 0) java.text.NumberFormat.getPercentInstance().format(
        focus.amount.divide(total, 6, java.math.RoundingMode.HALF_UP),
    ) else null
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        DonutChart(modifier = Modifier.size(72.dp), items = items)
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(
                if (percent == null) focus.name else stringResource(R.string.chart_detail, focus.name, percent),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                com.danilkinkin.buckwheat.util.numberFormat(
                    androidx.compose.ui.platform.LocalContext.current, focus.amount, currency,
                ),
                style = MaterialTheme.typography.titleLarge,
            )
        }
    }
}
