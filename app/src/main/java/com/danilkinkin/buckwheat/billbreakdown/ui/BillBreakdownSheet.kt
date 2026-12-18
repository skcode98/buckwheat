package com.danilkinkin.buckwheat.billbreakdown.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.billbreakdown.BillBreakdownViewModel
import com.danilkinkin.buckwheat.billbreakdown.BillStage
import com.danilkinkin.buckwheat.billbreakdown.BillUiState
import java.io.File

const val BILL_BREAKDOWN_SHEET = "billBreakdown"

@Composable
fun BillBreakdownSheet(
    transactionUid: Int?,
    pendingMode: Boolean,
    onClose: () -> Unit,
    viewModel: BillBreakdownViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollState = LocalBottomSheetScrollState.current
    val context = LocalContext.current
    var preview by remember { mutableStateOf(false) }
    var captureUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(transactionUid, pendingMode) {
        when {
            transactionUid != null -> viewModel.load(transactionUid)
            pendingMode -> viewModel.loadPending()
        }
    }

    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(viewModel::onImagePicked)
    }
    val captureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) captureUri?.let(viewModel::onImagePicked)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = scrollState.topPadding),
    ) {
        when (state.stage) {
            BillStage.IDLE -> BillIdleContent(
                state = state,
                onScan = {
                    val file = File(context.cacheDir, "bill_capture_${System.currentTimeMillis()}.jpg")
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    captureUri = uri
                    captureLauncher.launch(uri)
                },
                onUpload = { pickLauncher.launch("image/*") },
                onManual = viewModel::enterManual,
                onClose = onClose,
            )

            BillStage.PROCESSING -> BillProcessingContent(onCancel = viewModel::discard)

            BillStage.REVIEW -> BillReviewScreen(
                state = state,
                onMerchantChange = viewModel::updateMerchant,
                onDateChange = viewModel::updateDate,
                onTotalChange = viewModel::updateTotal,
                onTaxChange = viewModel::updateTax,
                onDiscountChange = viewModel::updateDiscount,
                onItemName = { tempId, name -> viewModel.updateItem(tempId, name = name) },
                onItemQuantity = { tempId, raw ->
                    com.danilkinkin.buckwheat.screenshotimport.parseScreenshotAmount(raw)
                        ?.let { viewModel.updateItem(tempId, quantity = it) }
                },
                onItemTotal = { tempId, raw ->
                    com.danilkinkin.buckwheat.screenshotimport.parseScreenshotAmount(raw)
                        ?.let { viewModel.updateItem(tempId, lineTotal = it) }
                },
                onItemCategory = viewModel::setCategory,
                onRemoveItem = viewModel::removeItem,
                onAddItem = viewModel::addBlankItem,
                onPreviewImage = { preview = true },
                onSave = { viewModel.save(false) },
                onSaveVerify = { viewModel.save(true) },
                onDiscard = viewModel::discard,
                onAttach = viewModel::attachPending,
            )

            BillStage.PENDING_SAVE -> BillMessageContent(
                title = stringResource(R.string.bill_pending_save),
                text = stringResource(R.string.bill_pending_save_hint),
                action = stringResource(R.string.bill_done),
                onAction = {
                    viewModel.discard()
                    onClose()
                },
            )

            BillStage.SAVED -> BillMessageContent(
                title = stringResource(R.string.bill_saved),
                text = null,
                action = stringResource(R.string.bill_done),
                onAction = {
                    viewModel.discard()
                    onClose()
                },
            )

            BillStage.ERROR -> BillErrorContent(
                error = state.error,
                onRetry = viewModel::retryOcr,
                onManual = viewModel::enterManual,
                onDiscard = viewModel::discard,
            )
        }
    }

    if (preview) {
        state.stagedImage?.let { file ->
            ReceiptPreviewDialog(imageFile = file, onDismiss = { preview = false })
        }
    }
}

@Composable
private fun BillIdleContent(
    state: BillUiState,
    onScan: () -> Unit,
    onUpload: () -> Unit,
    onManual: () -> Unit,
    onClose: () -> Unit,
) {
    SheetHeading(stringResource(R.string.bill_sheet_title))
    Column(
        Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.parent?.let { parent ->
            Text(
                text = parent.comment.takeIf { it.isNotBlank() } ?: stringResource(R.string.bill_parent),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = parent.value.toPlainString(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.bill_scan))
        }
        OutlinedButton(onClick = onUpload, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.bill_upload))
        }
        TextButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.bill_manual))
        }
        TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.bill_cancel))
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BillProcessingContent(onCancel: () -> Unit) {
    SheetHeading(stringResource(R.string.bill_processing))
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator()
        Text(
            stringResource(R.string.bill_processing_fallback),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onCancel) { Text(stringResource(R.string.bill_cancel)) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BillMessageContent(title: String, text: String?, action: String, onAction: () -> Unit) {
    SheetHeading(title)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (text != null) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(onClick = onAction, modifier = Modifier.fillMaxWidth()) { Text(action) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BillErrorContent(
    error: String?,
    onRetry: () -> Unit,
    onManual: () -> Unit,
    onDiscard: () -> Unit,
) {
    SheetHeading(error ?: stringResource(R.string.bill_error_read))
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.bill_retry))
        }
        OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.bill_manual))
        }
        TextButton(onClick = onDiscard, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.bill_discard))
        }
        Spacer(Modifier.height(24.dp))
    }
}
