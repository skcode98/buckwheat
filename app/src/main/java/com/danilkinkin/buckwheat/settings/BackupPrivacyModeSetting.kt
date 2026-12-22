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
import com.danilkinkin.buckwheat.backup.BackupMode
import com.danilkinkin.buckwheat.base.ButtonRow
import com.danilkinkin.buckwheat.base.CheckedRow
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.di.SettingsRepository
import kotlinx.coroutines.launch

const val BACKUP_PRIVACY_MODE_SHEET = "settings.backupPrivacyMode"

@Composable
fun backupPrivacyModeLabel(mode: BackupMode): String = stringResource(
    when (mode) {
        BackupMode.FULL -> R.string.backup_mode_full
        BackupMode.MASKED -> R.string.backup_mode_masked
        BackupMode.ANONYMOUS -> R.string.backup_mode_anonymous
    },
)

@Composable
fun backupPrivacyModeDescription(mode: BackupMode): String = stringResource(
    when (mode) {
        BackupMode.FULL -> R.string.backup_mode_full_desc
        BackupMode.MASKED -> R.string.backup_mode_masked_desc
        BackupMode.ANONYMOUS -> R.string.backup_mode_anonymous_desc
    },
)

/** Row under Settings > Preferences that opens the default backup privacy chooser. */
@Composable
fun BackupPrivacyModeSetting(appViewModel: AppViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val mode by remember { repository.getBackupPrivacyMode() }
        .collectAsStateWithLifecycle(initialValue = BackupMode.DEFAULT)

    ButtonRow(
        icon = painterResource(R.drawable.ic_file_upload),
        text = stringResource(R.string.backup_default_privacy_title),
        description = stringResource(R.string.backup_default_privacy_desc),
        endCaption = backupPrivacyModeLabel(mode),
        endIcon = painterResource(R.drawable.ic_arrow_right),
        onClick = { appViewModel.openSheet(PathState(BACKUP_PRIVACY_MODE_SHEET)) },
    )
}

/** Chooser sheet listing every export privacy mode by its existing backup names. */
@Composable
fun BackupPrivacyModeChooserSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val coroutineScope = rememberCoroutineScope()
    val mode by remember { repository.getBackupPrivacyMode() }
        .collectAsStateWithLifecycle(initialValue = BackupMode.DEFAULT)
    val scrollState = rememberScrollState()

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    Surface(Modifier.padding(top = LocalBottomSheetScrollState.current.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.backup_default_privacy_title))
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .verticalScroll(scrollState)
                    .padding(bottom = navigationBarHeight),
            ) {
                BackupMode.entries.forEach { candidate ->
                    CheckedRow(
                        text = backupPrivacyModeLabel(candidate),
                        description = backupPrivacyModeDescription(candidate),
                        checked = mode == candidate,
                        onValueChange = {
                            coroutineScope.launch {
                                repository.setBackupPrivacyMode(candidate)
                                onClose()
                            }
                        },
                    )
                }
            }
        }
    }
}
