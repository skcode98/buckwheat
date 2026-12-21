package com.danilkinkin.buckwheat.billbreakdown.ocr

import com.danilkinkin.buckwheat.keyboard.extractJsonContent
import com.danilkinkin.buckwheat.keyboard.extractModelContent
import com.danilkinkin.buckwheat.screenshotimport.parseScreenshotAmount
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

// One AI layer (on-device or cloud) for bill extraction. Implementations only
// CALL the model; JSON validation happens here in BillAiJson so every layer is
// parsed and bounded the same way.
fun interface BillAiParser {
    suspend fun parse(ocrText: String): BillAiParseResult
}

data class BillAiParseResult(
    val extraction: BillAiExtraction?,
    val error: String? = null,
)

data class BillAiExtraction(
    val merchant: String? = null,
    val date: Date? = null,
    val total: BigDecimal? = null,
    val tax: BigDecimal? = null,
    val discount: BigDecimal? = null,
    val items: List<BillAiItem> = emptyList(),
)

data class BillAiItem(
    val name: String,
    val quantity: BigDecimal,
    val unitPrice: BigDecimal,
    val lineTotal: BigDecimal,
)

// Shared prompt contract for both AI layers.
const val BILL_AI_SYSTEM_PROMPT: String =
    "You extract receipt data. Reply with ONLY JSON:\n" +
        "{\"merchant\":null,\"date\":\"YYYY-MM-DD\",\"total\":null,\"tax\":null,\"discount\":null,\n" +
        " \"items\":[{\"name\":\"...\",\"quantity\":\"1\",\"unitPrice\":\"...\",\"lineTotal\":\"...\"}]}\n" +
        "Use null when unknown. Never invent prices. All amounts are positive decimals."

private const val MAX_AI_ITEMS = 50
private val MAX_AI_AMOUNT = BigDecimal("100000000")

// Parses a model reply (possibly wrapped in prose or markdown fences) into a
// validated extraction. Invalid numbers or records are dropped, never guessed.
// When the OCR/source text is available, every model-read amount must appear
// literally in it (FR-12): a mismatch rejects that field instead of correcting it.
fun parseBillAiJson(raw: String, sourceText: String? = null): BillAiExtraction? {
    val content = extractJsonContent(extractModelContent(raw)) ?: return null
    val json = runCatching { JSONObject(content) }.getOrNull() ?: return null
    val sourceAmounts = sourceText?.let { BillAmountAnchor.amountsIn(it) }
    fun anchored(amount: BigDecimal?): BigDecimal? =
        if (amount == null || sourceAmounts == null) {
            amount
        } else {
            amount.takeIf { BillAmountAnchor.isAnchored(it, sourceAmounts) }
        }
    val items = buildList {
        val array = json.optJSONArray("items")
        if (array != null) {
            for (i in 0 until array.length()) {
                if (size >= MAX_AI_ITEMS) break
                val element = array.optJSONObject(i) ?: continue
                val name = element.optString("name").trim()
                if (name.isBlank() || name.length > 100) continue
                val quantity = amountOrNull(element.optString("quantity"))
                    ?.takeIf { it > BigDecimal.ZERO } ?: BigDecimal.ONE
                val lineTotal = anchored(amountOrNull(element.optString("lineTotal"))) ?: continue
                if (lineTotal <= BigDecimal.ZERO) continue
                // A model-read unit price is anchored too; when it is missing or
                // rejected, derive it from the accepted line total instead of
                // keeping an unverified number.
                val unitPrice = anchored(amountOrNull(element.optString("unitPrice")))
                    ?: lineTotal.divide(quantity, 2, java.math.RoundingMode.HALF_UP)
                add(BillAiItem(name, quantity, unitPrice, lineTotal))
            }
        }
    }
    val extraction = BillAiExtraction(
        merchant = json.optString("merchant").trim().takeIf { it.isNotBlank() && !it.equals("null") },
        date = dateOrNull(json.optString("date")),
        total = anchored(amountOrNull(json.optString("total"))),
        tax = anchored(amountOrNull(json.optString("tax"))),
        discount = anchored(amountOrNull(json.optString("discount"))),
        items = items,
    )
    return extraction.takeIf {
        it.merchant != null || it.date != null || it.total != null || it.tax != null ||
            it.discount != null || it.items.isNotEmpty()
    }
}

private fun amountOrNull(raw: String): BigDecimal? {
    val text = raw.trim()
    if (text.isEmpty() || text.equals("null", ignoreCase = true)) return null
    val amount = parseScreenshotAmount(text) ?: return null
    return amount.takeIf { it >= BigDecimal.ZERO && it < MAX_AI_AMOUNT }
}

private fun dateOrNull(raw: String): Date? {
    val text = raw.trim()
    if (text.isEmpty() || text.equals("null", ignoreCase = true)) return null
    return runCatching {
        Date.from(
            LocalDate.parse(text).atStartOfDay(ZoneId.systemDefault()).toInstant(),
        )
    }.getOrNull()
}
