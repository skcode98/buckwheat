package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.base.CheckedRow
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.di.SettingsRepository
import kotlinx.coroutines.launch

const val HOME_SWIPE_SHEET = "settings.homeSwipe"

@Composable
fun homeSwipeDirectionLabel(direction: HomeSwipeDirection): String = stringResource(
    when (direction) {
        HomeSwipeDirection.UP -> R.string.home_swipe_up
        HomeSwipeDirection.DOWN -> R.string.home_swipe_down
        HomeSwipeDirection.LEFT -> R.string.home_swipe_left
        HomeSwipeDirection.RIGHT -> R.string.home_swipe_right
    }
)

@Composable
fun homeSwipeDestinationLabel(destination: HomeSwipeDestination): String = stringResource(
    when (destination) {
        HomeSwipeDestination.NONE -> R.string.home_swipe_none
        HomeSwipeDestination.HISTORY -> R.string.history_title
        HomeSwipeDestination.ANALYTICS -> R.string.analytics_title
        HomeSwipeDestination.BUDGET -> R.string.wallet_title
        HomeSwipeDestination.SETTINGS -> R.string.settings_title
        HomeSwipeDestination.FORECAST -> R.string.forecast_title
        HomeSwipeDestination.REPORTS -> R.string.patterns_title
        HomeSwipeDestination.GOALS -> R.string.goals_title
        HomeSwipeDestination.SEARCH_HISTORY -> R.string.search_history_title
    }
)

/** Row under Settings > Preferences that opens the Home swipe chooser. */
@Composable
fun HomeSwipeSetting(appViewModel: AppViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val config by remember { repository.getHomeSwipeConfig() }
        .collectAsStateWithLifecycle(initialValue = HomeSwipeConfig.DEFAULT)

    ButtonRow(
        icon = painterResource(R.drawable.ic_equalizer),
        text = stringResource(R.string.home_swipe_title),
        description = stringResource(R.string.home_swipe_desc) + "\n" + stringResource(
            R.string.home_swipe_summary,
            homeSwipeDirectionLabel(HomeSwipeDirection.DOWN),
            homeSwipeDestinationLabel(config.destination(HomeSwipeDirection.DOWN)),
        ),
        endIcon = painterResource(R.drawable.ic_arrow_right),
        onClick = { appViewModel.openSheet(PathState(HOME_SWIPE_SHEET)) },
    )
}

/** Chooser: pick a direction chip, then a destination. Saved immediately. */
@Composable
fun HomeSwipeChooserSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val coroutineScope = rememberCoroutineScope()
    val config by remember { repository.getHomeSwipeConfig() }
        .collectAsStateWithLifecycle(initialValue = HomeSwipeConfig.DEFAULT)
    var direction by remember { mutableStateOf(HomeSwipeDirection.UP) }
    val scrollState = rememberScrollState()

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = LocalBottomSheetScrollState.current.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.home_swipe_title))
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    .horizontalScroll(rememberScrollState()),
            ) {
                // Down is fixed to History and intentionally not configurable.
                HomeSwipeDirection.entries.filter { it != HomeSwipeDirection.DOWN }.forEach { dir ->
                    FilterChip(
                        selected = direction == dir,
                        onClick = { direction = dir },
                        label = {
                            Text(
                                homeSwipeDirectionLabel(dir) + ": " +
                                    homeSwipeDestinationLabel(config.destination(dir))
                            )
                        },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .verticalScroll(scrollState)
                    .padding(bottom = navigationBarHeight),
            ) {
                HomeSwipeDestination.entries.forEach { destination ->
                    CheckedRow(
                        text = homeSwipeDestinationLabel(destination),
                        checked = config.destination(direction) == destination,
                        onValueChange = { checked ->
                            if (checked) {
                                coroutineScope.launch {
                                    repository.setHomeSwipeAction(direction, destination)
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}
