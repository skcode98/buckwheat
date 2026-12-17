package com.danilkinkin.buckwheat.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.saveAppearance
import java.io.IOException
import kotlinx.coroutines.launch

const val SETTINGS_CHANGE_THEME_SHEET = "settings.changeTheme"

@Composable
fun ThemeSwitcher(appViewModel: AppViewModel = hiltViewModel()) {
    ButtonRow(
        icon = painterResource(R.drawable.ic_dark_mode),
        text = stringResource(R.string.settings_section_appearance),
        description = stringResource(R.string.appearance_summary),
        endIcon = painterResource(R.drawable.ic_arrow_right),
        onClick = { appViewModel.openSheet(PathState(SETTINGS_CHANGE_THEME_SHEET)) },
    )
}

@Composable
fun ThemeSwitcherDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Surface(Modifier.padding(top = LocalBottomSheetScrollState.current.topPadding)) {
        AppearancePanel(LocalAppearance.current, saving, failed) { draft ->
            saving = true
            failed = false
            scope.launch {
                try {
                    saveAppearance(context, draft)
                    onClose()
                } catch (_: IOException) {
                    failed = true
                } finally {
                    saving = false
                }
            }
        }
    }
}
