package com.danilkinkin.buckwheat.parser.corpus

import com.danilkinkin.buckwheat.parser.MoneyDirection
import java.time.LocalDate

/**
 * One expected notification parse. Null fields are not checked, so a fixture only
 * asserts the fields that matter for its bank template. `null` [NotificationCase.expected]
 * means the message must be rejected entirely.
 */
data class ExpectedCapture(
    val amount: String? = null,
    val type: MoneyDirection? = null,
    val merchant: String? = null,
    val currency: String? = null,
    val accountHint: String? = null,
    val reference: String? = null,
    val noReference: Boolean = false,
    val confidence: Double? = null,
)

data class NotificationCase(
    val name: String,
    val pkg: String,
    val title: String,
    val text: String,
    val at: Long = 1_700_000_000_000L,
    val knownSource: Boolean = false,
    val expected: ExpectedCapture?,
)

/** One expected statement row; null fields are not checked. */
data class ExpectedRow(
    val date: LocalDate? = null,
    val commentContains: String? = null,
    val type: MoneyDirection? = null,
    val amount: String? = null,
)

data class CsvCase(
    val name: String,
    val csv: String,
    val expected: List<ExpectedRow>,
    val skipped: Int? = null,
)

data class PdfLineCase(
    val name: String,
    val lines: List<String>,
    val expected: List<ExpectedRow>,
)

/**
 * Masked fixtures only: account digits are fake (XX1234), merchants are public brands,
 * and no customer name, phone number, reference number or raw bank message is stored.
 *
 * Grouping mirrors the source apps' harnesses: one group per bank/wallet template plus an
 * explicit rejected group (OTP, secret, failed, request, balance-only). Add one regression
 * case per real mis-parse instead of editing an unrelated fixture.
 */
object NotificationCorpus {
    val cases: List<NotificationCase> = listOf(
        // HDFC
        NotificationCase(
            name = "hdfc debit with balance and account hint",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Rs.1,250.00 debited from a/c XX1234 on 12-01-26 to SWIGGY. Avl Bal Rs.4,500.00",
            expected = ExpectedCapture(
                amount = "1250.00", type = MoneyDirection.SPENT,
                merchant = "SWIGGY", currency = "INR", accountHint = "1234",
            ),
        ),
        NotificationCase(
            name = "hdfc salary credit",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Rs.5,000.00 credited to a/c XX5678 on 12-01-26 from ACME PAYROLL. Avl Bal Rs.10,000.00",
            expected = ExpectedCapture(
                amount = "5000.00", type = MoneyDirection.INCOME,
                merchant = "ACME PAYROLL", currency = "INR", accountHint = "5678",
            ),
        ),
        // ICICI
        NotificationCase(
            name = "icici card spend",
            pkg = "com.icicibank",
            title = "ICICI Bank",
            text = "Rs.799.00 spent at BOOKMYSHOW using ICICI Card ending 4321.",
            expected = ExpectedCapture(
                amount = "799.00", type = MoneyDirection.SPENT,
                merchant = "BOOKMYSHOW", currency = "INR", accountHint = "4321",
            ),
        ),
        // SBI
        NotificationCase(
            name = "sbi debit by amount",
            pkg = "com.sbi",
            title = "State Bank of India",
            text = "Your a/c XX1111 debited by Rs.500.00 on 12Jan26. Avl Bal Rs.9,000.00",
            expected = ExpectedCapture(
                amount = "500.00", type = MoneyDirection.SPENT, accountHint = "1111",
            ),
        ),
        // Axis
        NotificationCase(
            name = "axis upi transfer out",
            pkg = "com.axisbank",
            title = "Axis Bank",
            text = "INR 1,000.00 debited from A/c XX2222 to RAHUL SHARMA via UPI. Avl Bal INR 5,000.00",
            expected = ExpectedCapture(
                amount = "1000.00", type = MoneyDirection.SPENT,
                merchant = "RAHUL SHARMA", currency = "INR", accountHint = "2222",
            ),
        ),
        // Kotak
        NotificationCase(
            name = "kotak inward neft",
            pkg = "com.kotakbank",
            title = "Kotak Bank",
            text = "Inward NEFT of Rs.2,500.00 received in a/c XX3333 from ACME CORP.",
            expected = ExpectedCapture(
                amount = "2500.00", type = MoneyDirection.INCOME, accountHint = "3333",
            ),
        ),
        // Paytm
        NotificationCase(
            name = "paytm wallet payment",
            pkg = "com.paytm",
            title = "Paytm",
            text = "Rs.250.00 paid to ZOMATO",
            expected = ExpectedCapture(
                amount = "250.00", type = MoneyDirection.SPENT,
                merchant = "ZOMATO", currency = "INR",
            ),
        ),
        // PhonePe
        NotificationCase(
            name = "phonepe sent to merchant",
            pkg = "com.phonepe",
            title = "PhonePe",
            text = "Rs.99.00 sent to NETFLIX",
            expected = ExpectedCapture(
                amount = "99.00", type = MoneyDirection.SPENT, merchant = "NETFLIX",
            ),
        ),
        // GPay
        NotificationCase(
            name = "gpay paid to merchant",
            pkg = "com.google.android.apps.nbu.paisa.user",
            title = "Google Pay",
            text = "You paid Rs.1,000 to AMAZON",
            expected = ExpectedCapture(
                amount = "1000.00", type = MoneyDirection.SPENT, merchant = "AMAZON",
            ),
        ),
        // Reversal is income even though the original debit is mentioned.
        NotificationCase(
            name = "reversal credit wins over original debit",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Rs.500.00 debited from a/c XX1234 has been reversed to your a/c XX1234.",
            expected = ExpectedCapture(
                amount = "500.00", type = MoneyDirection.INCOME, accountHint = "1234",
            ),
        ),
        // Foreign currency is parsed with its own code; conversion happens in :app.
        NotificationCase(
            name = "usd card spend",
            pkg = "com.example.wallet",
            title = "Wallet",
            text = "$12.50 spent at UBER",
            expected = ExpectedCapture(
                amount = "12.50", type = MoneyDirection.SPENT,
                merchant = "UBER", currency = "USD",
            ),
        ),
        // Explicit sign alone is a direction cue even without a verb.
        NotificationCase(
            name = "signed euro amount without verb",
            pkg = "com.example.wallet",
            title = "Wallet",
            text = "-€45.00",
            expected = ExpectedCapture(
                amount = "45.00", type = MoneyDirection.SPENT, currency = "EUR",
            ),
        ),
        // F4: statement/promo wording must not hide a completed movement (negative controls).
        NotificationCase(
            name = "statement wording with completed debit still captures",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Statement generated. Rs.500.00 debited from a/c XX1234.",
            expected = ExpectedCapture(
                amount = "500.00", type = MoneyDirection.SPENT, accountHint = "1234",
            ),
        ),
        NotificationCase(
            name = "promo wording with completed debit still captures",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Offer: Rs.500.00 debited from a/c XX1234 for SWIGGY order",
            expected = ExpectedCapture(
                amount = "500.00", type = MoneyDirection.SPENT, accountHint = "1234",
            ),
        ),
        // F4: refund override.
        NotificationCase(
            name = "refund credit is income",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Refund of Rs.500.00 credited to your a/c XX1234",
            expected = ExpectedCapture(
                amount = "500.00", type = MoneyDirection.INCOME, accountHint = "1234",
            ),
        ),
        NotificationCase(
            name = "stray refund mention does not flip a completed debit",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Rs.500.00 debited from a/c XX1234. Refund initiated for a different order.",
            expected = ExpectedCapture(
                amount = "500.00", type = MoneyDirection.SPENT, accountHint = "1234",
            ),
        ),
        // F4: reference extraction order.
        NotificationCase(
            name = "upi path reference beats keyed reference",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Rs.500.00 debited from a/c XX1234. UPI/P2M/123456789012/MERCHANT. RRN 987654321099",
            expected = ExpectedCapture(reference = "123456789012"),
        ),
        NotificationCase(
            name = "keyed upi reference",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Rs.500.00 debited from a/c XX1234. UPI Ref 456789012345",
            expected = ExpectedCapture(reference = "456789012345"),
        ),
        NotificationCase(
            name = "bare twelve digit reference only when upi is mentioned",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Rs.500.00 debited via UPI. Txn 111122223333.",
            expected = ExpectedCapture(reference = "111122223333"),
        ),
        NotificationCase(
            name = "bare twelve digit without upi is not a reference",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Rs.500.00 debited. Txn 111122223333.",
            expected = ExpectedCapture(noReference = true),
        ),
        // F4: VPA merchant derivation and cleanup.
        NotificationCase(
            name = "merchant derived from vpa when no merchant pattern matches",
            pkg = "com.example.wallet",
            title = "Wallet",
            text = "Rs.100.00 debited for order. swiggy.stores@axb",
            expected = ExpectedCapture(merchant = "Swiggy Stores"),
        ),
        NotificationCase(
            name = "all digit vpa local part is rejected",
            pkg = "com.example.wallet",
            title = "Bank Alert",
            text = "Rs.100.00 debited. 123456789@paytm",
            expected = ExpectedCapture(merchant = "wallet"),
        ),
        NotificationCase(
            name = "merchant legal suffix stripped",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Rs.100.00 spent at ACME STORES PVT LTD",
            expected = ExpectedCapture(merchant = "ACME STORES"),
        ),
        // F4: confidence bands. Annotation only; never auto-posts.
        NotificationCase(
            name = "confidence high for known source with reference and hint",
            pkg = "com.hdfcbank",
            title = "HDFC Bank",
            text = "Rs.500.00 debited from a/c XX1234. UPI Ref 456789012345",
            knownSource = true,
            expected = ExpectedCapture(confidence = 1.0),
        ),
        NotificationCase(
            name = "confidence low for unknown source without reference or hint",
            pkg = "com.example.wallet",
            title = "Bank Alert",
            text = "Rs.100.00 debited",
            expected = ExpectedCapture(confidence = 0.35),
        ),
    )

    /** Messages that must never become a capture. */
    val rejected: List<NotificationCase> = listOf(
        NotificationCase(
            name = "otp is not a transaction",
            pkg = "com.hdfcbank", title = "HDFC Bank",
            text = "123456 is your OTP for transaction of Rs.500.00. Do not share.",
            expected = null,
        ),
        NotificationCase(
            name = "cvv mention rejects whole message",
            pkg = "com.icicibank", title = "ICICI Bank",
            text = "Rs.500.00 spent at STORE. CVV 123",
            expected = null,
        ),
        NotificationCase(
            name = "failed debit moves no money",
            pkg = "com.sbi", title = "SBI",
            text = "Rs.500.00 debited from a/c XX1234 failed",
            expected = null,
        ),
        NotificationCase(
            name = "collect request is not a payment",
            pkg = "com.phonepe", title = "PhonePe",
            text = "Collect request of Rs.500.00 from RAHUL",
            expected = null,
        ),
        NotificationCase(
            name = "balance-only alert is rejected",
            pkg = "com.axisbank", title = "Axis Bank",
            text = "Avl Bal Rs.9,000.00",
            expected = null,
        ),
        NotificationCase(
            name = "full card number is never captured",
            pkg = "com.example.wallet", title = "Wallet",
            text = "Rs.100.00 spent at STORE using card 4111-1111-1111-1111",
            expected = null,
        ),
        // F4 exclusion classes: each has a negative control above.
        NotificationCase(
            name = "future debit is rejected",
            pkg = "com.hdfcbank", title = "HDFC Bank",
            text = "Rs.500.00 will be debited from your a/c XX1234 on 20-12-26",
            expected = null,
        ),
        NotificationCase(
            name = "scheduled payment is rejected",
            pkg = "com.hdfcbank", title = "HDFC Bank",
            text = "Payment of Rs.500.00 is scheduled for tomorrow",
            expected = null,
        ),
        NotificationCase(
            name = "mandate setup is rejected",
            pkg = "com.hdfcbank", title = "HDFC Bank",
            text = "e-mandate created for Rs.500.00",
            expected = null,
        ),
        NotificationCase(
            name = "statement total due is rejected",
            pkg = "com.hdfcbank", title = "HDFC Bank",
            text = "Your total amount due is Rs.5,000.00",
            expected = null,
        ),
        NotificationCase(
            name = "promo cashback is rejected",
            pkg = "com.hdfcbank", title = "HDFC Bank",
            text = "Congratulations! Win cashback up to Rs.500.00",
            expected = null,
        ),
        NotificationCase(
            name = "card offer is rejected",
            pkg = "com.hdfcbank", title = "HDFC Bank",
            text = "Offer of Rs.500.00 on your card",
            expected = null,
        ),
    )

    val all: List<NotificationCase> = cases + rejected
}
