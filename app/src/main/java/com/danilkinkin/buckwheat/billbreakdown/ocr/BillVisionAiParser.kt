package com.danilkinkin.buckwheat.billbreakdown.ocr

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.danilkinkin.buckwheat.ai.AiBackendConfig
import com.danilkinkin.buckwheat.ai.receiptEndpoint
import com.danilkinkin.buckwheat.ai.receiptModel
import com.danilkinkin.buckwheat.ai.sendReceiptPreview
import com.danilkinkin.buckwheat.screenshotimport.allowReceiptPrice
import com.danilkinkin.buckwheat.screenshotimport.allowReceiptRow
import com.danilkinkin.buckwheat.screenshotimport.scanReceipt
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

// Seam over the online vision OCR (Gemini or HomAIe) so the scanner can be
// tested with a fake.
fun interface BillVisionAiParser {
    suspend fun parse(imageUri: Uri): BillAiParseResult
}

internal fun shouldUseGeminiVision(online: Boolean, hasKey: Boolean): Boolean = online && hasKey

internal fun isNetworkAvailable(context: Context): Boolean {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return true
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

// Online OCR via Gemini: runs the on-device recognizer once more only to build
// the masked preview (sensitive rows and standalone codes removed), then sends
// that masked JPEG - never the raw image - with the structured JSON contract.
// The saved Gemini key from Voice AI settings is reused. Offline, or without a
// key, this quietly does nothing and the fallback chain continues.
class BillGeminiVisionParser @Inject constructor(
    @ApplicationContext private val context: Context,
) : BillVisionAiParser {
    override suspend fun parse(imageUri: Uri): BillAiParseResult {
        val approved = receiptEndpoint(context, direct = true) ?: return BillAiParseResult(null)
        val key = approved.apiKey
        if (!shouldUseGeminiVision(isNetworkAvailable(context), hasKey = key.isNotBlank())) {
            return BillAiParseResult(null)
        }
        return recognizeWithVision(context, imageUri, approved, model = approved.model, googleKey = key)
    }
}

// Second step of the shared image flow: the same masked-JPEG contract sent to
// the HomAIe backend configured in Voice AI settings. Runs only when Gemini
// could not produce a result.
class BillHomaieVisionParser @Inject constructor(
    @ApplicationContext private val context: Context,
) : BillVisionAiParser {
    override suspend fun parse(imageUri: Uri): BillAiParseResult {
        val approved = receiptEndpoint(context, direct = false) ?: return BillAiParseResult(null)
        if (!isNetworkAvailable(context) || approved.apiKey.isBlank()) {
            return BillAiParseResult(null)
        }
        val model = receiptModel(approved) ?: approved.model
        return recognizeWithVision(context, imageUri, approved, model, googleKey = null)
    }
}

private suspend fun recognizeWithVision(
    context: Context,
    imageUri: Uri,
    approved: AiBackendConfig,
    model: String,
    googleKey: String?,
): BillAiParseResult {
    val masked = try {
        scanReceipt(context, imageUri, ::allowReceiptRow, ::allowReceiptPrice).third
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } ?: return BillAiParseResult(null)

    val reply = try {
        sendReceiptPreview(context, approved, model, masked, BILL_AI_SYSTEM_PROMPT, googleKey)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    } ?: return BillAiParseResult(null, error = "vision request failed")

    return BillAiParseResult(parseBillAiJson(reply))
}
