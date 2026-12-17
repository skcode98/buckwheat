package com.danilkinkin.buckwheat.settings

import android.net.Uri
import android.util.Log
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.backup.BackupCrypto
import com.danilkinkin.buckwheat.base.TextRow
import com.danilkinkin.buckwheat.data.AppViewModel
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

    val launchRestore = restoreBackupFlow(
        appViewModel = appViewModel,
        backupRestoreViewModel = backupRestoreViewModel,
        activityResultRegistryOwner = activityResultRegistryOwner,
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
        coroutineScope.launch(Dispatchers.IO) {
            isExporting = true
            try {
                val json = backupRestoreViewModel.exportBackup()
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
            showExportPasswordDialog = true
        },
    )
    TextRow(
        icon = painterResource(R.drawable.ic_file_download),
        text = stringResource(R.string.restore_backup),
        endIcon = painterResource(R.drawable.ic_arrow_right),
        modifier = Modifier.clickable { launchRestore() },
    )

    if (showExportPasswordDialog) {
        AlertDialog(
            onDismissRequest = {
                showExportPasswordDialog = false
                exportPassword = ""
            },
            title = { Text(stringResource(R.string.backup_encrypt_title)) },
            text = {
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    value = exportPassword,
                    onValueChange = { exportPassword = it },
                    label = { Text(stringResource(R.string.backup_password_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(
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
