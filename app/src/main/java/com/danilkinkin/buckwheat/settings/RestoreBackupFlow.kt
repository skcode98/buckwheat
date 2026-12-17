package com.danilkinkin.buckwheat.settings

import android.net.Uri
import android.util.Log
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.hilt.navigation.compose.hiltViewModel
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.backup.BackupCrypto
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.errorForReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val RESTORE_MIME_TYPES = arrayOf(
    "application/json",
    "application/octet-stream",
    "text/*",
    "*/*",
)

/**
 * Shared composable that creates the full restore-from-backup flow:
 * file picker -> confirm dialog with loading state -> restore.
 *
 * Returns a lambda to launch the file picker. Call it from any button.
 *
 * Usage:
 * ```
 * val launchRestore = restoreBackupFlow(onRestoreSuccess = { ... })
 * // then in a clickable: launchRestore()
 * ```
 */
@Composable
fun restoreBackupFlow(
    onRestoreSuccess: () -> Unit = {},
    appViewModel: AppViewModel = hiltViewModel(),
    backupRestoreViewModel: BackupRestoreViewModel = hiltViewModel(),
    activityResultRegistryOwner: ActivityResultRegistryOwner? = null,
): () -> Unit {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val snackBarRestoreSuccess = stringResource(R.string.restore_success)
    val snackBarRestoreFailed = stringResource(R.string.restore_failed)
    val snackBarRestoreInvalid = stringResource(R.string.restore_invalid)

    var showRestoreConfirm by remember { mutableStateOf(false) }
    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    var pendingEncryptedBytes by remember { mutableStateOf<ByteArray?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var passwordText by remember { mutableStateOf("") }
    var isRestoring by remember { mutableStateOf(false) }

    fun handleSelectedBackup(uri: Uri?) {
        if (uri == null) {
            Log.i("BackupRestore", "Backup picker was cancelled")
            return
        }

        coroutineScope.launch {
            try {
                Log.i("BackupRestore", "Backup file selected; reading content")
                // Reading a possibly large backup file must never run on the main thread,
                // otherwise the UI blocks and the system reports an ANR.
                val bytes = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Unable to open selected backup file")
                    input.use { stream ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        val limit = 50 * 1024 * 1024
                        while (true) {
                            val read = stream.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > limit) throw IllegalStateException("Backup file too large")
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    }
                }

                if (BackupCrypto.isEncrypted(bytes)) {
                    pendingEncryptedBytes = bytes
                    passwordText = ""
                    showPasswordDialog = true
                } else {
                    pendingRestoreJson = bytes.toString(Charsets.UTF_8)
                    showRestoreConfirm = true
                }
            } catch (e: Exception) {
                Log.e("BackupRestore", "Failed to read selected backup file", e)
                context.errorForReport = e.stackTraceToString()
                appViewModel.showSnackbar(snackBarRestoreFailed)
            }
        }
    }

    var getBackupLauncher: ManagedActivityResultLauncher<String, Uri?>? = null
    var openBackupLauncher: ManagedActivityResultLauncher<Array<String>, Uri?>? = null

    if (activityResultRegistryOwner != null) {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides activityResultRegistryOwner) {
            getBackupLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.GetContent(),
                onResult = ::handleSelectedBackup,
            )
            openBackupLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
                onResult = ::handleSelectedBackup,
            )
        }
    } else {
        getBackupLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent(),
            onResult = ::handleSelectedBackup,
        )
        openBackupLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
            onResult = ::handleSelectedBackup,
        )
    }

    if (showPasswordDialog) {
        AlertDialog(
            onDismissRequest = {
                showPasswordDialog = false
                pendingEncryptedBytes = null
                passwordText = ""
            },
            title = { Text(stringResource(R.string.backup_password_title)) },
            text = {
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    value = passwordText,
                    onValueChange = { passwordText = it },
                    label = { Text(stringResource(R.string.backup_password_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val bytes = pendingEncryptedBytes ?: return@Button
                        coroutineScope.launch {
                            try {
                                val json = withContext(Dispatchers.IO) {
                                    BackupCrypto.decrypt(bytes, passwordText)
                                        .toString(Charsets.UTF_8)
                                }
                                pendingRestoreJson = json
                                pendingEncryptedBytes = null
                                passwordText = ""
                                showPasswordDialog = false
                                showRestoreConfirm = true
                            } catch (e: Exception) {
                                appViewModel.showSnackbar(snackBarRestoreInvalid)
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.backup_unlock))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPasswordDialog = false
                        pendingEncryptedBytes = null
                        passwordText = ""
                    },
                ) {
                    Text(stringResource(R.string.restore_cancel))
                }
            },
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = {
                if (!isRestoring) {
                    showRestoreConfirm = false
                    pendingRestoreJson = null
                }
            },
            title = { Text(stringResource(R.string.restore_confirm_title)) },
            text = {
                if (isRestoring) {
                    CircularProgressIndicator()
                } else {
                    Text(stringResource(R.string.restore_confirm_message))
                }
            },
            confirmButton = {
                Button(
                    enabled = !isRestoring,
                    onClick = {
                        val json = pendingRestoreJson
                        isRestoring = true
                        coroutineScope.launch {
                            try {
                                // JSON parsing, database wipe and re-insert are all heavy;
                                // keep them off the main thread so the dialog stays responsive.
                                val restored = json != null && withContext(Dispatchers.IO) {
                                    backupRestoreViewModel.restoreBackup(json)
                                }
                                showRestoreConfirm = false
                                pendingRestoreJson = null
                                isRestoring = false
                                if (restored) {
                                    appViewModel.showSnackbar(snackBarRestoreSuccess)
                                    onRestoreSuccess()
                                } else {
                                    appViewModel.showSnackbar(snackBarRestoreInvalid)
                                }
                            } catch (e: Exception) {
                                Log.e("BackupRestore", "Failed to restore backup", e)
                                context.errorForReport = e.stackTraceToString()
                                appViewModel.showSnackbar(snackBarRestoreFailed)
                                isRestoring = false
                                showRestoreConfirm = false
                                pendingRestoreJson = null
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.restore_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isRestoring,
                    onClick = {
                        showRestoreConfirm = false
                        pendingRestoreJson = null
                    },
                ) {
                    Text(stringResource(R.string.restore_cancel))
                }
            },
        )
    }

    return {
        Log.i("BackupRestore", "Restore button clicked; launching backup picker")
        try {
            openBackupLauncher?.launch(RESTORE_MIME_TYPES)
                ?: run {
                    Log.e("BackupRestore", "OpenDocument launcher was not registered")
                    appViewModel.showSnackbar(snackBarRestoreFailed)
                }
        } catch (e: Exception) {
            Log.w("BackupRestore", "OpenDocument picker launch failed; trying GetContent", e)
            try {
                getBackupLauncher?.launch("*/*")
                    ?: run {
                        Log.e("BackupRestore", "GetContent launcher was not registered")
                        appViewModel.showSnackbar(snackBarRestoreFailed)
                    }
            } catch (fallbackException: Exception) {
                fallbackException.addSuppressed(e)
                Log.e("BackupRestore", "All backup picker launch attempts failed", fallbackException)
                context.errorForReport = fallbackException.stackTraceToString()
                appViewModel.showSnackbar(snackBarRestoreFailed)
            }
        }
    }
}
