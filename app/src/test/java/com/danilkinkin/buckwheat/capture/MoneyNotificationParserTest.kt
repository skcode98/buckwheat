package com.danilkinkin.buckwheat.capture

import com.danilkinkin.buckwheat.data.entities.TransactionType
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
        assertEquals(TransactionType.SPENT, result.type)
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
        assertEquals(TransactionType.SPENT, result.type)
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
        assertEquals(TransactionType.INCOME, result.type)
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
        assertEquals(TransactionType.SPENT, result!!.type)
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
        assertEquals(TransactionType.SPENT, result.type)
    }

    @Test
    fun plainDecimalWithoutCurrencyAcceptedOnce() {
        val result = parse(
            title = "Wallet",
            text = "You paid 250.00 to the metro card",
        )
        assertNotNull(result)
        assertAmount("250.00", result!!.amount)
        assertEquals(TransactionType.SPENT, result.type)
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
    fun fullAccountNumberIsNotAHint() {
        val result = parse(
            title = "Bank",
            text = "Rs.100.00 debited from a/c 1234567890 at SHOP",
        )
        assertNotNull(result)
        assertNull(result!!.accountHintDigits)
    }
}
