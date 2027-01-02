package com.danilkinkin.buckwheat.history

import android.content.Context
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.danilkinkin.buckwheat.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danilkinkin.buckwheat.analytics.categoriesChart.categoryColorPalette
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.categories.categoryKey
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionStatus
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.CategoryOverrides
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.LocalCategoryOverrides
import com.danilkinkin.buckwheat.ui.LocalUiDensity
import com.danilkinkin.buckwheat.ui.colorExpense
import com.danilkinkin.buckwheat.ui.colorFor
import com.danilkinkin.buckwheat.ui.colorIncome
import com.danilkinkin.buckwheat.ui.colorOnEditor
import com.danilkinkin.buckwheat.ui.isNightMode
import com.danilkinkin.buckwheat.ui.motionDuration
import com.danilkinkin.buckwheat.ui.overrideName
import com.danilkinkin.buckwheat.util.HarmonizedColorPalette
import com.danilkinkin.buckwheat.util.maskAmountText
import com.danilkinkin.buckwheat.util.numberFormat
import com.danilkinkin.buckwheat.util.prettyDate
import java.math.BigDecimal
import java.util.Date

internal fun categoryLabelFor(
    context: Context,
    transaction: Transaction,
    categoryEmojis: Map<String, String>,
    overrides: CategoryOverrides = CategoryOverrides.EMPTY,
): Pair<String, String>? {
    val key = categoryKey(transaction)
    val automaticEmoji = when (key) {
        is CategoryKey.BuiltIn -> key.category.emoji
        is CategoryKey.Custom -> SpendCategory.emojiFor(key.name, categoryEmojis[key.name])
    }
    val name = when (key) {
        is CategoryKey.BuiltIn -> context.getString(key.category.labelRes)
        is CategoryKey.Custom -> key.name
    }
    return overrides.emoji(key.overrideName(), automaticEmoji) to name
}

@Composable
internal fun timelinePaletteFor(transaction: Transaction): HarmonizedColorPalette {
    val key = categoryKey(transaction)
    val overrides = LocalCategoryOverrides.current
    val directionColor = when (transaction.type) {
        TransactionType.INCOME -> colorIncome
        TransactionType.SPENT -> colorExpense
        else -> null
    }
    // Direction is the only signal when the transaction has no spend category; categorized
    // spends keep their category hue on the timeline. An explicit OTHER override wins.
    return if (
        directionColor != null &&
        key == CategoryKey.BuiltIn(SpendCategory.OTHER) &&
        overrides[key.overrideName()] == null
    ) {
        categoryColorPalette(directionColor, isNightMode())
    } else {
        timelinePaletteFor(key)
    }
}

@Composable
internal fun timelinePaletteFor(key: CategoryKey): HarmonizedColorPalette {
    val darkTheme = isNightMode()
    val highContrast = LocalAppearance.current.highContrast
    val overrides = LocalCategoryOverrides.current
    return categoryColorPalette(
        overrides.colorFor(key.overrideName(), darkTheme, highContrast),
        darkTheme,
    )
}

@Composable
internal fun TimelineRail(
    palette: HarmonizedColorPalette,
    emoji: String,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .width(36.dp)
            .fillMaxHeight(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (!isLast) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(2.dp)
                    .background(palette.main.copy(alpha = 0.22f)),
            )
        }
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .size(28.dp)
                .background(palette.main.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = emoji,
                fontSize = 14.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun CategoryFlipContainer(
    emoji: String,
    categoryName: String,
    palette: HarmonizedColorPalette,
    modifier: Modifier = Modifier,
) {
    var isFlipped by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = tween(motionDuration(400), easing = FastOutSlowInEasing),
        label = "flipRotation",
    )

    Box(
        modifier = modifier
            .size(28.dp)
            .graphicsLayer {
                rotationY = rotation
                cameraDistance = 12f * density
            }
            .clip(RoundedCornerShape(8.dp))
            .background(palette.main.copy(alpha = 0.15f))
            .clickable { isFlipped = !isFlipped },
        contentAlignment = Alignment.Center,
    ) {
        if (rotation < 90f) {
            Text(text = emoji, fontSize = 14.sp, maxLines = 1)
        } else {
            Text(
                text = categoryName.take(2),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = palette.main,
                maxLines = 1,
                modifier = Modifier.graphicsLayer { rotationY = 180f },
            )
        }
    }
}

@Composable
internal fun TimelineRowContent(
    transaction: Transaction,
    currency: ExtendCurrency,
    modifier: Modifier = Modifier,
    category: Pair<String, String>? = null,
    accountName: String? = null,
    accountColor: Color? = null,
    maskAmount: Boolean = false,
    endPadding: androidx.compose.ui.unit.Dp? = null,
) {
    val context = LocalContext.current
    val spacing = LocalAppearance.current.spacing
    val density = LocalUiDensity.current
    val palette = timelinePaletteFor(transaction)
    val name = category?.second ?: ""
    val text = com.danilkinkin.buckwheat.data.entities.SpendText.parse(
        transaction.comment, transaction.note, com.danilkinkin.buckwheat.ui.LocalSplitSpendNotes.current,
    )
    val comment = text.tag
    val time = prettyDate(transaction.date, showTime = true, forceHideDate = true)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = spacing.gutter,
                end = endPadding ?: spacing.gutter,
                top = spacing.rowPadding + density.rowPadding,
                bottom = spacing.rowPadding + density.rowPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryFlipContainer(
            emoji = category?.first ?: SpendCategory.DEFAULT_EMOJI,
            categoryName = name,
            palette = palette,
        )
        Spacer(Modifier.width(spacing.rowPadding))
        Column(Modifier.weight(1f)) {
            Text(
                text = comment.ifBlank { name },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = colorOnEditor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            if (com.danilkinkin.buckwheat.ui.LocalTransactionNotesEnabled.current && text.note.isNotBlank()) {
                Text(
                    text = text.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = buildList {
                        if (comment.isNotBlank() && name.isNotBlank()) add(name)
                        add(time)
                    }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!accountName.isNullOrBlank()) {
                    Text(
                        text = " · ",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(
                        Modifier
                            .size(8.dp)
                            .background(
                                accountColor ?: MaterialTheme.colorScheme.primary,
                                CircleShape,
                            ),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = accountName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val statusLabel = when (transaction.status) {
                    TransactionStatus.PENDING -> stringResource(R.string.transaction_status_pending)
                    TransactionStatus.VOIDED -> stringResource(R.string.transaction_status_voided)
                    TransactionStatus.RECONCILED -> stringResource(R.string.transaction_status_reconciled)
                    TransactionStatus.UNRECONCILED -> stringResource(R.string.transaction_status_unreconciled)
                    null -> null
                }
                if (statusLabel != null) {
                    Text(
                        text = " \u00B7 $statusLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(spacing.rowPadding))
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(14.dp),
        ) {
            Text(
                text = numberFormat(context, transaction.value, currency = currency)
                    .let { if (maskAmount) maskAmountText(it) else it },
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            )
        }
    }
}

@Preview(name = "With category", widthDp = 340)
@Composable
private fun PreviewWithCategory() {
    BuckwheatTheme {
        TimelineRowContent(
            transaction = Transaction(
                type = TransactionType.SPENT,
                value = BigDecimal("500"),
                date = Date(),
                comment = "Lunch at a cafe",
            ),
            currency = ExtendCurrency.none(),
        )
    }
}

@Preview(name = "Commentless", widthDp = 340)
@Composable
private fun PreviewCommentless() {
    BuckwheatTheme {
        TimelineRowContent(
            transaction = Transaction(
                type = TransactionType.SPENT,
                value = BigDecimal("120"),
                date = Date(),
                comment = "metro",
            ),
            currency = ExtendCurrency.none(),
        )
    }
}
