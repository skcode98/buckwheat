package com.danilkinkin.buckwheat.billbreakdown.ocr

import android.graphics.Bitmap
import android.net.Uri
import com.danilkinkin.buckwheat.billbreakdown.di.GeminiBillAi
import com.danilkinkin.buckwheat.billbreakdown.di.HomaieBillAi
import com.danilkinkin.buckwheat.billbreakdown.di.LocalBillAi
import com.danilkinkin.buckwheat.billbreakdown.util.suggestCategory
import com.danilkinkin.buckwheat.screenshotimport.OcrDocument
import com.danilkinkin.buckwheat.screenshotimport.orderReceiptLines
import java.math.BigDecimal
import java.util.Date
import javax.inject.Inject

// Orchestrates receipt scanning: bounded image decode, up to two OCR passes,
// then the one shared image-recognition flow - Gemini vision, HomAIe vision,
// the on-device AI agent - and finally the local OCR rules draft. Every failure
// is non-blocking: the caller still gets a draft for manual entry. Only a
// bounded receipt JPEG leaves the device: masked to price rows by default in
// the shared flow, or the full image when the user turns masking off.
class BillReceiptScanner @Inject constructor(
    private val preprocessor: ReceiptImagePreprocessor,
    private val recognizer: ReceiptTextRecognizer,
    private val parser: BillOcrParser,
    @GeminiBillAi private val geminiVision: BillVisionAiParser,
    @HomaieBillAi private val homaieVision: BillVisionAiParser,
    @LocalBillAi private val localAi: BillAiParser,
) {
    suspend fun scan(
        uri: Uri,
        fallbackMerchant: String?,
        fallbackDate: Date,
        parentCategory: String?,
        customCategories: List<String> = emptyList(),
    ): BillScanOutcome {
        val base = preprocessor.decode(uri)
        val document: OcrDocument? = if (base == null) {
            null
        } else {
            try {
                var doc = recognizer.recognize(base)
                if (isWeakDocument(doc)) {
                    val enhanced = preprocessor.enhance(base)
                    try {
                        val second = recognizer.recognize(enhanced)
                        if (documentScore(second) > documentScore(doc)) doc = second
                    } finally {
                        enhanced.recycle()
                    }
                }
                doc
            } finally {
                base.recycle()
            }
        }

        val text = document?.let { orderReceiptLines(it.lines) }.orEmpty()
        if (text.isBlank()) {
            return BillScanOutcome(
                draft = manualDraft(fallbackMerchant, fallbackDate),
                source = BillScanSource.FAILED,
                warnings = listOf(BillParseWarning.NO_ITEMS, BillParseWarning.NO_TOTAL),
            )
        }

        val rules = parser.parse(text, fallbackMerchant, fallbackDate, parentCategory, customCategories)
        if (!needsAi(rules)) {
            return BillScanOutcome(rules, BillScanSource.RULES, rules.warnings)
        }

        var aiError: String? = null

        // One shared image-recognition flow for the whole app: Gemini vision
        // first, then HomAIe, then the on-device AI agent; the local OCR rules
        // draft is the last resort.
        val vision = geminiVision.parse(uri)
        if (vision.extraction != null) {
            val merged = mergeDraft(rules, vision.extraction, parentCategory, customCategories)
            val source = if (rules.items.isNotEmpty() || rules.extractedTotal != null) {
                BillScanSource.MIXED
            } else {
                BillScanSource.CLOUD_AI
            }
            return BillScanOutcome(merged, source, merged.warnings, vision.error)
        }
        aiError = vision.error

        val homaie = homaieVision.parse(uri)
        if (homaie.extraction != null) {
            val merged = mergeDraft(rules, homaie.extraction, parentCategory, customCategories)
            val source = if (rules.items.isNotEmpty() || rules.extractedTotal != null) {
                BillScanSource.MIXED
            } else {
                BillScanSource.CLOUD_AI
            }
            return BillScanOutcome(merged, source, merged.warnings, homaie.error)
        }
        aiError = homaie.error ?: aiError

        val local = localAi.parse(text)
        val extraction = local.extraction
            ?: return BillScanOutcome(
                rules,
                BillScanSource.RULES,
                rules.warnings,
                // A usable on-device rules draft is the graceful degradation, not a
                // failure: only surface the AI error when nothing was read at all.
                if (rules.items.isNotEmpty() || rules.extractedTotal != null) {
                    null
                } else {
                    local.error ?: aiError
                },
            )

        val merged = mergeDraft(rules, extraction, parentCategory, customCategories)
        val source = if (rules.items.isNotEmpty() || rules.extractedTotal != null) {
            BillScanSource.MIXED
        } else {
            BillScanSource.LOCAL_AI
        }
        // On-device AI produced a draft: the earlier cloud failure is no longer a
        // dead end, so do not paint it as an error over a usable result.
        return BillScanOutcome(merged, source, merged.warnings, null)
    }

    private fun manualDraft(fallbackMerchant: String?, fallbackDate: Date) = BillDraft(
        merchantName = fallbackMerchant?.trim()?.takeIf { it.isNotEmpty() },
        billDate = fallbackDate,
        extractedTotal = null,
        subtotal = null,
        taxTotal = null,
        discountTotal = null,
        items = emptyList(),
        warnings = listOf(BillParseWarning.NO_ITEMS, BillParseWarning.NO_TOTAL),
    )

    companion object {
        private val MONEYISH = Regex("""\d[\d,.]*""")
        private val ONE_CENT = BigDecimal("0.01")

        // AI is only consulted when the rules result is clearly incomplete.
        fun needsAi(draft: BillDraft): Boolean {
            if (draft.items.isEmpty() || draft.extractedTotal == null) return true
            val average = draft.items.sumOf { it.confidenceScore } / draft.items.size
            return average < 0.5
        }

        fun isWeakDocument(document: OcrDocument): Boolean {
            val text = orderReceiptLines(document.lines)
            if (text.length < 40) return true
            if (!MONEYISH.containsMatchIn(text)) return true
            return text.lineSequence().none { line -> line.any { it.isLetter() } && MONEYISH.containsMatchIn(line) }
        }

        fun documentScore(document: OcrDocument): Int {
            val text = orderReceiptLines(document.lines)
            val money = MONEYISH.findAll(text).count()
            val rows = text.lines()
            val itemLike = rows.count { it.any { c -> c.isLetter() } && MONEYISH.containsMatchIn(it) }
            return rows.size + money * 2 + itemLike * 2
        }

        private fun normalizeName(raw: String): String =
            raw.lowercase().replace(Regex("""[^a-z0-9]+"""), " ").trim()

        // Rule draft is the base. AI fills only holes: null merchant/date/total/
        // tax/discount and missing items (appended, never replacing rules rows).
        // Warnings are recomputed on the merged draft. AI never verifies a bill.
        fun mergeDraft(
            base: BillDraft,
            ai: BillAiExtraction,
            parentCategory: String? = null,
            customCategories: List<String> = emptyList(),
        ): BillDraft {
            val aiDate = if (BillParseWarning.NO_DATE in base.warnings) ai.date else null
            val merchant = base.merchantName ?: ai.merchant
            val date = aiDate ?: base.billDate
            val total = base.extractedTotal ?: ai.total
            val tax = base.taxTotal ?: ai.tax
            val discount = base.discountTotal ?: ai.discount

            val seen = base.items.map { normalizeName(it.itemName) }.toMutableSet()
            val items = base.items.toMutableList()
            for (aiItem in ai.items) {
                if (items.size >= 50) break
                val key = normalizeName(aiItem.name)
                if (key.isBlank() || !seen.add(key)) continue
                items += BillItemDraft(
                    itemName = aiItem.name,
                    quantity = aiItem.quantity,
                    unitPrice = aiItem.unitPrice,
                    lineTotal = aiItem.lineTotal,
                    suggestedCategory = suggestCategory(aiItem.name, customCategories, parentCategory),
                    confidenceScore = 0.6,
                    aiAssisted = true,
                )
            }

            val warnings = buildSet {
                if (items.isEmpty()) add(BillParseWarning.NO_ITEMS)
                if (total == null) add(BillParseWarning.NO_TOTAL)
                if (merchant == null) add(BillParseWarning.NO_MERCHANT)
                if (BillParseWarning.NO_DATE in base.warnings && aiDate == null) {
                    add(BillParseWarning.NO_DATE)
                }
                if (BillParseWarning.AMBIGUOUS_PRICE in base.warnings) {
                    add(BillParseWarning.AMBIGUOUS_PRICE)
                }
                if (total != null && items.isNotEmpty()) {
                    val expected = items.fold(BigDecimal.ZERO) { acc, item -> acc.add(item.lineTotal) }
                        .add(tax ?: BigDecimal.ZERO)
                        .subtract(discount ?: BigDecimal.ZERO)
                    if (expected.subtract(total).abs() > ONE_CENT) {
                        add(BillParseWarning.ITEM_SUM_MISMATCH)
                    }
                }
            }

            return base.copy(
                merchantName = merchant,
                billDate = date,
                extractedTotal = total,
                taxTotal = tax,
                discountTotal = discount,
                items = items,
                warnings = warnings.toList(),
            )
        }
    }
}
