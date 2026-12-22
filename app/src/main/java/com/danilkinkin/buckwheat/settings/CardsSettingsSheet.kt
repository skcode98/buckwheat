package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.di.SettingsRepository
import kotlinx.coroutines.launch

const val CARDS_SETTINGS_SHEET = "cardsSettings"

/**
 * Visibility + order editor for the Home and Analytics cards. Each card row has an
 * up/down move control (left disabled at the edges) and a visibility switch; moving
 * keeps a card's hidden state, and a hidden card stays listed so it can be re-enabled.
 */
@Composable
fun CardsSettingsSheet() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { SettingsRepository(context) }
    val homeCards by remember { repository.getHomeCardsLayout() }
        .collectAsStateWithLifecycle(initialValue = CardLayout.defaultLayout(HOME_CARD_DEFAULT_ORDER))
    val analyticsCards by remember { repository.getAnalyticsCardsLayout() }
        .collectAsStateWithLifecycle(initialValue = CardLayout.defaultLayout(ANALYTICS_CARD_DEFAULT_ORDER))

    Surface(Modifier.padding(top = LocalBottomSheetScrollState.current.topPadding)) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = LocalWindowInsets.current.calculateBottomPadding()),
        ) {
            SheetHeading(stringResource(R.string.cards_settings_title))
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(R.string.cards_settings_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CardSection(
                    title = R.string.cards_settings_home,
                    layout = homeCards,
                    label = { card ->
                        stringResource(
                            when (card) {
                                HomeCard.BUDGET -> R.string.cards_home_budget
                                HomeCard.CAPTURE_REVIEW -> R.string.cards_home_capture_review
                            }
                        )
                    },
                    onToggle = { card ->
                        scope.launch { repository.setHomeCardsLayout(homeCards.toggle(card)) }
                    },
                    onMove = { card, delta ->
                        scope.launch {
                            repository.setHomeCardsLayout(
                                if (delta < 0) homeCards.moveUp(card) else homeCards.moveDown(card),
                            )
                        }
                    },
                    onReset = {
                        scope.launch {
                            repository.setHomeCardsLayout(homeCards.reset(HOME_CARD_DEFAULT_ORDER))
                        }
                    },
                )
                CardSection(
                    title = R.string.cards_settings_analytics,
                    layout = analyticsCards,
                    label = { card ->
                        stringResource(
                            when (card) {
                                AnalyticsCard.PERIOD_SWITCHER -> R.string.cards_analytics_period_switcher
                                AnalyticsCard.HERO_SUMMARY -> R.string.cards_analytics_hero_summary
                                AnalyticsCard.BUDGET_PAUSED -> R.string.cards_analytics_budget_paused
                                AnalyticsCard.WHOLE_BUDGET -> R.string.cards_analytics_whole_budget
                                AnalyticsCard.REST_AND_DAYS -> R.string.cards_analytics_rest_and_days
                                AnalyticsCard.MIN_MAX_SPENT -> R.string.cards_analytics_min_max_spent
                                AnalyticsCard.SPENDS_COUNT -> R.string.cards_analytics_spends_count
                                AnalyticsCard.SPENDS_CALENDAR -> R.string.cards_analytics_spends_calendar
                                AnalyticsCard.SPEND_CATEGORIES -> R.string.cards_analytics_spend_categories
                                AnalyticsCard.CATEGORIES_CHART -> R.string.cards_analytics_categories_chart
                                AnalyticsCard.SPENDS_TREND -> R.string.cards_analytics_spends_trend
                                AnalyticsCard.SPENDS_WEEKDAY -> R.string.cards_analytics_spends_weekday
                                AnalyticsCard.COMPARE_LAST_PERIOD -> R.string.cards_analytics_compare_last_period
                                AnalyticsCard.INSIGHTS -> R.string.cards_analytics_insights
                            }
                        )
                    },
                    onToggle = { card ->
                        scope.launch { repository.setAnalyticsCardsLayout(analyticsCards.toggle(card)) }
                    },
                    onMove = { card, delta ->
                        scope.launch {
                            repository.setAnalyticsCardsLayout(
                                if (delta < 0) analyticsCards.moveUp(card) else analyticsCards.moveDown(card),
                            )
                        }
                    },
                    onReset = {
                        scope.launch {
                            repository.setAnalyticsCardsLayout(
                                analyticsCards.reset(ANALYTICS_CARD_DEFAULT_ORDER),
                            )
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun <T : Enum<T>> CardSection(
    title: Int,
    layout: CardLayout<T>,
    label: @Composable (T) -> String,
    onToggle: (T) -> Unit,
    onMove: (T, Int) -> Unit,
    onReset: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            TextButton(onClick = onReset) {
                Text(stringResource(R.string.cards_settings_reset))
            }
        }
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                layout.order.forEachIndexed { index, card ->
                    val text = label(card)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onMove(card, -1) },
                            enabled = index > 0,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_up),
                                contentDescription = stringResource(R.string.categories_management_move_up),
                            )
                        }
                        IconButton(
                            onClick = { onMove(card, 1) },
                            enabled = index < layout.order.lastIndex,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_down),
                                contentDescription = stringResource(R.string.categories_management_move_down),
                            )
                        }
                        Switch(
                            checked = layout.isVisible(card),
                            onCheckedChange = { onToggle(card) },
                            modifier = Modifier.semantics { contentDescription = text },
                        )
                    }
                    if (index != layout.order.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}
