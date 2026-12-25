package com.danilkinkin.buckwheat.analytics.categoriesChart

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.categories.CATEGORY_CAP_NEAR_PERCENT
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.categories.categoryBatteryFraction
import com.danilkinkin.buckwheat.data.categories.categoryCapPercent
import com.danilkinkin.buckwheat.data.categories.categoryTotals
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.LocalCategoryOverrides
import com.danilkinkin.buckwheat.ui.colorFor
import com.danilkinkin.buckwheat.ui.isNightMode
import com.danilkinkin.buckwheat.ui.overrideName
import com.danilkinkin.buckwheat.util.NamedAmount
import com.danilkinkin.buckwheat.util.combineColors
import com.danilkinkin.buckwheat.util.mergeNamedAmounts
import com.danilkinkin.buckwheat.util.normalizeAggregateLabel
import java.math.BigDecimal
import java.util.Date

// One rendered category row: the representative key (kept for cap/click), its visible label
// and the merged amount.
internal data class CategoryAmount(
    val key: CategoryKey,
    val label: String,
    val amount: BigDecimal,
)

// One row per visible label: category keys whose labels collide up to case/whitespace (a
// custom category named like a built-in one) are merged so the chips never show the same
// category twice. The first key of a label stays the click/cap target. Pure.
internal fun mergeCategoryAmounts(
    totals: List<Pair<CategoryKey, BigDecimal>>,
    labelOf: (CategoryKey) -> String,
): List<CategoryAmount> {
    val keyByIdentity = linkedMapOf<String, CategoryKey>()
    totals.forEach { (key, _) ->
        val label = labelOf(key)
        if (label.isNotBlank()) {
            val identity = normalizeAggregateLabel(label)
            if (keyByIdentity[identity] == null) keyByIdentity[identity] = key
        }
    }
    return mergeNamedAmounts(
        totals.map { (key, amount) -> NamedAmount(labelOf(key), amount) },
    ).mapNotNull { merged ->
        keyByIdentity[normalizeAggregateLabel(merged.name)]?.let { key ->
            CategoryAmount(key, merged.name, merged.amount)
        }
    }
}

// Analytics breakdown of every record in the period across the predefined spend categories.
// Records without a persisted (AI) category are classified offline by keyword, so the card
// always renders; when the AI pass is running a thin progress bar is shown.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpendCategoriesCard(
    modifier: Modifier = Modifier,
    spends: List<Transaction>,
    currency: ExtendCurrency,
    isCategorizing: Boolean = false,
    categoryEmojis: Map<String, String> = emptyMap(),
    caps: Map<String, BigDecimal> = emptyMap(),
    onCategoryClick: ((CategoryKey) -> Unit)? = null,
) {
    val context = LocalContext.current
    val darkTheme = isNightMode()
    val highContrast = LocalAppearance.current.highContrast
    val overrides = LocalCategoryOverrides.current
    val title = stringResource(R.string.categories_title)
    val refining = stringResource(R.string.categories_refining)

    val categories by remember(spends, categoryEmojis, overrides, darkTheme, highContrast) {
        mutableStateOf(
            mergeCategoryAmounts(categoryTotals(spends)) { key ->
                when (key) {
                    is CategoryKey.BuiltIn -> context.getString(key.category.labelRes)
                    is CategoryKey.Custom -> key.name
                }
            }.map { (key, label, amount) ->
                val name = key.overrideName()
                val usage = TagUsage(
                    name = label,
                    amount = amount,
                    color = categoryColorPalette(
                        overrides.colorFor(name, darkTheme, highContrast),
                        darkTheme,
                    ),
                    isSpecial = key is CategoryKey.BuiltIn && key.category == SpendCategory.OTHER,
                    emoji = overrides.emoji(
                        name,
                        when (key) {
                            is CategoryKey.BuiltIn -> key.category.emoji
                            is CategoryKey.Custom ->
                                SpendCategory.emojiFor(key.name, categoryEmojis[key.name])
                        },
                    ),
                )
                key to usage
            },
        )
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
        ),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                Spacer(Modifier.weight(1f))
                if (isCategorizing) {
                    Text(
                        text = refining,
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
            if (isCategorizing) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(8.dp))
            if (categories.isNotEmpty()) {
                DonutChart(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .size(64.dp),
                    items = categories.map { it.second },
                )
            }
            if (categories.isEmpty()) {
                Box(Modifier.padding(vertical = 8.dp)) {
                    Text(
                        text = stringResource(R.string.not_enough_data_for_tags_chart),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            } else {
                FlowRow(Modifier.padding(4.dp, 4.dp)) {
                    categories.forEach { (key, category) ->
                        val cap = when (key) {
                            is CategoryKey.BuiltIn -> caps[key.category.name]
                            is CategoryKey.Custom -> caps[key.name]
                        }
                        val chip: @Composable () -> Unit = {
                            TagAmount(
                                modifier = Modifier,
                                value = category.name,
                                emoji = category.emoji,
                                amount = category.amount,
                                palette = category.color,
                                isSpecial = category.isSpecial,
                                currency = currency,
                                onClick = onCategoryClick?.let { { it(key) } },
                            )
                        }
                        if (cap != null && cap > BigDecimal.ZERO) {
                            CategoryBatteryChip(
                                modifier = Modifier.padding(4.dp, 4.dp),
                                name = category.name,
                                emoji = category.emoji,
                                amount = category.amount,
                                currency = currency,
                                cap = cap,
                                palette = category.color,
                                onClick = onCategoryClick?.let { { it(key) } },
                            )
                        } else {
                            Box(Modifier.padding(4.dp, 4.dp)) {
                                chip()
                            }
                        }
                    }
                }
            }
        }
    }
}

// Thin progress bar under a category chip when a cap is configured. Turns amber at/above
// 80% and red once the cap is reached; the label shows the percent of the cap spent, reporting
// over-cap spending as-is (e.g. "130% of cap") while the bar itself stays saturated.
@Composable
internal fun CapProgressBar(
    progress: BigDecimal,
    cap: BigDecimal,
    modifier: Modifier = Modifier,
) {
    val percent = categoryCapPercent(progress, cap)
    val fraction = categoryBatteryFraction(progress, cap)
    val color = when {
        percent >= 100 -> MaterialTheme.colorScheme.error
        percent >= CATEGORY_CAP_NEAR_PERCENT -> Color(0xFFE6A23C)
        else -> MaterialTheme.colorScheme.primary
    }

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .weight(1f)
                .height(4.dp),
            color = color,
            trackColor = color.copy(alpha = 0.2f),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = if (percent == 100) {
                stringResource(R.string.category_cap_reached_label)
            } else {
                stringResource(R.string.category_cap_progress, percent)
            },
            style = MaterialTheme.typography.labelSmall.copy(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        )
    }
}

@Preview(name = "Categories", widthDp = 360)
@Preview(name = "Categories (Dark mode)", widthDp = 360, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun PreviewCategories() {
    val comments = listOf(
        "lunch", "bus ticket", "dinner", "movie", "medicine", "rent",
        "flight", "tea", "metro", "groceries", "uber", "netflix",
    )
    BuckwheatTheme {
        SpendCategoriesCard(
            modifier = Modifier.fillMaxWidth(),
            currency = ExtendCurrency.getInstance("EUR"),
            caps = mapOf(
                "FOOD" to BigDecimal("300"),
                "TRANSPORT" to BigDecimal("150"),
                "BILLS" to BigDecimal("400"),
                "TRAVEL" to BigDecimal("1000"),
            ),
            spends = comments.mapIndexed { index, it ->
                Transaction(
                    type = TransactionType.SPENT,
                    value = BigDecimal(50 + index),
                    date = Date(),
                    comment = it,
                )
            },
        )
    }
}
