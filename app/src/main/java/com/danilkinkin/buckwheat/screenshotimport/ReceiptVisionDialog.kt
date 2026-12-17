package com.danilkinkin.buckwheat.screenshotimport

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.ai.AiBackendConfig
import com.danilkinkin.buckwheat.ai.receiptEndpoint
import com.danilkinkin.buckwheat.ai.sendReceiptPreview
import kotlinx.coroutines.launch
import java.net.URI

@Composable
internal fun ReceiptVisionDialog(
    jpeg: ByteArray,
    onClose: () -> Unit,
    onUse: (List<ScreenshotSpendDraft>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val image = remember(jpeg) { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.asImageBitmap() }
    var config by remember { mutableStateOf<AiBackendConfig?>(null) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<VisionReview?>(null) }
    var useTotal by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            config = receiptEndpoint(context)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            busy = false
        }
    }
    val endpoint = config
    val review = result
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(stringResource(if (review == null) R.string.vision_title else R.string.vision_review)) },
        text = {
            key(review) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when {
                        busy -> CircularProgressIndicator()
                        failed || image == null -> Text(stringResource(R.string.vision_failed))
                        endpoint == null -> Text(stringResource(R.string.vision_setup))
                        review == null -> {
                            Text(stringResource(R.string.vision_consent, URI(endpoint.url).authority))
                            Image(image, stringResource(R.string.vision_title),
                                Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height))
                        }
                        else -> {
                            Text(stringResource(R.string.vision_check))
                            if (review.missingDate) Text(stringResource(R.string.vision_date))
                            review.total?.let { Text(stringResource(R.string.vision_total, it.toPlainString())) }
                            if (review.total != null && review.drafts.first().comment.isNotBlank()) {
                                val sum = review.drafts.fold(java.math.BigDecimal.ZERO) { subtotal, row -> subtotal + row.amount }
                                Text(stringResource(R.string.vision_items_sum, sum.toPlainString()))
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Checkbox(checked = useTotal, onCheckedChange = { useTotal = it })
                                    Text(stringResource(R.string.vision_total_only))
                                }
                            }
                            if (review.difference?.signum() != 0 && review.difference != null) {
                                Text(stringResource(R.string.vision_mismatch, review.difference.toPlainString()),
                                    color = MaterialTheme.colorScheme.error)
                            }
                            review.drafts.forEach { draft ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(draft.comment.ifBlank { stringResource(R.string.screenshot_import_amount) },
                                        Modifier.weight(1f))
                                    Text(draft.amountText, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!busy && !failed && endpoint != null && image != null) {
                if (review != null) {
                    Button(onClick = {
                        val total = review.total
                        if (useTotal && total != null) {
                            onUse(listOf(ScreenshotSpendDraft(
                                amount = total, amountText = total.toPlainString(),
                                comment = "", date = review.drafts.first().date,
                            )))
                        } else onUse(review.drafts)
                    }) { Text(stringResource(R.string.vision_use)) }
                } else {
                    Button(onClick = {
                        if (!busy) {
                            busy = true
                            scope.launch {
                                try {
                                    result = sendReceiptPreview(context, endpoint, jpeg, VISION_INSTRUCTION)
                                        ?.let(::parseVisionReview)
                                    result?.let { parsed ->
                                        val sum = parsed.drafts.fold(java.math.BigDecimal.ZERO) { subtotal, row -> subtotal + row.amount }
                                        useTotal = parsed.total?.compareTo(sum)?.let { it != 0 } == true
                                    }
                                    failed = result == null
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    failed = true
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }) { Text(stringResource(R.string.vision_send)) }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
