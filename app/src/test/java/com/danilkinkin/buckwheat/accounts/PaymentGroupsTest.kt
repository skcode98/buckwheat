package com.danilkinkin.buckwheat.accounts

import com.danilkinkin.buckwheat.data.entities.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Date

class PaymentGroupsTest {
    @Test fun detailFilterDistinguishesAllUnspecifiedAndNamedCards() {
        val methods = listOf(null, "DEBIT:Blue", "DEBIT:Gold", "UPI", "RUPAY_UPI")
        assertEquals(methods, methods.filter { matchesPaymentRoute(null, it) })
        assertEquals(listOf<String?>(null), methods.filter { matchesPaymentRoute("", it) })
        for (key in methods.filterNotNull()) {
            assertEquals(listOf(key), methods.filter { matchesPaymentRoute(key, it) })
        }
    }

    @Test fun liteAndWalletHaveSeparateBalancesAndMethods() {
        val lite = Account("UPI Lite", AccountType.WALLET, defaultMethod = "LITE").apply { id = 1 }
        val wallet = Account("Paytm", AccountType.WALLET).apply { id = 2 }
        assertEquals(listOf("LITE"), lite.methodChoices())
        assertEquals(listOf("WALLET"), wallet.methodChoices())
        val groups = paymentGroups(listOf(lite, wallet), emptyList(), 1L, "INR")
        assertEquals(listOf("UPI Lite", "Paytm"), groups.map { it.name })
    }

    @Test fun methodsKeepLegacyRowsSeparateAndNeverDoubleCount() {
        val bank = Account("ICICI", AccountType.BANK, "INR", defaultMethod = "UPI").apply { id = 1 }
        val card = Account("Gold", AccountType.CARD, "INR", bankGroup = "icici").apply { id = 2 }
        val usd = Account("ICICI", AccountType.BANK, "USD").apply { id = 3 }
        fun spend(id: Long, method: String?) =
            Transaction(TransactionType.SPENT, 10.toBigDecimal(), Date(), accountId = id, paymentMethod = method)
        val rows = listOf(spend(1, "UPI"), spend(1, null), spend(2, "RUPAY_UPI"), spend(3, "UPI"),
            spend(1, "UPI").copy(type = TransactionType.TRANSFER))
        val groups = paymentGroups(listOf(bank, card, usd), rows, 1L, "")
        assertEquals(2, groups.size)
        val inr = groups.single { it.currency == "INR" }
        assertEquals(30.toBigDecimal(), inr.total)
        assertEquals(setOf(PaymentMethod.UPI, PaymentMethod.CREDIT, PaymentMethod.UNSPECIFIED),
            inr.lines.filter { it.amount.signum() > 0 }.map { it.method }.toSet())
        assertEquals(listOf("UPI", "DEBIT:Blue", "DEBIT:Gold", "DIRECT"),
            bank.copy(debitCards = "Blue, Gold,Blue").methodChoices())
        assertEquals(40.toBigDecimal(), groups.sumOf { it.total })
    }
}
