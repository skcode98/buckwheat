package com.danilkinkin.buckwheat.billbreakdown.ocr

import com.danilkinkin.buckwheat.billbreakdown.util.suggestCategory
import com.danilkinkin.buckwheat.screenshotimport.findDateInText
import com.danilkinkin.buckwheat.screenshotimport.fixOcrDigitConfusables
import com.danilkinkin.buckwheat.screenshotimport.normalizeOcrText
import com.danilkinkin.buckwheat.screenshotimport.parseScreenshotAmount
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Date
import javax.inject.Inject

// Pure receipt-text parser: rules only, no Android, no AI. Input is the ordered
// text from the OCR document. Never persists or logs the text.
class BillOcrParser @Inject constructor() {

    fun parse(
        raw: String,
        fallbackMerchant: String?,
        fallbackDate: Date,
        parentCategory: String?,
        customCategories: List<String> = emptyList(),
    ): BillDraft {
        val lines = normalizeOcrText(raw)
            .lines()
            .map { fixOcrDigitConfusables(it) }
            .filter { it.isNotBlank() }

        val items = mutableListOf<BillItemDraft>()
        val warnings = mutableSetOf<BillParseWarning>()
        var total: BigDecimal? = null
        var subtotal: BigDecimal? = null
        var tax = BigDecimal.ZERO
        var discount = BigDecimal.ZERO
        var sawTax = false
        var sawDiscount = false
        var previousLine = ""
        var ambiguous = false

        for (line in lines) {
            if (line == previousLine) continue
            previousLine = line
            val normalized = line.lowercase()
            val amounts = moneyTokens(line)

            when {
                SUBTOTAL_REGEX.containsMatchIn(normalized) -> {
                    amounts.lastOrNull()?.let { subtotal = it }
                }
                TAX_REGEX.containsMatchIn(normalized) -> {
                    // "Tax 2 0.0" mixes a slot label with the value; strip the label
                    // before reading amounts so it cannot count as tax money.
                    val values = moneyTokens(line.replace(TAX_SLOT_LABEL_REGEX, " "))
                    if (values.isNotEmpty()) {
                        sawTax = true
                        tax = tax.add(values.reduce(BigDecimal::add))
                    }
                }
                DISCOUNT_REGEX.containsMatchIn(normalized) -> {
                    if (amounts.isNotEmpty()) {
                        sawDiscount = true
                        discount = discount.add(amounts.reduce(BigDecimal::add).abs())
                    }
                }
                STRONG_TOTAL_REGEX.containsMatchIn(normalized) -> {
                    amounts.lastOrNull()?.let { total = it }
                }
                PAYMENT_REGEX.containsMatchIn(normalized) -> Unit
                HEADER_FOOTER_REGEX.containsMatchIn(normalized) -> Unit
                amounts.isNotEmpty() && line.any { it.isLetter() } -> {
                    val item = parseItemLine(line, amounts) ?: continue
                    if (item.ambiguous) ambiguous = true
                    if (items.size < MAX_ITEMS) {
                        items += BillItemDraft(
                            itemName = item.name,
                            quantity = item.quantity,
                            unitPrice = item.unitPrice,
                            lineTotal = item.lineTotal,
                            suggestedCategory = suggestCategory(item.name, customCategories, parentCategory),
                            confidenceScore = item.confidence,
                        )
                    }
                }
            }
        }

        // Total fallback: largest plausible amount outside payment/change lines
        // and header/footer noise (invoice numbers, dates, addresses).
        if (total == null) {
            total = lines.asSequence()
                .filterNot {
                    val lower = it.lowercase()
                    PAYMENT_REGEX.containsMatchIn(lower) ||
                        HEADER_FOOTER_REGEX.containsMatchIn(lower)
                }
                .flatMap { moneyTokens(it).asSequence() }
                .maxOrNull()
        }

        if (ambiguous) warnings += BillParseWarning.AMBIGUOUS_PRICE
        if (items.isEmpty()) warnings += BillParseWarning.NO_ITEMS
        if (total == null) warnings += BillParseWarning.NO_TOTAL

        val ocrDate = findDateInText(lines.joinToString("\n"))
        if (ocrDate == null) warnings += BillParseWarning.NO_DATE

        val merchant = findMerchant(lines) ?: fallbackMerchant?.trim()?.takeIf { it.isNotEmpty() }
        if (merchant == null) warnings += BillParseWarning.NO_MERCHANT

        val itemsSum = items.fold(BigDecimal.ZERO) { acc, item -> acc.add(item.lineTotal) }
        val expected = itemsSum.add(tax).subtract(discount)
        if (total != null && items.isNotEmpty() && expected.subtract(total).abs() > ONE_CENT) {
            warnings += BillParseWarning.ITEM_SUM_MISMATCH
        }

        return BillDraft(
            merchantName = merchant,
            billDate = ocrDate ?: fallbackDate,
            extractedTotal = total,
            subtotal = subtotal,
            taxTotal = if (sawTax) tax else null,
            discountTotal = if (sawDiscount) discount else null,
            items = items,
            warnings = warnings.toList(),
        )
    }

    private class ParsedItem(
        val name: String,
        val quantity: BigDecimal,
        val unitPrice: BigDecimal,
        val lineTotal: BigDecimal,
        val confidence: Double,
        val ambiguous: Boolean,
    )

    private fun parseItemLine(line: String, amounts: List<BigDecimal>): ParsedItem? {
        var quantity = BigDecimal.ONE
        var explicitUnit: BigDecimal? = null
        QUANTITY_REGEX.find(line)?.let { match ->
            parseScreenshotAmount(match.groupValues[1])?.takeIf { it > BigDecimal.ZERO }
                ?.let { quantity = it }
            parseScreenshotAmount(match.groupValues[2])?.takeIf { it > BigDecimal.ZERO }
                ?.let { explicitUnit = it }
        }

        val lineTotal = amounts.lastOrNull() ?: run {
            val unit = explicitUnit ?: return null
            if (quantity <= BigDecimal.ZERO) return null
            unit.multiply(quantity).setScale(2, RoundingMode.HALF_UP)
        }
        if (lineTotal <= BigDecimal.ZERO) return null

        val name = line
            .replace(Regex("""[₹$€£]"""), " ")
            .replace(Regex("""[\d.,]+"""), " ")
            .replace(Regex("""\b[xX×]\b"""), " ")
            .replace(Regex("""[-–—:;*#@|()]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (name.length < 2 || name.none { it.isLetter() }) return null
        val cappedName = if (name.length > 60) name.take(60).trim() else name

        var confidence = 0.9
        var unitPrice = explicitUnit ?: lineTotal
        if (quantity > BigDecimal.ONE) {
            val divided = lineTotal.divide(quantity, 2, RoundingMode.HALF_UP)
            if (explicitUnit != null) {
                unitPrice = explicitUnit
                if (explicitUnit.subtract(divided).abs() > ONE_CENT) confidence -= 0.2
            } else {
                unitPrice = divided
                confidence -= 0.2
            }
        }
        if (cappedName.length <= 2) confidence -= 0.15
        val ambiguous = amounts.size > 2
        if (ambiguous) confidence -= 0.2
        return ParsedItem(
            name = cappedName,
            quantity = quantity,
            unitPrice = unitPrice,
            lineTotal = lineTotal,
            confidence = confidence.coerceIn(0.1, 1.0),
            ambiguous = ambiguous,
        )
    }

    private fun findMerchant(lines: List<String>): String? = lines.firstOrNull { line ->
        val lower = line.lowercase()
        line.count { it.isLetter() } >= 3 &&
            line.length <= 60 &&
            moneyTokens(line).isEmpty() &&
            findDateInText(line) == null &&
            !HEADER_FOOTER_REGEX.containsMatchIn(lower) &&
            !MERCHANT_SKIP_REGEX.containsMatchIn(lower) &&
            lower.count { it.isDigit() } < 7
    }?.trim()

    private companion object {
        const val MAX_ITEMS = 50
        val ONE_CENT = BigDecimal("0.01")
        val MAX_PRICE = BigDecimal("10000000")

        val SUBTOTAL_REGEX = Regex("""\bsub[\s-]*total\b""")
        val TAX_REGEX = Regex("""\b(cgst|sgst|igst|gst|vat|tax|service\s*(?:charge|tax))\b""")
        val DISCOUNT_REGEX = Regex("""\b(discount|dis\s*count|coupon|offer|savings?|promo)\b""")
        val STRONG_TOTAL_REGEX = Regex(
            """\b(grand\s*total|total\s*(?:amount|payable|due)?|amount\s*paid|net\s*(?:payable|amount)|bill\s*total|to\s*pay)\b""",
        )
        val PAYMENT_REGEX = Regex(
            """\b(cash|card|upi|payment|change|tender(?:ed)?|balance|round\s*off|wallet|credit|debit)\b""",
        )
        val HEADER_FOOTER_REGEX = Regex(
            """\b(invoice|inv|receipt|bill\s*no|order\s*no|table|cashier|server|date|time|gstin|fssai|hsn|sac|qty|item|description|rate|amount|thank|welcome|visit|www|http|phone|mobile|tel|address|upi\s*id)\b""",
        )
        val MERCHANT_SKIP_REGEX = Regex(
            """\b(road|street|nagar|colony|floor|sector|pin|near|opp|phase|block|plot|shop\s*no|mob|email|state|india|customer|vat)\b""",
        )
        val INVOICE_MARKER_REGEX = Regex(
            """(?i)(\b(inv|invoice|bill\s*no|order\s*no|ref|vat\s*no)\s*[#:.\-]*\s*[A-Za-z]*|#\s*[A-Za-z]*)$""",
        )
        // "Tax 2", "VAT 1" - a slot label, not a rate. A real rate is followed by
        // % (already skipped) or has decimals ("GST 12.00"), so bare 1-2 digit
        // integers not followed by a decimal part are labels.
        val TAX_SLOT_LABEL_REGEX = Regex("""(?i)\b(?:tax|vat|gst)\s*#?\s*\d{1,2}\b(?!\s*[.,]\d)""")
        val QUANTITY_REGEX = Regex(
            """(?i)\b(\d{1,3}(?:\.\d{1,2})?)\s*(?:x|×|@|\*)\s*(\d{1,6}(?:\.\d{1,2})?)\b""",
        )
        val MONEY_IN_LINE = Regex("""[₹$€£]?\(?-?\d[\d,.]*\)?""")

        fun moneyTokens(line: String): List<BigDecimal> = MONEY_IN_LINE.findAll(line).mapNotNull { match ->
            val token = match.value.removePrefix("(").removeSuffix(")").removePrefix("-")
            val before = line.substring(0, match.range.first).trimEnd()
            val after = line.substring(match.range.last + 1).trimStart()
            // Quantities, percents, times and date fragments are not prices.
            if (after.startsWith("%") || after.startsWith("/") || after.startsWith(":") ||
                before.endsWith("/") || before.endsWith(":")
            ) {
                return@mapNotNull null
            }
            if (after.startsWith("x", ignoreCase = true) && !token.contains('.') &&
                !token.contains(',') && token.length <= 4
            ) {
                return@mapNotNull null
            }
            if (Regex("""(?i)\b(qty|quantity|pcs|nos?)\s*[:#-]?$""").containsMatchIn(before)) {
                return@mapNotNull null
            }
            // Identifiers, not prices: digits glued to letters (INV2302) and
            // invoice-style markers (INV#, Order No, Bill #...).
            // Only when glued with no space: a space-separated number is a
            // separate column (price qty total), not part of an identifier.
            val glued = match.range.first > 0 && line[match.range.first - 1].isLetterOrDigit()
            if (glued) {
                val word = line.substring(0, match.range.first).takeLastWhile { it.isLetterOrDigit() }
                // Pure integer glued to letters is a code fragment (INV2302, AB1234),
                // never a price; a glued decimal may still be a price after "x".
                val integerOnly = !token.contains('.') && !token.contains(',')
                if (integerOnly || word.any { it.isDigit() }) {
                    return@mapNotNull null
                }
            }
            if (INVOICE_MARKER_REGEX.containsMatchIn(before)) {
                return@mapNotNull null
            }
            parseScreenshotAmount(token)?.takeIf { it > BigDecimal.ZERO && it < MAX_PRICE }
        }.toList()

    }
}
