package com.danilkinkin.buckwheat.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class MoneyNotificationParserTest {

    private val t0 = 1_700_000_000_000L

    private fun parse(
        title: String,
        text: String,
        pkg: String = "com.axis.bank",
        at: Long = t0,
    ) = MoneyNotificationParser.parse(pkg, title, text, at)

    private fun assertAmount(expected: String, actual: BigDecimal) {
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }

    @Test
    fun rupeeDebitWithIndianGrouping() {
        val result = parse(
            title = "Axis Bank",
            text = "Rs. 1,234.00 debited from a/c xx1234 at AMAZON on 05 Jan.Available balance Rs.10,000.00",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.SPENT, result.type)
        assertAmount("1234.00", result.amount)
        assertEquals("INR", result.currencyCode)
        assertEquals("AMAZON", result.merchant)
    }

    @Test
    fun dollarSpend() {
        val result = parse(
            title = "Card alert",
            text = "You spent $12.30 at Starbucks",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.SPENT, result.type)
        assertAmount("12.30", result.amount)
        assertEquals("USD", result.currencyCode)
        assertEquals("Starbucks", result.merchant)
    }

    @Test
    fun rupeeSymbolCreditIsIncome() {
        val result = parse(
            title = "HDFC Bank",
            text = "₹5,000.00 credited to your account from EMPLOYER PAYROLL",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.INCOME, result.type)
        assertAmount("5000.00", result.amount)
        assertEquals("INR", result.currencyCode)
    }

    @Test
    fun balanceOnlyAlertRejected() {
        val result = parse(
            title = "Bank alert",
            text = "Your available balance is Rs.10,000.00. Thank you for banking with us.",
        )
        assertNull(result)
    }

    @Test
    fun otpRejectedEvenWithAmount() {
        val result = parse(
            title = "OTP",
            text = "Your OTP is 123456. Never share it. Rs.100 debited",
        )
        assertNull(result)
    }

    @Test
    fun explicitMinusSignIsSpend() {
        val result = parse(
            title = "Payment",
            text = "-€45.00 payment at REWE Markt",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.SPENT, result!!.type)
        assertAmount("45.00", result.amount)
        assertEquals("EUR", result.currencyCode)
    }

    @Test
    fun balanceBeforeDebitDoesNotWin() {
        // Amount nearest the direction cue wins over a balance mentioned first.
        val result = parse(
            title = "Bank",
            text = "Balance Rs.10,000.00. Rs.500.00 debited at DMART",
        )
        assertNotNull(result)
        assertAmount("500.00", result!!.amount)
        assertEquals(MoneyDirection.SPENT, result.type)
    }

    @Test
    fun plainDecimalWithoutCurrencyAcceptedOnce() {
        val result = parse(
            title = "Wallet",
            text = "You paid 250.00 to the metro card",
        )
        assertNotNull(result)
        assertAmount("250.00", result!!.amount)
        assertEquals(MoneyDirection.SPENT, result.type)
    }

    @Test
    fun noAmountRejected() {
        assertNull(parse(title = "Bank", text = "Rs. debited from your account"))
    }

    @Test
    fun dedupKeyStableWithinMinuteBucket() {
        val base = t0 - (t0 % 60_000)
        val a = parse("Axis Bank", "Rs.100.00 debited at SHOP", at = base)
        val b = parse("Axis Bank", "Rs.100.00 debited at SHOP", at = base + 45_000)
        val c = parse("Axis Bank", "Rs.100.00 debited at SHOP", at = base + 61_000)
        assertNotNull(a); assertNotNull(b); assertNotNull(c)
        assertEquals(a!!.dedupKey, b!!.dedupKey)
        assertTrue(a.dedupKey != c!!.dedupKey)
    }

    @Test
    fun hintFromMaskedAccount() {
        val result = parse(
            title = "Axis Bank",
            text = "Rs. 1,234.00 debited from a/c xx1234 at AMAZON on 05 Jan.Available balance Rs.10,000.00",
        )
        assertNotNull(result)
        assertEquals("1234", result!!.accountHintDigits)
    }

    @Test
    fun hintFromCardEnding() {
        val result = parse(
            title = "Bank",
            text = "Rs.750.00 debited from card ending 5678 at Metro",
        )
        assertNotNull(result)
        assertEquals("5678", result!!.accountHintDigits)
    }

    @Test
    fun noHintWhenAbsent() {
        val result = parse(title = "Card alert", text = "You spent $12.30 at Starbucks")
        assertNotNull(result)
        assertNull(result!!.accountHintDigits)
    }

    @Test
    fun upiSentToMerchant() {
        val result = parse(
            title = "Bank SMS",
            text = "Sent Rs.500.00 to SWIGGY via UPI Ref 123456789012",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.SPENT, result!!.type)
        assertAmount("500.00", result.amount)
        assertEquals("SWIGGY", result.merchant)
    }

    @Test
    fun paidToMerchantViaUpi() {
        val result = parse(
            title = "UPI",
            text = "Paid Rs.1,250.00 to Zomato via UPI",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.SPENT, result!!.type)
        assertAmount("1250.00", result.amount)
        assertEquals("Zomato", result.merchant)
    }

    @Test
    fun salaryCreditBalanceIgnored() {
        val result = parse(
            title = "VM-HDFCBK",
            text = "Avl Bal Rs.60,000.00. Salary credited Rs.10,000.00 to a/c XX4321 from EMPLOYER",
            pkg = "sms:VM-HDFCBK",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.INCOME, result!!.type)
        assertAmount("10000.00", result.amount)
        assertEquals("4321", result.accountHintDigits)
        assertEquals("EMPLOYER", result.merchant)
    }

    @Test
    fun cardSpendAtMerchant() {
        val result = parse(
            title = "Bank SMS",
            text = "Rs.750.00 spent on card ending 4312 at NETFLIX.COM on 03-Dec",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.SPENT, result!!.type)
        assertAmount("750.00", result.amount)
        assertEquals("NETFLIX", result.merchant)
    }

    @Test
    fun senderIdTitleNotMerchant() {
        val result = parse(
            title = "VM-HDFCBK",
            text = "Rs.500.00 debited from your account",
            pkg = "sms:VM-HDFCBK",
        )
        assertNotNull(result)
        assertEquals("Payment", result!!.merchant)
    }

    @Test
    fun paidToMaskedAccountNotMerchant() {
        val result = parse(
            title = "Bank",
            text = "Rs.300.00 paid to a/c XX9999",
        )
        assertNotNull(result)
        assertEquals("Bank", result!!.merchant)
    }

    @Test
    fun fullAccountNumberIsNotAHint() {
        val result = parse(
            title = "Bank",
            text = "Rs.100.00 debited from a/c 1234567890 at SHOP",
        )
        assertNotNull(result)
        assertNull(result!!.accountHintDigits)
    }

    @Test
    fun numericSenderTitleIsNotMerchant() {
        // Phone-number style SMS sender must never land as the stored merchant.
        val result = parse(
            title = "9876543210",
            text = "Rs.500.00 debited from a/c XX1234",
            pkg = "sms:9f2c41ab77d03e51",
        )
        assertNotNull(result)
        assertEquals("Payment", result!!.merchant)
    }

    @Test
    fun cvvTextRejectedEvenWithDebitCue() {
        // Sensitive card secrets reject the whole text before any amount scan.
        val result = parse(
            title = "Card alert",
            text = "Rs.500.00 debited. CVV 123 for card ending 4312",
            pkg = "com.axis.bank",
        )
        assertNull(result)
    }

    @Test
    fun fullCardNumberRejected() {
        val result = parse(
            title = "Card alert",
            text = "Rs.500.00 spent on card 4111 1111 1111 1111 at STORE",
            pkg = "com.axis.bank",
        )
        assertNull(result)
    }

    @Test
    fun passwordAndAtmPinTextsRejected() {
        assertNull(
            parse(
                title = "Bank",
                text = "Rs.500.00 debited. Your password was changed",
                pkg = "com.axis.bank",
            ),
        )
        assertNull(
            parse(
                title = "Bank",
                text = "Rs.500.00 withdrawn. ATM PIN attempts exceeded",
                pkg = "com.axis.bank",
            ),
        )
    }

    @Test
    fun impsCreditIsIncome() {
        val result = parse(
            title = "HDFC Bank",
            text = "Rs.2,000.00 credited via IMPS from JOHN DOE. Ref 123456789012",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.INCOME, result!!.type)
        assertAmount("2000.00", result.amount)
        assertEquals("INR", result.currencyCode)
    }

    @Test
    fun neftCreditIsIncome() {
        val result = parse(
            title = "ICICI Bank",
            text = "NEFT Rs.15,000.00 credited to a/c XX7890 from ACME CORP",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.INCOME, result!!.type)
        assertAmount("15000.00", result.amount)
        assertEquals("7890", result.accountHintDigits)
    }

    @Test
    fun upiReceivedFromPersonIsIncome() {
        val result = parse(
            title = "UPI",
            text = "You received Rs.300.00 from RAHUL SHARMA via UPI",
            pkg = "com.google.android.apps.nbu.paisa.user",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.INCOME, result!!.type)
        assertAmount("300.00", result.amount)
        assertEquals("RAHUL SHARMA", result.merchant)
    }

    @Test
    fun upiHandleMerchant() {
        val result = parse(
            title = "UPI",
            text = "Paid Rs.450.00 to tea.stall@okhdfc via UPI",
            pkg = "com.google.android.apps.nbu.paisa.user",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.SPENT, result!!.type)
        assertAmount("450.00", result.amount)
        assertEquals("tea.stall", result.merchant)
    }

    @Test
    fun balanceOnlyWithCreditCueRejected() {
        // Balance amount must never become a transaction just because a cue word ("credited")
        // appears elsewhere in the same alert.
        assertNull(
            parse(
                title = "Bank",
                text = "Avl Bal Rs.10,000.00. Interest credited tomorrow at noon",
                pkg = "com.axis.bank",
            ),
        )
    }

    @Test
    fun balanceOnlyWithDebitCueRejected() {
        assertNull(
            parse(
                title = "Bank",
                text = "Available balance Rs.10,000.00. Last amount debited yesterday",
                pkg = "com.axis.bank",
            ),
        )
    }

    @Test
    fun longBalancePhraseBeforeDebitStillPicksDebit() {
        val result = parse(
            title = "Bank",
            text = "Your available balance is Rs.10,000.00. Rs.500.00 debited at DMART",
        )
        assertNotNull(result)
        assertAmount("500.00", result!!.amount)
        assertEquals(MoneyDirection.SPENT, result.type)
    }

    @Test
    fun avlBalDotBalanceIgnored() {
        val result = parse(
            title = "Bank",
            text = "Avl.Bal. Rs.60,000.00. Salary credited Rs.10,000.00 from EMPLOYER",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.INCOME, result!!.type)
        assertAmount("10000.00", result.amount)
    }

    @Test
    fun collectRequestRejected() {
        // A UPI collect request is pending approval, not money received — even though
        // "received" is an income cue.
        assertNull(
            parse(
                title = "UPI",
                text = "Collect request received for Rs.800.00 from RAHUL SHARMA. Approve in UPI app",
                pkg = "com.google.android.apps.nbu.paisa.user",
            ),
        )
    }

    @Test
    fun paymentRequestReceivedRejected() {
        assertNull(
            parse(
                title = "UPI",
                text = "A payment request of Rs.1,200.00 has been received from ACME CORP",
                pkg = "com.google.android.apps.nbu.paisa.user",
            ),
        )
    }

    @Test
    fun requestToCollectRejected() {
        // "sent" is a spend cue, but a request to collect moves no money yet.
        assertNull(
            parse(
                title = "UPI",
                text = "SHOP sent a request to collect Rs.650.00",
                pkg = "com.google.android.apps.nbu.paisa.user",
            ),
        )
    }

    @Test
    fun completedDebitWithRequestedWordingStillCaptures() {
        // Positive control: narrow request phrases must not block real transactions
        // that merely mention "requested".
        val result = parse(
            title = "Bank",
            text = "Rs.500.00 debited at DMART as requested by you",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.SPENT, result!!.type)
        assertAmount("500.00", result.amount)
    }

    @Test
    fun trailingBalanceIgnored() {
        // Balance mentioned AFTER the debit must not win over the transaction amount.
        val result = parse(
            title = "Bank",
            text = "Rs.500.00 debited at DMART on 05 Jan. Avl Bal Rs.9,500.00",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.SPENT, result!!.type)
        assertAmount("500.00", result.amount)
        assertEquals("DMART", result.merchant)
    }

    @Test
    fun balanceAfterCreditIgnored() {
        val result = parse(
            title = "Bank",
            text = "Rs.10,000.00 credited from EMPLOYER. Balance: Rs.60,000.00",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.INCOME, result!!.type)
        assertAmount("10000.00", result.amount)
        assertEquals("EMPLOYER", result.merchant)
    }

    @Test
    fun balanceSandwichDebitWins() {
        // Balances before AND after the debit: both are balances, the debit is the txn.
        val result = parse(
            title = "Bank",
            text = "Avl Bal Rs.10,000.00. Rs.500.00 debited at DMART. New Bal Rs.9,500.00",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.SPENT, result!!.type)
        assertAmount("500.00", result.amount)
        assertEquals("DMART", result.merchant)
    }

    @Test
    fun cashbackCreditedIsIncome() {
        val result = parse(
            title = "Bank",
            text = "Cashback of Rs.25.00 credited to your wallet",
        )
        assertNotNull(result)
        assertEquals(MoneyDirection.INCOME, result!!.type)
        assertAmount("25.00", result.amount)
        assertEquals("INR", result.currencyCode)
    }

    @Test
    fun refundReversedCreditIsIncome() {
        val result = parse(
            title = "Axis Bank",
            text = "Rs.250.00 reversed to your a/c xx1234 from AMAZON",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.INCOME, result.type)
        assertAmount("250.00", result.amount)
        assertEquals("AMAZON", result.merchant)
    }

    @Test
    fun debitReversalAlertIsIncomeNotSpent() {
        val result = parse(
            title = "Axis Bank",
            text = "Rs.1,000.00 debited at DMART has been reversed and credited back to a/c xx1234",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.INCOME, result.type)
        assertAmount("1000.00", result.amount)
    }

    @Test
    fun impsDebitIsSpent() {
        val result = parse(
            title = "Bank",
            text = "IMPS transfer of Rs.5,000.00 to RAHUL SHARMA debited from a/c xx1234",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.SPENT, result.type)
        assertAmount("5000.00", result.amount)
        assertEquals("RAHUL SHARMA", result.merchant)
    }

    @Test
    fun neftDebitIsSpent() {
        val result = parse(
            title = "Bank",
            text = "NEFT transfer of Rs.15,000.00 to ACME CORP has been debited from your account",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.SPENT, result.type)
        assertAmount("15000.00", result.amount)
    }

    @Test
    fun neftCreditWordIsIncome() {
        val result = parse(
            title = "Bank",
            text = "NEFT credit of Rs.15,000.00 from ACME CORP",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.INCOME, result.type)
        assertAmount("15000.00", result.amount)
    }

    @Test
    fun autoDebitTowardsIsSpent() {
        val result = parse(
            title = "Bank",
            text = "Auto-debit of Rs.999.00 towards NETFLIX. A/c xx1234.",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.SPENT, result.type)
        assertAmount("999.00", result.amount)
        assertEquals("NETFLIX", result.merchant)
        assertEquals("1234", result.accountHintDigits)
    }

    @Test
    fun cardChargedIsSpent() {
        val result = parse(
            title = "Bank",
            text = "Rs.750.00 charged to your card ending 4312 at DMART",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.SPENT, result.type)
        assertAmount("750.00", result.amount)
        assertEquals("DMART", result.merchant)
        assertEquals("4312", result.accountHintDigits)
    }

    @Test
    fun neftInwardIsIncome() {
        val result = parse(
            title = "Bank",
            text = "Inward NEFT of Rs.15,000.00 from ACME CORP to a/c XX7890",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.INCOME, result.type)
        assertAmount("15000.00", result.amount)
        assertEquals("7890", result.accountHintDigits)
    }

    @Test
    fun spentOnMerchant() {
        val result = parse(
            title = "Bank",
            text = "Rs.1,200.00 spent on AMAZON on 05 Jan",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.SPENT, result.type)
        assertAmount("1200.00", result.amount)
        assertEquals("AMAZON", result.merchant)
    }

    @Test
    fun paidViaUpiToMerchant() {
        val result = parse(
            title = "Bank",
            text = "Paid Rs.500.00 via UPI to DMART on 05 Jan",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.SPENT, result.type)
        assertAmount("500.00", result.amount)
        assertEquals("DMART", result.merchant)
    }

    @Test
    fun debitedForMerchantIsSpent() {
        val result = parse(
            title = "Bank",
            text = "Rs.300.00 debited for AMAZON PRIME on 05 Jan",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.SPENT, result.type)
        assertAmount("300.00", result.amount)
        assertEquals("AMAZON PRIME", result.merchant)
    }

    @Test
    fun debitedForDateIsNotMerchant() {
        val result = parse(
            title = "Bank",
            text = "Rs.300.00 debited from a/c XX1234 for 05 Jan",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.SPENT, result.type)
        assertAmount("300.00", result.amount)
        assertEquals("Bank", result.merchant)
    }

    @Test
    fun rupeeSymbolDebit() {
        val result = parse(
            title = "Bank",
            text = "\u20B91,234.00 debited at DMART",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.SPENT, result.type)
        assertAmount("1234.00", result.amount)
        assertEquals("DMART", result.merchant)
    }

    @Test
    fun refundToCardCredited() {
        val result = parse(
            title = "Bank",
            text = "Refund of Rs.500.00 credited to card ending 4312 from AMAZON",
        )
        assertNotNull(result)
        result!!
        assertEquals(MoneyDirection.INCOME, result.type)
        assertAmount("500.00", result.amount)
        assertEquals("4312", result.accountHintDigits)
        assertEquals("AMAZON", result.merchant)
    }

    @Test
    fun failedPaymentRejected() {
        // Failed/declined alerts carry spend cues but no money moved — never capture.
        assertNull(
            parse(
                title = "Bank",
                text = "Payment of Rs.500.00 to SHOP FAILED. Transaction declined",
                pkg = "com.axis.bank",
            ),
        )
        assertNull(
            parse(
                title = "Bank",
                text = "Rs.750.00 spent attempt at STORE was unsuccessful",
                pkg = "com.axis.bank",
            ),
        )
    }

    @Test
    fun europeanGroupingWithCommaDecimal() {
        val result = parse(title = "Card alert", text = "€1.234,56 debited at CAFE")
        assertNotNull(result)
        assertAmount("1234.56", result!!.amount)
        assertEquals("EUR", result.currencyCode)
    }

    @Test
    fun commaDecimalWithoutGrouping() {
        val result = parse(title = "Card alert", text = "€12,50 debited at CAFE")
        assertNotNull(result)
        assertAmount("12.50", result!!.amount)
    }

    @Test
    fun spaceGroupedAmount() {
        val result = parse(title = "Bank", text = "Rs 1 234.00 debited to SHOP")
        assertNotNull(result)
        assertAmount("1234.00", result!!.amount)
    }

    @Test
    fun indianTwoDigitGrouping() {
        val result = parse(title = "Bank", text = "Rs 1,23,456.00 debited to SHOP")
        assertNotNull(result)
        assertAmount("123456.00", result!!.amount)
    }

    @Test
    fun amountTokenParsesBothDecimalConventions() {
        assertAmount("1234.56", MoneyNotificationParser.parseAmountToken("1.234,56")!!)
        assertAmount("1234.56", MoneyNotificationParser.parseAmountToken("1,234.56")!!)
        assertAmount("12.50", MoneyNotificationParser.parseAmountToken("12,50")!!)
        assertAmount("1234.00", MoneyNotificationParser.parseAmountToken("1 234.00")!!)
        assertAmount("123456.78", MoneyNotificationParser.parseAmountToken("1,23,456.78")!!)
        assertAmount("1234", MoneyNotificationParser.parseAmountToken("1,234")!!)
        assertAmount("1234567", MoneyNotificationParser.parseAmountToken("1.234.567")!!)
    }

    @Test
    fun amountTokenRejectsMalformedShapes() {
        assertNull(MoneyNotificationParser.parseAmountToken(""))
        assertNull(MoneyNotificationParser.parseAmountToken("abc"))
        assertNull(MoneyNotificationParser.parseAmountToken("1.2.3"))
        assertNull(MoneyNotificationParser.parseAmountToken("1,2345"))
    }
}
