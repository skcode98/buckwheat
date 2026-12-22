package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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

const val LANDING_SCREEN_SHEET = "settings.landingScreen"

@Composable
fun landingScreenLabel(screen: LandingScreen): String = stringResource(
    when (screen) {
        LandingScreen.HOME -> R.string.cards_settings_home
        LandingScreen.HISTORY -> R.string.history_title
        LandingScreen.ANALYTICS -> R.string.analytics_title
        LandingScreen.BUDGET -> R.string.wallet_title
        LandingScreen.SETTINGS -> R.string.settings_title
    },
)

/** Row under Settings > Preferences that opens the landing screen chooser. */
@Composable
fun LandingScreenSetting(appViewModel: AppViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val landingScreen by remember { repository.getLandingScreen() }
        .collectAsStateWithLifecycle(initialValue = LandingScreen.DEFAULT)

    ButtonRow(
        icon = painterResource(R.drawable.ic_home),
        text = stringResource(R.string.settings_landing_screen_title),
        description = stringResource(R.string.settings_landing_screen_desc),
        endCaption = landingScreenLabel(landingScreen),
        endIcon = painterResource(R.drawable.ic_arrow_right),
        onClick = { appViewModel.openSheet(PathState(LANDING_SCREEN_SHEET)) },
    )
}

/** Chooser sheet listing every top-level destination by its existing name. */
@Composable
fun LandingScreenChooserSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val coroutineScope = rememberCoroutineScope()
    val landingScreen by remember { repository.getLandingScreen() }
        .collectAsStateWithLifecycle(initialValue = LandingScreen.DEFAULT)
    val scrollState = rememberScrollState()

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = LocalBottomSheetScrollState.current.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.settings_landing_screen_title))
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .verticalScroll(scrollState)
                    .padding(bottom = navigationBarHeight),
            ) {
                LandingScreen.entries.forEach { screen ->
                    CheckedRow(
                        text = landingScreenLabel(screen),
                        checked = landingScreen == screen,
                        onValueChange = {
                            coroutineScope.launch {
                                repository.setLandingScreen(screen)
                                onClose()
                            }
                        },
                    )
                }
            }
        }
    }
}
