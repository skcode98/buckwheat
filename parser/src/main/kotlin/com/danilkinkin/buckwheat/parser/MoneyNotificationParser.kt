package com.danilkinkin.buckwheat.parser

import java.math.BigDecimal
import java.util.Locale

/** A money movement extracted from a notification. Raw notification text never leaves the parser. */
data class ParsedCapture(
    val amount: BigDecimal,
    val type: MoneyDirection,
    val merchant: String,
    val currencyCode: String?,
    val dedupKey: String,
    // Last-4 digits of the debited/credited account or card when the text masks it
    // ("a/c XX1234", "card ending 5678"); used to auto-match the user's account.
    val accountHintDigits: String? = null,
    // Bank/UPI reference (UPI path digits, keyed RRN/UTR, or a bare 12-digit UPI ref).
    // Consumed by dedup; never a full account number.
    val reference: String? = null,
    // 0..1 heuristic for ordering/review only. Captures always need explicit confirmation,
    // so this must never be used to auto-post.
    val confidence: Double = 0.0,
)

/**
 * Pure parser turning bank/payment notification text into a pending capture.
 *
 * Security posture:
 * - Only amounts next to a spend/income cue are accepted; balance-only alerts are rejected.
 * - OTP/verification texts and any text mentioning CVV, a full card number, expiry,
 *   password or ATM PIN are rejected before any amount scan — sensitive values are
 *   never read into a capture, let alone stored.
 * - Failed/declined attempts are rejected too — no money moved.
 * - Pending collect/payment requests are rejected too — money moves only on approval.
 * - Reversal credits ("...has been reversed", "reversed to your a/c") are INCOME even
 *   when the alert also mentions the original debit — money came back, it did not move out.
 * - Auto-debit and card-charged alerts are SPENT; inward NEFT/IMPS transfers are INCOME.
 * - The returned value contains only the parsed amount/merchant/currency (plus a masked
 *   account last-4) — callers must not persist or log the raw notification text.
 */
object MoneyNotificationParser {

    private val otpCues = listOf(
        "otp", "one-time", "one time password", "verification code", "verify your",
        "code is", "pin is", "do not share", "never share",
    )

    // Card/PIN secrets: any mention rejects the whole text. Deliberately cue-based
    // (not a bare 16-digit-run rule) because IMPS/UPI reference numbers can be long
    // digit runs in legitimate debit alerts; the grouped 4x4 form below is unambiguous.
    private val sensitiveCues = listOf(
        "cvv", "cvc", "card number", "card no", "credit card number", "expiry",
        "valid thru", "password", "atm pin", "verification pin",
    )
    private val fullCardNumberRegex = Regex("""\b\d{4}[- ]\d{4}[- ]\d{4}[- ]\d{4}\b""")

    // Failed/declined attempts carry spend cues but no money moved — never capture them.
    // ("reversed" deliberately excluded: reversal credits are legit income.)
    private val failedCues = listOf(
        "failed", "declined", "unsuccessful", "not processed", "failure",
    )

    // UPI collect / payment requests ask for money but move none until approved.
    // Narrow phrases only: bare "requested" must not reject completed debits
    // ("credited as requested"), so it is deliberately excluded.
    private val requestCues = listOf(
        "collect request", "payment request", "request received",
        "request to pay", "request to collect",
    )

    // Future/scheduled money: nothing moved yet. Rejected before any amount is picked.
    private val futureCues = listOf(
        "will be debited", "would be debited", "is scheduled", "scheduled for",
        "due on", "payment due", "reminder", "upcoming",
    )

    // Mandate/autopay SETUP notices carry amounts and debit words but move no money.
    // A real mandate debit says "debited", not "registered/created".
    private val mandateSetupCues = listOf(
        "mandate registered", "mandate created", "mandate set up", "e-mandate",
        "si registered", "autopay set up", "autopay created",
    )

    // Statement/bill summaries are not transactions. A completed verb + amount wins
    // (some banks append the last transaction to a statement alert).
    private val statementCues = listOf(
        "total amount due", "minimum due", "statement generated", "e-statement",
        "bill generated", "outstanding of",
    )

    // Marketing/promo text may quote an amount. Same completed-verb exception.
    private val promoCues = listOf(
        "offer", "cashback up to", "win ", "apply now", "limited period",
        "congratulations", "t&c",
    )

    private val completedVerbRegex =
        Regex("""\b(debited|credited|paid|sent|received|spent|withdrawn|deposited)\b""")

    private fun hasCompletedVerbAndAmount(combined: String): Boolean =
        completedVerbRegex.containsMatchIn(combined.lowercase(Locale.ROOT)) &&
            markedAmountRegex.containsMatchIn(combined)

    // Strong verbs decide the direction. Checked in order: debited/spent beats credited
    // only when both appear and the debited amount is closer (handled by distance below).
    // SMS/UPI phrasings included: "Sent Rs.. to X", "Paid Rs.. to X", "spent at/on".
    private val spentCues = listOf(
        "debited", "spent", "paid to", "paid", "sent", "payment of", "payment to",
        "withdrawn", "withdrawal of", "you paid", "purchase of", "purchase at",
        "transferred to", "debited towards", "spent at", "spent on",
        // "Auto-debit of Rs.. towards X" has no "debited" substring; card alerts say
        // "Rs.. charged to your card". ("service charge" does not contain "charged".)
        "auto-debit", "auto debit", "charged",
    )
    private val incomeCues = listOf(
        "credited", "credited with", "received", "received from", "deposited",
        "you received", "refund", "refund of", "salary",
        // Bare "neft"/"imps" say nothing about direction ("IMPS transfer ... debited"
        // is money OUT) — only the credit phrasing counts as income. Bare "credit"
        // is excluded too (credit-card mentions ride along on debit alerts).
        "neft credit", "imps credit",
        // "Inward NEFT of Rs.." is an incoming transfer even without "credited".
        "inward",
        "reversed", "credited back",
    )

    // Amounts right after a balance cue ("Avl Bal Rs.9,000") are balances, not transactions.
    private val balanceCues = listOf(
        "avl bal", "avl.bal", "avl. bal", "available balance", "balance", "bal:", "bal ",
    )

    private val currencyPrefix = """(₹|\$|€|£|rs\.?|inr|usd|eur|gbp)"""

    // Money token that also accepts the European/Indian conventions: dot or comma
    // grouping, a space as thousands separator, and either separator as the decimal
    // mark. Which separator is decimal is decided by [parseAmountToken], not here -
    // the regex only has to consume the whole token.
    private val amountBody =
        """[0-9]+(?:[ ][0-9]{3}|[.,][0-9]{2,3})*(?:[.,][0-9]{1,2})?"""
    private val markedAmountRegex =
        Regex("""([+\-−]?)\s*$currencyPrefix\s*($amountBody)""", RegexOption.IGNORE_CASE)
    private val plainAmountRegex = Regex("""[0-9][0-9,]*(?:\.[0-9]{1,2})?""")
    private val codeAfterRegex =
        Regex("""($amountBody)\s*(INR|USD|EUR|GBP)\b""", RegexOption.IGNORE_CASE)

    /**
     * Parses a money token in either decimal convention.
     *
     * The last separator followed by 1-2 digits is the decimal mark; every other
     * separator is grouping. A single separator followed by exactly 3 digits is
     * grouping ("1,234" / "1.234" = 1234), which also covers Indian 2-digit groups
     * ("1,23,456.78"). Ambiguous or malformed shapes return null instead of guessing.
     */
    internal fun parseAmountToken(raw: String): BigDecimal? {
        val token = raw.replace('\u00A0', ' ').trim()
        if (token.isEmpty()) return null
        val compact = token.replace(" ", "")
        if (!compact.all { it.isDigit() || it == '.' || it == ',' }) return null
        val separators = compact.filter { it == '.' || it == ',' }
        val decimalSep = separators.lastOrNull()?.takeIf { sep ->
            val tail = compact.substringAfterLast(sep)
            tail.length in 1..2 && tail.all(Char::isDigit)
        }
        val integerPart = if (decimalSep == null) compact else compact.substringBeforeLast(decimalSep)
        val fractionPart = if (decimalSep == null) "" else compact.substringAfterLast(decimalSep)
        if (decimalSep != null && fractionPart.isEmpty()) return null
        if (integerPart.isEmpty()) return null
        if (integerPart.any { it == '.' || it == ',' }) {
            val groups = integerPart.split('.', ',')
            // A grouped integer needs a 3-digit final group and no 1-digit groups
            // after the first ("1.2" is malformed, not 12).
            if (groups.first().length !in 1..3) return null
            if (groups.drop(1).any { it.length !in 2..3 }) return null
            if (groups.last().length != 3) return null
        }
        val normalized = buildString {
            append(integerPart.filter(Char::isDigit))
            if (decimalSep != null) {
                append('.').append(fractionPart)
            }
        }
        return normalized.toBigDecimalOrNull()
    }

    private val symbolToCode = mapOf(
        "₹" to "INR", "$" to "USD", "€" to "EUR", "£" to "GBP",
        "rs" to "INR", "rs." to "INR",
    )

    private data class AmountHit(
        val value: BigDecimal,
        val start: Int,
        val sign: String,
        val currencyCode: String?,
    )

    /**
     * Classifies a notification into a typed [CaptureOutcome]. Rejections keep only a
     * [RejectionReason]; the text itself never leaves this function.
     *
     * [enforceKnownSource] is opt-in: the :app source policy already gates packages
     * before parsing, so leaving it off keeps [parse] behaviour unchanged.
     */
    fun classify(
        packageName: String,
        title: String,
        text: String,
        detectedAtEpochMillis: Long,
        // The :app source policy decides this; default keeps pure-JVM tests self-contained.
        knownSource: Boolean = false,
        enforceKnownSource: Boolean = false,
    ): CaptureOutcome {
        if (enforceKnownSource && !knownSource) {
            return CaptureOutcome.Rejected(RejectionReason.UNKNOWN_SOURCE)
        }

        val combined = "$title $text"
        val lower = combined.lowercase(Locale.ROOT)
        if (otpCues.any { it in lower }) return CaptureOutcome.Rejected(RejectionReason.OTP_OR_SECRET)
        if (sensitiveCues.any { it in lower }) return CaptureOutcome.Rejected(RejectionReason.OTP_OR_SECRET)
        if (failedCues.any { it in lower }) return CaptureOutcome.Rejected(RejectionReason.FAILED)
        if (requestCues.any { it in lower }) return CaptureOutcome.Rejected(RejectionReason.REQUEST)
        if (fullCardNumberRegex.containsMatchIn(combined)) {
            return CaptureOutcome.Rejected(RejectionReason.OTP_OR_SECRET)
        }
        if (futureCues.any { it in lower }) return CaptureOutcome.Rejected(RejectionReason.FUTURE)
        if (mandateSetupCues.any { it in lower }) return CaptureOutcome.Rejected(RejectionReason.MANDATE)
        // Statement/promo text is rejected unless it also reports a completed movement.
        val completedMovement = hasCompletedVerbAndAmount(combined)
        if (!completedMovement && statementCues.any { it in lower }) {
            return CaptureOutcome.Rejected(RejectionReason.STATEMENT)
        }
        if (!completedMovement && promoCues.any { it in lower }) {
            return CaptureOutcome.Rejected(RejectionReason.PROMO)
        }

        val spentIdx = spentCues.mapNotNull { cue -> lower.indexOf(cue).takeIf { it >= 0 } }
        val incomeIdx = incomeCues.mapNotNull { cue -> lower.indexOf(cue).takeIf { it >= 0 } }
        if (spentIdx.isEmpty() && incomeIdx.isEmpty()) {
            // An explicit sign on a currency amount ("-€45.00", "+$10") is itself a cue.
            val signed = Regex("""[+\-−]\s*$currencyPrefix""", RegexOption.IGNORE_CASE)
            if (!signed.containsMatchIn(combined)) {
                val balanceOnly = balanceCues.any { it in lower } &&
                    markedAmountRegex.containsMatchIn(combined)
                return CaptureOutcome.Rejected(
                    if (balanceOnly) RejectionReason.BALANCE_ONLY else RejectionReason.NO_DIRECTION,
                )
            }
        }

        // Every marked amount being a balance means the alert carries no transaction.
        val hit = pickAmount(combined, spentIdx + incomeIdx)
            ?: return CaptureOutcome.Rejected(
                if (markedAmountRegex.containsMatchIn(combined)) {
                    RejectionReason.BALANCE_ONLY
                } else {
                    RejectionReason.NO_AMOUNT
                },
            )
        if (hit.value <= BigDecimal.ZERO || hit.value > MAX_AMOUNT) {
            return CaptureOutcome.Rejected(RejectionReason.NO_AMOUNT)
        }

        // Direction: explicit sign wins; an explicit reversal phrase is income even when
        // the alert mentions the original debit; otherwise the cue nearest the amount
        // decides (a stray "refund initiated" line loses to a nearer completed debit).
        val strongReversal = Regex(
            """\b(?:has been|was|is)\s+reversed\b|\breversed to\b|\breversal of\b|\bcredited back\b""",
            RegexOption.IGNORE_CASE,
        ).containsMatchIn(combined)
        val type = when {
            hit.sign == "-" || hit.sign == "−" -> MoneyDirection.SPENT
            hit.sign == "+" -> MoneyDirection.INCOME
            strongReversal -> MoneyDirection.INCOME
            spentIdx.isEmpty() -> MoneyDirection.INCOME
            incomeIdx.isEmpty() -> MoneyDirection.SPENT
            else -> {
                val dSpent = spentIdx.minOf { kotlin.math.abs(it - hit.start) }
                val dIncome = incomeIdx.minOf { kotlin.math.abs(it - hit.start) }
                if (dIncome < dSpent) MoneyDirection.INCOME else MoneyDirection.SPENT
            }
        }

        val merchant = extractMerchant(title, text, type, packageName)
        val accountHint = extractAccountHint(combined)
        val reference = extractReference(combined)
        val minuteBucket = detectedAtEpochMillis / 60_000L
        val dedupMerchant = canonicalMerchantForDedup(merchant)
        val dedupKey = "$packageName|${hit.value.toPlainString()}|$dedupMerchant|$minuteBucket"
        return CaptureOutcome.Parsed(
            ParsedCapture(
                amount = hit.value,
                type = type,
                merchant = merchant,
                currencyCode = hit.currencyCode,
                dedupKey = dedupKey,
                accountHintDigits = accountHint,
                reference = reference,
                confidence = confidence(knownSource, reference, accountHint, merchant),
            ),
        )
    }

    /** Compatibility wrapper: the capture when [classify] accepts it, otherwise null. */
    fun parse(
        packageName: String,
        title: String,
        text: String,
        detectedAtEpochMillis: Long,
        knownSource: Boolean = false,
    ): ParsedCapture? =
        (classify(packageName, title, text, detectedAtEpochMillis, knownSource) as? CaptureOutcome.Parsed)
            ?.capture

    // Confidence only annotates/orders; every capture still needs explicit confirmation.
    private fun confidence(
        knownSource: Boolean,
        reference: String?,
        accountHint: String?,
        merchant: String,
    ): Double {
        var score = 0.45
        if (knownSource) score += 0.25
        if (reference != null) score += 0.15
        if (accountHint != null) score += 0.10
        if (merchant.isNotBlank() && merchant != "Payment") score += 0.05
        if (!knownSource && reference == null && accountHint == null) score -= 0.15
        return score.coerceIn(0.0, 1.0)
    }

    private val MAX_AMOUNT = BigDecimal("999999999999")

    private fun pickAmount(text: String, cuePositions: List<Int>): AmountHit? {
        val marked = markedAmountRegex.findAll(text).mapNotNull { m ->
            val value = parseAmountToken(m.groupValues[3]) ?: return@mapNotNull null
            val prefix = m.groupValues[2].lowercase(Locale.ROOT)
            AmountHit(
                value = value,
                start = m.range.first,
                sign = m.groupValues[1],
                currencyCode = symbolToCode[prefix] ?: prefix.uppercase(Locale.ROOT),
            )
        }.toList()
        if (marked.isNotEmpty()) {
            // Drop amounts that are the first marked amount after a balance cue
            // ("Avl Bal Rs.."): they are balances, not transactions. A balance cue binds
            // only to the next amount — later amounts after an intervening amount are
            // transactions again ("Balance Rs.10,000. Rs.500 debited…"). If every marked
            // amount is a balance, the alert carries no transaction: reject it instead of
            // falling back to the balance (a cue word elsewhere must not rescue it).
            val lowerText = text.lowercase(Locale.ROOT)
            val isBalance = { hit: AmountHit ->
                balanceCues.any { cue ->
                    var idx = lowerText.indexOf(cue)
                    var found = false
                    while (idx >= 0 && idx < hit.start) {
                        val intervening = marked.any { other ->
                            other.start > idx && other.start < hit.start
                        }
                        if (!intervening) found = true
                        idx = lowerText.indexOf(cue, idx + cue.length)
                    }
                    found
                }
            }
            val nonBalance = marked.filterNot(isBalance)
            if (nonBalance.isEmpty()) return null
            val candidates = nonBalance
            // The amount closest to a direction cue is the transaction amount; balances
            // mentioned elsewhere in the same alert lose.
            return candidates.minByOrNull { hit ->
                cuePositions.minOfOrNull { kotlin.math.abs(it - hit.start) } ?: Int.MAX_VALUE
            } ?: candidates.first()
        }

        val codeAfter = codeAfterRegex.find(text)
        if (codeAfter != null) {
            val value = parseAmountToken(codeAfter.groupValues[1])
            if (value != null) {
                return AmountHit(value, codeAfter.range.first, "", codeAfter.groupValues[2].uppercase(Locale.ROOT))
            }
        }

        // No currency marker: accept a single plausible decimal amount only.
        val plain = plainAmountRegex.findAll(text).mapNotNull { m ->
            val token = m.value
            if (!token.contains('.')) return@mapNotNull null
            val value = parseAmountToken(token) ?: return@mapNotNull null
            if (value <= BigDecimal.ZERO) return@mapNotNull null
            AmountHit(value, m.range.first, "", null)
        }.toList()
        return plain.singleOrNull()
    }

    // Last-4 account hint from masked account/card references ("a/c XX1234", "card ending
    // 5678"). Only a standalone 4-digit group counts — amounts and full account numbers
    // (longer digit runs) never match via the lookarounds.
    private val maskedHintRegex = Regex("""(?i)(?:xx|\*\*+|••+)(\d{4})(?!\d)""")
    private val hintDigitsRegex = Regex("""(?<![\d])(\d{4})(?!\d)""")
    private val hintKeywords = listOf("a/c", "account", "acct", "card ending", "ending", "ends with", "last 4")

    private fun extractAccountHint(combined: String): String? {
        maskedHintRegex.find(combined)?.let { return it.groupValues[1] }
        val lower = combined.lowercase(Locale.ROOT)
        for (keyword in hintKeywords) {
            var idx = lower.indexOf(keyword)
            while (idx >= 0) {
                val window = combined.substring(idx, (idx + 40).coerceAtMost(combined.length))
                hintDigitsRegex.find(window)?.let { return it.groupValues[1] }
                idx = lower.indexOf(keyword, idx + keyword.length)
            }
        }
        return null
    }

    // Reference order: UPI path digits -> keyed RRN/UTR/ref -> bare 12-digit only when
    // the text actually mentions UPI (a 12-digit run elsewhere may be an account number).
    private val upiPathReferenceRegex =
        Regex("""\bupi/(?:p2m|p2a|cr|dr)/(\d{6,})/""", RegexOption.IGNORE_CASE)
    private val keyedReferenceRegex = Regex(
        """\b(?:upi ref|ref no|rrn|utr|txn id|imps ref)\b[^A-Za-z0-9]{0,6}([A-Za-z0-9]{6,})""",
        RegexOption.IGNORE_CASE,
    )
    private val bareUpiReferenceRegex = Regex("""(?<!\d)(\d{12})(?!\d)""")

    private fun extractReference(combined: String): String? {
        upiPathReferenceRegex.find(combined)?.let { return it.groupValues[1] }
        keyedReferenceRegex.find(combined)?.let { return it.groupValues[1] }
        if ("upi" in combined.lowercase(Locale.ROOT)) {
            bareUpiReferenceRegex.find(combined)?.let { return it.groupValues[1] }
        }
        return null
    }

    // A VPA is a UPI address: local part @ handle. Only the local part is merchant-ish.
    private val vpaRegex =
        Regex("""\b([a-z0-9][a-z0-9._-]{1,63})@([a-z][a-z0-9]{1,30})\b""", RegexOption.IGNORE_CASE)
    private val vpaNoiseTokens = setOf(
        "paytmqr", "gpay", "phonepe", "bharatpe", "qr", "merchant", "upi",
    )

    private fun extractVpa(text: String): String? =
        vpaRegex.find(text)?.value?.lowercase(Locale.ROOT)

    private fun merchantFromVpa(vpa: String): String? {
        val local = vpa.substringBefore('@')
        if (local.all { it.isDigit() }) return null
        val tokens = local.split('.', '_', '-')
            .filter { it.isNotBlank() && it !in vpaNoiseTokens }
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { token ->
            token.replaceFirstChar { it.titlecase(Locale.ROOT) }
        }.take(40)
    }

    // Brand aliases shared by dedup and merchant display later; exact-token replacement
    // keeps unrelated names ("grocer") untouched.
    private val merchantAliases = mapOf(
        "instamart" to "swiggy",
        "grofers" to "blinkit",
        "one97" to "paytm",
    )

    private fun canonicalMerchantForDedup(merchant: String): String {
        var lower = merchant.lowercase(Locale.ROOT).trim()
        for ((from, to) in merchantAliases) {
            lower = lower.replace(Regex("""\b${Regex.escape(from)}\b"""), to)
        }
        return lower
    }

    private fun extractMerchant(
        title: String,
        text: String,
        type: MoneyDirection,
        packageName: String,
    ): String {
        val patterns = if (type == MoneyDirection.SPENT) {
            listOf(
                Regex("""\bat\s+([A-Za-z0-9][A-Za-z0-9 .&'\-]{1,39})"""),
                // "spent on AMAZON" — capitalized only, so "on 05 Jan"/"on card" never match.
                Regex("""\bon\s+([A-Z][A-Za-z0-9 .&'\-]{1,39})"""),
                // UPI handle: "to swiggy@okaxis" — the part before @ is the merchant.
                Regex("""\bto\s+([A-Za-z0-9][A-Za-z0-9 .&'\-]{1,39})@"""),
                Regex("""\btowards\s+([A-Za-z0-9][A-Za-z0-9 .&'\-]{1,39})""", RegexOption.IGNORE_CASE),
                Regex("""\bpaid to\s+([A-Za-z0-9][A-Za-z0-9 .&'\-]{1,39})""", RegexOption.IGNORE_CASE),
                // "debited for AMAZON PRIME" — capitalized only, so "for 05 Jan"/"for your account" never match.
                Regex("""\bfor\s+([A-Z][A-Za-z0-9 .&'\-]{1,39})"""),
                Regex("""\bto\s+([A-Z][A-Za-z0-9 .&'\-]{1,39})"""),
            )
        } else {
            listOf(
                Regex("""\bfrom\s+([A-Za-z0-9][A-Za-z0-9 .&'\-]{1,39})""", RegexOption.IGNORE_CASE),
                Regex("""\bat\s+([A-Za-z0-9][A-Za-z0-9 .&'\-]{1,39})"""),
            )
        }
        val source = if (text.isNotBlank()) text else title
        for (pattern in patterns) {
            val raw = pattern.find(source)?.groupValues?.get(1)?.trim() ?: continue
            val cleaned = raw
                .substringBefore(" on ")
                // Cut only a sentence-ending dot ("STORE. Ref…"), not dots inside a
                // name/handle ("tea.stall@okhdfc" -> "tea.stall").
                .let { s ->
                    val cut = s.indices.firstOrNull { i ->
                        s[i] == '.' && (i == s.lastIndex || !s[i + 1].isLetterOrDigit())
                    }
                    if (cut != null) s.substring(0, cut) else s
                }
                // Trailing domain suffix is not part of the merchant ("NETFLIX.COM" -> "NETFLIX"),
                // unlike internal dots in UPI handles ("tea.stall").
                .replace(Regex("""\.(?:com|in|co|org|net)$""", RegexOption.IGNORE_CASE), "")
                .substringBefore(',')
                .substringBefore(" via ")
                .substringBefore(" using ")
                // Direction verb / account phrase right after the merchant is not part
                // of it ("to RAHUL SHARMA debited from a/c ..." -> "RAHUL SHARMA").
                .replace(Regex("""\s+(debited|credited|spent|paid|sent)\b.*$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s+from\s+(a/c|your|account|acct)\b.*$""", RegexOption.IGNORE_CASE), "")
                .let { s ->
                    val cut = Regex("""\s+(?:upi|ref|rrn|utr|txn)\b""", RegexOption.IGNORE_CASE)
                        .find(s)?.range?.first
                    if (cut != null) s.substring(0, cut) else s
                }
                .replace(
                    Regex(
                        """\s+(?:pvt\.?\s*ltd|private\s+limited|ltd|limited)\.?$""",
                        RegexOption.IGNORE_CASE,
                    ),
                    "",
                )
                .trim()
                .trimEnd('-', ' ')
            // Reject masked-account junk ("a/c XX9999", "your account"), all-digit tokens
            // and date-like tokens ("12/01/2026") captured as a merchant.
            val lowered = cleaned.lowercase(Locale.ROOT)
            val junkPrefixes = listOf("a/c", "account", "acct", "card", "your ", "the ", "xx", "**")
            val dateLike = Regex("""\b\d{1,2}[-/]\d{1,2}[-/]\d{2,4}\b""").containsMatchIn(cleaned)
            if (cleaned.length >= 2 && junkPrefixes.none { p -> lowered.startsWith(p) } &&
                cleaned.any { it.isLetter() } && !dateLike
            ) {
                return cleaned.take(40)
            }
        }
        extractVpa(source)?.let { vpa ->
            merchantFromVpa(vpa)?.let { return it }
        }
        val fallback = title.trim().substringBefore('.').trim()
        val genericTitles = setOf("bank alert", "payment alert", "notification", "alert", "upi", "sms", "message")
        // SMS sender ids ("VM-HDFCBK", "AXISBK") are routing headers, not merchants.
        val senderId = Regex("""^[A-Z]{2}[- ]?[A-Z0-9]{4,}$""").matches(fallback)
        return when {
            // Letter required: numeric sender ids/titles (phone numbers) are not merchants.
            fallback.length >= 2 && fallback.any { it.isLetter() } && !senderId &&
                fallback.lowercase(Locale.ROOT) !in genericTitles -> fallback.take(40)
            // SMS provenance ("sms:VM-HDFCBK") has no dot; only real packages yield a name.
            '.' in packageName -> packageName.substringAfterLast('.').replace('_', ' ').trim()
                .ifBlank { "Payment" }
                .take(40)
            else -> "Payment"
        }
    }
}
