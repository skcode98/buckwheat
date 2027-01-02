package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.ui.PrimaryAction
import android.net.Uri
import android.util.Log
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.backup.BackupCrypto
import com.danilkinkin.buckwheat.backup.BackupMode
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.errorForReport
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun BackupRestoreSetting(
    appViewModel: AppViewModel = hiltViewModel(),
    backupRestoreViewModel: BackupRestoreViewModel = hiltViewModel(),
    activityResultRegistryOwner: ActivityResultRegistryOwner? = null,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val snackBarBackupSuccess = stringResource(R.string.backup_success)
    val snackBarBackupFailed = stringResource(R.string.backup_failed)

    var isExporting by remember { mutableStateOf(false) }
    var showExportPasswordDialog by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var pendingPassword by remember { mutableStateOf("") }
    var exportMode by remember { mutableStateOf(BackupMode.DEFAULT) }
    val settingsRepository = remember { SettingsRepository(context) }
    val defaultExportMode by remember { settingsRepository.getBackupPrivacyMode() }
        .collectAsStateWithLifecycle(initialValue = BackupMode.DEFAULT)

    val launchRestore = restoreBackupFlow(
        appViewModel = appViewModel,
        backupRestoreViewModel = backupRestoreViewModel,
        activityResultRegistryOwner = activityResultRegistryOwner,
        onRestoreSuccess = {
            // Theme, locale and other in-memory settings are cached for the process
            // lifetime; the restored DataStore values need a restart to be visible.
            coroutineScope.launch {
                appViewModel.showSnackbar(context.getString(R.string.restore_restart_required))
            }
        },
    )

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri == null) {
            // SAF cancelled: never keep a typed password around for the next export.
            pendingPassword = ""
            return@rememberLauncherForActivityResult
        }

        // Export + encryption (PBKDF2) can take seconds on slow devices; keep all of it
        // (and the write) off the main thread to avoid ANR.
        val mode = exportMode
        coroutineScope.launch(Dispatchers.IO) {
            isExporting = true
            try {
                val json = backupRestoreViewModel.exportBackup(mode)
                val output = context.contentResolver.openOutputStream(uri)
                if (output == null) {
                    appViewModel.showSnackbar(snackBarBackupFailed)
                    isExporting = false
                    return@launch
                }
                val plainBytes = json.toByteArray(Charsets.UTF_8)
                val bytes = if (pendingPassword.isNotBlank()) {
                    BackupCrypto.encrypt(plainBytes, pendingPassword)
                } else {
                    plainBytes
                }
                pendingPassword = ""
                output.use { it.write(bytes) }
                appViewModel.showSnackbar(snackBarBackupSuccess)
            } catch (e: Exception) {
                Log.e("BackupRestoreSetting", "Backup export failed", e)
                context.errorForReport = e.stackTraceToString()
                appViewModel.showSnackbar(snackBarBackupFailed)
            } finally {
                pendingPassword = ""
                isExporting = false
            }
        }
    }

    TextRow(
        icon = painterResource(R.drawable.ic_file_upload),
        text = stringResource(R.string.backup_data),
        endIcon = if (isExporting) null else painterResource(R.drawable.ic_arrow_right),
        endContent = if (isExporting) {
            { CircularProgressIndicator(strokeWidth = 2.dp) }
        } else null,
        modifier = Modifier.clickable(enabled = !isExporting) {
            // Start from the saved default; the dialog's picker still overrides it
            // for this export only.
            exportMode = defaultExportMode
            showExportPasswordDialog = true
        },
    )
    TextRow(
        icon = painterResource(R.drawable.ic_file_download),
        text = stringResource(R.string.restore_backup),
        endIcon = painterResource(R.drawable.ic_arrow_right),
        modifier = Modifier.clickable(enabled = !isExporting) { launchRestore() },
    )

    val autoBackupEnabled by remember { settingsRepository.getAutoBackupEnabled() }
        .collectAsStateWithLifecycle(initialValue = false)
    val autoBackupFrequency by remember { settingsRepository.getAutoBackupFrequency() }
        .collectAsStateWithLifecycle(initialValue = com.danilkinkin.buckwheat.backup.AutoBackupFrequency.WEEKLY)
    val autoBackupKeep by remember { settingsRepository.getAutoBackupKeep() }
        .collectAsStateWithLifecycle(initialValue = com.danilkinkin.buckwheat.backup.AutoBackupPolicy.DEFAULT_KEEP)
    val autoBackupReminder by remember { settingsRepository.getAutoBackupReminderEnabled() }
        .collectAsStateWithLifecycle(initialValue = true)

    TextRow(
        icon = painterResource(R.drawable.ic_file_upload),
        text = stringResource(R.string.auto_backup_title),
        description = stringResource(R.string.auto_backup_description),
        endContent = {
            androidx.compose.material3.Switch(
                checked = autoBackupEnabled,
                onCheckedChange = { coroutineScope.launch { settingsRepository.setAutoBackupEnabled(it) } },
            )
        },
    )

    if (autoBackupEnabled) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.auto_backup_frequency), modifier = Modifier.weight(1f))
            TextButton(onClick = {
                val next = if (autoBackupFrequency == com.danilkinkin.buckwheat.backup.AutoBackupFrequency.WEEKLY)
                    com.danilkinkin.buckwheat.backup.AutoBackupFrequency.MONTHLY
                else com.danilkinkin.buckwheat.backup.AutoBackupFrequency.WEEKLY
                coroutineScope.launch { settingsRepository.setAutoBackupFrequency(next) }
            }) {
                Text(
                    stringResource(
                        if (autoBackupFrequency == com.danilkinkin.buckwheat.backup.AutoBackupFrequency.WEEKLY)
                            R.string.auto_backup_weekly else R.string.auto_backup_monthly
                    )
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.auto_backup_keep, autoBackupKeep), modifier = Modifier.weight(1f))
            TextButton(onClick = {
                val options = com.danilkinkin.buckwheat.backup.AutoBackupPolicy.KEEP_OPTIONS
                val idx = options.indexOf(autoBackupKeep).let { if (it < 0) 0 else (it + 1) % options.size }
                coroutineScope.launch { settingsRepository.setAutoBackupKeep(options[idx]) }
            }) { Text(stringResource(R.string.auto_backup_keep_change)) }
        }
    }

    TextRow(
        icon = painterResource(R.drawable.ic_notifications),
        text = stringResource(R.string.backup_reminder_title),
        description = stringResource(R.string.backup_reminder_description),
        endContent = {
            androidx.compose.material3.Switch(
                checked = autoBackupReminder,
                onCheckedChange = { coroutineScope.launch { settingsRepository.setAutoBackupReminderEnabled(it) } },
            )
        },
    )

    if (showExportPasswordDialog) {
        ImeAwareAlertDialog(
            onDismissRequest = {
                showExportPasswordDialog = false
                exportPassword = ""
            },
            title = { Text(stringResource(R.string.backup_encrypt_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.backup_contents_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    BackupMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { exportMode = mode },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = exportMode == mode,
                                onClick = { exportMode = mode },
                            )
                            Text(mode.label())
                        }
                    }
                    Text(
                        text = exportMode.description(),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        value = exportPassword,
                        onValueChange = { exportPassword = it },
                        label = { Text(stringResource(R.string.backup_password_hint)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.backup_checksum_notice),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                PrimaryAction(
                    onClick = {
                        pendingPassword = exportPassword
                        showExportPasswordDialog = false
                        exportPassword = ""
                        val date = DateTimeFormatter.ofPattern("yyyy-MM-dd").format(LocalDate.now())
                        val extension = if (pendingPassword.isNotBlank()) "bwenc" else "json"
                        createBackupLauncher.launch("buckwheat-backup-$date.$extension")
                    },
                ) {
                    Text(stringResource(R.string.backup_encrypt_continue))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showExportPasswordDialog = false
                        exportPassword = ""
                    },
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun BackupMode.label(): String = stringResource(
    when (this) {
        BackupMode.FULL -> R.string.backup_mode_full
        BackupMode.MASKED -> R.string.backup_mode_masked
        BackupMode.ANONYMOUS -> R.string.backup_mode_anonymous
    }
)

@Composable
private fun BackupMode.description(): String = stringResource(
    when (this) {
        BackupMode.FULL -> R.string.backup_mode_full_desc
        BackupMode.MASKED -> R.string.backup_mode_masked_desc
        BackupMode.ANONYMOUS -> R.string.backup_mode_anonymous_desc
    }
)
