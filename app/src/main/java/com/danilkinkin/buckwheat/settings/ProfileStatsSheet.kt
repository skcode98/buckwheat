package com.danilkinkin.buckwheat.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.SpendsViewModel
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.archivedWithoutActiveCopies
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.featureCardColors
import com.danilkinkin.buckwheat.ui.featureCardShape
import com.danilkinkin.buckwheat.ui.motionDuration
import com.danilkinkin.buckwheat.util.numberFormat
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

const val PROFILE_STATS_SHEET = "settings.profileStats"

@Composable
internal fun rememberProfileStats(spendsViewModel: SpendsViewModel): ProfileStats {
    val activeSpends by spendsViewModel.spends.collectAsStateWithLifecycle(emptyList())
    val archived by spendsViewModel.archivedTransactions.collectAsStateWithLifecycle()
    return remember(activeSpends, archived) {
        // Archived periods keep copies of rows that may still be active: dedupe first.
        val archivedNoCopies = archivedWithoutActiveCopies(
            activeSpends,
            archived.map { it.toTransaction() },
        )
        buildProfileStats(
            archivedNoCopies + activeSpends.filter { it.type == TransactionType.SPENT },
        )
    }
}

@Composable
internal fun ProfileStatsSheet(
    model: SpendsViewModel,
    onBack: () -> Unit,
) {
    val stats = rememberProfileStats(model)
    val currency by model.currency.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        ProfileStatsContent(stats = stats, currency = currency, onBack = onBack)
    }
}

/** Entry point on Settings: surfaces the all-time story before the editor sheet. */
@Composable
internal fun ProfileStatsPreview(
    stats: ProfileStats,
    currency: ExtendCurrency,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val spacing = LocalAppearance.current.spacing
    val colors = MaterialTheme.colorScheme
    val memberSince = stats.memberSince
    val dateFormatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val subtitle = if (memberSince == null) {
        stringResource(R.string.profile_stats_empty_short)
    } else {
        stringResource(R.string.profile_stats_preview_subtitle, dateFormatter.format(memberSince))
    }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.gutter),
        shape = featureCardShape,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = colors.onPrimaryContainer.copy(alpha = 0.12f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_analytics),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = colors.onPrimaryContainer,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.profile_stats_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onPrimaryContainer.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (memberSince != null) {
                Text(
                    text = numberFormat(context, stats.totalSpend, currency, exact = true),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_arrow_right),
                contentDescription = stringResource(R.string.profile_stats_open),
                modifier = Modifier.size(18.dp),
                tint = colors.onPrimaryContainer.copy(alpha = 0.78f),
            )
        }
    }
}

@Composable
private fun ProfileStatsContent(
    stats: ProfileStats,
    currency: ExtendCurrency,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val money: (BigDecimal) -> String = { value ->
        numberFormat(context, value, currency, exact = true)
    }
    val dateFormatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val monthFormatter = remember { DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()) }
    val colors = MaterialTheme.colorScheme
    val memberSince = stats.memberSince
    val entrance = remember { Animatable(0f) }
    val entranceMillis = motionDuration(900)
    LaunchedEffect(stats) {
        entrance.snapTo(0f)
        entrance.animateTo(1f, tween(entranceMillis))
    }
    val progress = entrance.value

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(
                top = LocalBottomSheetScrollState.current.topPadding,
                bottom = LocalWindowInsets.current.calculateBottomPadding(),
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.bill_close),
                )
            }
            Surface(
                modifier = Modifier.size(36.dp),
                shape = CircleShape,
                color = colors.secondaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_analytics),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = colors.onSecondaryContainer,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.profile_stats_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (memberSince == null) {
            EmptyStatsCard(progress = progress)
        } else {
            StatsHero(
                stats = stats,
                money = money,
                dateFormatter = dateFormatter,
                progress = progress,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatTile(
                    modifier = Modifier.weight(1f),
                    iconRes = R.drawable.ic_calendar,
                    label = stringResource(R.string.profile_stats_member_since),
                    value = dateFormatter.format(memberSince),
                    container = colors.secondaryContainer,
                )
                StatTile(
                    modifier = Modifier.weight(1f),
                    iconRes = R.drawable.ic_clock,
                    label = stringResource(R.string.profile_stats_days),
                    value = stats.daysManaged.toString(),
                    container = colors.tertiaryContainer,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                stats.topCategory?.let { (key, total) ->
                    val label = when (key) {
                        is CategoryKey.BuiltIn -> stringResource(key.category.labelRes)
                        is CategoryKey.Custom -> key.name
                    }
                    StatTile(
                        modifier = Modifier.weight(1f),
                        iconRes = R.drawable.ic_money,
                        label = stringResource(R.string.profile_stats_top_category),
                        value = label,
                        caption = money(total),
                        container = colors.primaryContainer,
                    )
                }
                stats.biggestSpend?.let { biggest ->
                    StatTile(
                        modifier = Modifier.weight(1f),
                        iconRes = R.drawable.ic_equalizer,
                        label = stringResource(R.string.profile_stats_biggest),
                        value = money(biggest.amount),
                        caption = listOfNotNull(
                            biggest.label.ifBlank { null },
                            dateFormatter.format(biggest.date),
                        ).joinToString(" · "),
                        container = colors.surfaceContainerHigh,
                    )
                }
            }

            if (stats.topItems.isNotEmpty()) {
                SectionHeading(R.string.profile_stats_top_items, R.drawable.ic_analytics)
                val topTotal = stats.topItems.first().total
                stats.topItems.forEachIndexed { index, item ->
                    TopItemCard(
                        rank = index + 1,
                        item = item,
                        fraction = if (topTotal > BigDecimal.ZERO) {
                            item.total.divide(topTotal, 4, java.math.RoundingMode.HALF_UP)
                                .toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        },
                        progress = progress,
                        money = money,
                    )
                }
            }

            if (stats.topMonths.isNotEmpty()) {
                SectionHeading(R.string.profile_stats_top_months, R.drawable.ic_calendar)
                TopMonthsChart(
                    months = stats.topMonths,
                    monthFormatter = monthFormatter,
                    money = money,
                    progress = progress,
                )
            }
        }
    }
}

@Composable
private fun SectionHeading(titleRes: Int, iconRes: Int) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            modifier = Modifier.size(28.dp),
            shape = CircleShape,
            color = colors.secondaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = colors.onSecondaryContainer,
                )
            }
        }
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun StatsHero(
    stats: ProfileStats,
    money: (BigDecimal) -> String,
    dateFormatter: DateTimeFormatter,
    progress: Float,
) {
    val colors = MaterialTheme.colorScheme
    val displayedTotal = stats.totalSpend.multiply(BigDecimal.valueOf(progress.toDouble()))
    val memberSince = stats.memberSince ?: return
    val heroDuration = motionDuration(220)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.primaryContainer,
    ) {
        Box {
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.profile_stats_total),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onPrimaryContainer.copy(alpha = 0.82f),
                    )
                    Surface(
                        shape = CircleShape,
                        color = colors.onPrimaryContainer.copy(alpha = 0.10f),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.profile_stats_since_format,
                                dateFormatter.format(memberSince),
                            ),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onPrimaryContainer,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        AnimatedContent(
                            targetState = money(displayedTotal),
                            transitionSpec = {
                                fadeIn(tween(heroDuration)) togetherWith fadeOut(tween(heroDuration))
                            },
                            label = "profile_total_spend",
                        ) { value ->
                            Text(
                                text = value,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = pluralStringResource(
                                R.plurals.profile_stats_days_managing,
                                stats.daysManaged.toInt(),
                                stats.daysManaged.toString(),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onPrimaryContainer.copy(alpha = 0.78f),
                        )
                    }
                    MoneyOrb(
                        progress = progress,
                        modifier = Modifier.size(124.dp),
                    )
                }
                if (stats.topMonths.isNotEmpty()) {
                    val bestMonth = stats.topMonths.first()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_analytics),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = colors.onPrimaryContainer.copy(alpha = 0.82f),
                        )
                        Text(
                            text = stringResource(
                                R.string.profile_stats_best_month,
                                DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())
                                    .format(bestMonth.first.atDay(1)),
                                money(bestMonth.second),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Friendly canvas coin: rings sweep in, particles settle, the face lands last. */
@Composable
private fun MoneyOrb(progress: Float, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.28f
        val eased = progress.coerceIn(0f, 1f)

        drawCircle(colors.onPrimaryContainer.copy(alpha = 0.06f), radius * 1.8f, center)
        drawCircle(
            colors.onPrimaryContainer.copy(alpha = 0.16f),
            radius * 1.38f,
            center,
            style = Stroke(1.5.dp.toPx()),
        )
        val ringSize = Size(radius * 2.76f, radius * 2.76f)
        val ringTopLeft = Offset(center.x - radius * 1.38f, center.y - radius * 1.38f)
        drawArc(
            color = colors.tertiary,
            startAngle = -90f,
            sweepAngle = 300f * eased,
            useCenter = false,
            topLeft = ringTopLeft,
            size = ringSize,
            style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
        )

        val orbitAngles = listOf(0f, 120f, 240f)
        val orbitColors = listOf(colors.tertiary, colors.primary, colors.secondary)
        orbitAngles.forEachIndexed { index, start ->
            val angle = Math.toRadians((start + eased * 300f).toDouble())
            val point = Offset(
                center.x + cos(angle).toFloat() * radius * 1.38f,
                center.y + sin(angle).toFloat() * radius * 1.38f,
            )
            drawCircle(orbitColors[index], 4.dp.toPx(), point)
            drawCircle(colors.primaryContainer, 1.7.dp.toPx(), point)
        }

        val coinRadius = radius * (0.55f + 0.45f * eased)
        drawCircle(colors.primary.copy(alpha = 0.25f), coinRadius * 1.08f, center)
        drawCircle(colors.primary, coinRadius, center)
        drawCircle(
            colors.onPrimary.copy(alpha = 0.35f),
            coinRadius * 0.78f,
            center,
            style = Stroke(1.5.dp.toPx()),
        )

        val faceAlpha = ((eased - 0.35f) / 0.65f).coerceIn(0f, 1f)
        if (faceAlpha > 0f) {
            val face = colors.onPrimary.copy(alpha = faceAlpha)
            val eyeY = center.y - coinRadius * 0.12f
            drawCircle(face, coinRadius * 0.10f, Offset(center.x - coinRadius * 0.30f, eyeY))
            drawCircle(face, coinRadius * 0.10f, Offset(center.x + coinRadius * 0.30f, eyeY))
            drawArc(
                color = face,
                startAngle = 20f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(center.x - coinRadius * 0.32f, center.y - coinRadius * 0.08f),
                size = Size(coinRadius * 0.64f, coinRadius * 0.48f),
                style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round),
            )
            drawCircle(
                colors.tertiary.copy(alpha = 0.55f * faceAlpha),
                coinRadius * 0.12f,
                Offset(center.x - coinRadius * 0.48f, center.y + coinRadius * 0.12f),
            )
            drawCircle(
                colors.tertiary.copy(alpha = 0.55f * faceAlpha),
                coinRadius * 0.12f,
                Offset(center.x + coinRadius * 0.48f, center.y + coinRadius * 0.12f),
            )
        }
    }
}

@Composable
private fun StatTile(
    modifier: Modifier,
    iconRes: Int,
    label: String,
    value: String,
    container: Color,
    caption: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = featureCardShape,
        color = colors.surfaceContainer,
    ) {
        Column(
            Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                modifier = Modifier.size(32.dp),
                shape = CircleShape,
                color = container,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = colors.onSurface,
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!caption.isNullOrBlank()) {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TopItemCard(
    rank: Int,
    item: ProfileTopItem,
    fraction: Float,
    progress: Float,
    money: (BigDecimal) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val animatedFraction = (fraction * progress).coerceIn(0f, 1f)
    val accent = when (rank) {
        1 -> colors.primaryContainer
        2 -> colors.secondaryContainer
        else -> colors.tertiaryContainer
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = CircleShape,
                    color = accent,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = rank.toString(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = pluralStringResource(
                            R.plurals.profile_stats_spends_count,
                            item.count,
                            item.count,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Text(
                    text = money(item.total),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            LinearProgressIndicator(
                progress = { animatedFraction },
                color = colors.primary,
                trackColor = colors.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
            )
        }
    }
}

@Composable
private fun TopMonthsChart(
    months: List<Pair<YearMonth, BigDecimal>>,
    monthFormatter: DateTimeFormatter,
    money: (BigDecimal) -> String,
    progress: Float,
) {
    val colors = MaterialTheme.colorScheme
    val maxValue = months.maxOf { it.second }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp),
            ) {
                val baseline = size.height - 4.dp.toPx()
                val count = months.size
                val slot = size.width / count.coerceAtLeast(1)
                val barWidth = (slot * 0.42f).coerceAtMost(34.dp.toPx())
                drawLine(
                    color = colors.outlineVariant.copy(alpha = 0.6f),
                    start = Offset(0f, baseline),
                    end = Offset(size.width, baseline),
                    strokeWidth = 1.dp.toPx(),
                )
                months.forEachIndexed { index, (_, total) ->
                    val fraction = if (maxValue > BigDecimal.ZERO) {
                        total.divide(maxValue, 4, java.math.RoundingMode.HALF_UP).toFloat()
                    } else {
                        0f
                    }
                    val barHeight = (size.height - 12.dp.toPx()) *
                        fraction.coerceIn(0f, 1f) * progress.coerceIn(0f, 1f)
                    val left = slot * index + (slot - barWidth) / 2f
                    drawRoundRect(
                        color = if (index == 0) colors.primary else colors.secondary.copy(alpha = 0.55f),
                        topLeft = Offset(left, baseline - barHeight),
                        size = Size(barWidth, barHeight.coerceAtLeast(2.dp.toPx())),
                        cornerRadius = CornerRadius(barWidth / 2f),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                months.forEachIndexed { index, (month, total) ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = monthFormatter.format(month.atDay(1)),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = money(total),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (index == 0) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStatsCard(progress: Float) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = featureCardShape,
        colors = featureCardColors(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(108.dp)
                    .clip(CircleShape)
                    .background(colors.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                MoneyOrb(progress = progress, modifier = Modifier.size(88.dp))
            }
            Text(
                text = stringResource(R.string.profile_stats_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}
