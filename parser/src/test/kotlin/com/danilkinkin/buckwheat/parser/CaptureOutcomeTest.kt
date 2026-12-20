package com.danilkinkin.buckwheat.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class CaptureOutcomeTest {

    private val t0 = 1_700_000_000_000L

    private fun classify(
        title: String,
        text: String,
        pkg: String = "com.axis.bank",
        knownSource: Boolean = false,
        enforceKnownSource: Boolean = false,
    ): CaptureOutcome = MoneyNotificationParser.classify(
        packageName = pkg,
        title = title,
        text = text,
        detectedAtEpochMillis = t0,
        knownSource = knownSource,
        enforceKnownSource = enforceKnownSource,
    )

    @Test
    fun eachRejectionReasonMapsFromARepresentativeNotification() {
        val cases = mapOf(
            RejectionReason.OTP_OR_SECRET to
                classify("OTP", "Your OTP is 123456. Never share it. Rs.100 debited"),
            RejectionReason.FAILED to
                classify("Bank", "Payment of Rs.500.00 to SHOP FAILED. Transaction declined"),
            RejectionReason.REQUEST to
                classify("UPI", "Collect request received for Rs.800.00 from RAHUL SHARMA. Approve in UPI app"),
            RejectionReason.FUTURE to
                classify("Bank", "Rs.500.00 will be debited on 05 Jan towards NETFLIX"),
            RejectionReason.STATEMENT to
                classify("Bank", "Your statement generated. Total amount due Rs.5,000.00"),
            RejectionReason.PROMO to
                classify("Offers", "Congratulations! Win cashback up to Rs.500.00. Apply now"),
            RejectionReason.MANDATE to
                classify("Bank", "Mandate registered for Rs.999.00. Auto-debit towards NETFLIX"),
            RejectionReason.BALANCE_ONLY to
                classify("Bank", "Your available balance is Rs.10,000.00. Thank you for banking with us."),
            RejectionReason.NO_AMOUNT to
                classify("Bank", "Rs. debited from your account"),
            RejectionReason.NO_DIRECTION to
                classify("Bank", "Rs.500.00 at DMART"),
            RejectionReason.UNKNOWN_SOURCE to
                classify(
                    title = "Bank",
                    text = "Rs.500.00 debited at SHOP",
                    pkg = "com.example.mystery",
                    enforceKnownSource = true,
                ),
        )

        // Table must stay exhaustive: every reason has a representative.
        assertEquals(RejectionReason.entries.toSet(), cases.keys)
        for ((expected, outcome) in cases) {
            assertEquals("reason for $expected", CaptureOutcome.Rejected(expected), outcome)
        }
    }

    @Test
    fun sensitiveVariantsAllMapToOtpOrSecret() {
        val texts = listOf(
            "Rs.500.00 debited. CVV 123 for card ending 4312",
            "Rs.500.00 spent on card 4111 1111 1111 1111 at STORE",
            "Rs.500.00 debited. Your password was changed",
            "Rs.500.00 withdrawn. ATM PIN attempts exceeded",
        )
        for (text in texts) {
            assertEquals(text, CaptureOutcome.Rejected(RejectionReason.OTP_OR_SECRET), classify("Bank", text))
        }
    }

    @Test
    fun balanceAmountAfterCreditCueIsBalanceOnly() {
        // Direction cue exists, but every marked amount binds to a balance cue.
        assertEquals(
            CaptureOutcome.Rejected(RejectionReason.BALANCE_ONLY),
            classify("Bank", "Avl Bal Rs.10,000.00. Interest credited tomorrow at noon"),
        )
    }

    @Test
    fun acceptedNotificationIsParsed() {
        val outcome = classify(
            "Axis Bank",
            "Rs. 1,234.00 debited from a/c xx1234 at AMAZON on 05 Jan.Available balance Rs.10,000.00",
        )
        assertTrue("expected Parsed but was $outcome", outcome is CaptureOutcome.Parsed)
        val capture = (outcome as CaptureOutcome.Parsed).capture
        assertEquals(MoneyDirection.SPENT, capture.type)
        assertEquals(0, BigDecimal("1234.00").compareTo(capture.amount))
        assertEquals("AMAZON", capture.merchant)
        assertEquals("1234", capture.accountHintDigits)
    }

    @Test
    fun unknownSourceOnlyRejectsWhenEnforced() {
        assertTrue(
            classify("Bank", "Rs.500.00 debited at SHOP", pkg = "com.example.mystery") is
                CaptureOutcome.Parsed,
        )
        assertEquals(
            CaptureOutcome.Rejected(RejectionReason.UNKNOWN_SOURCE),
            classify(
                "Bank",
                "Rs.500.00 debited at SHOP",
                pkg = "com.example.mystery",
                enforceKnownSource = true,
            ),
        )
    }

    @Test
    fun parseWrapperKeepsLegacyContract() {
        assertNotNull(
            MoneyNotificationParser.parse(
                "com.axis.bank",
                "Axis Bank",
                "Rs.100.00 debited at SHOP",
                t0,
            ),
        )
        assertNull(
            MoneyNotificationParser.parse(
                "com.axis.bank",
                "OTP",
                "Your OTP is 123456. Never share it",
                t0,
            ),
        )
    }
}
