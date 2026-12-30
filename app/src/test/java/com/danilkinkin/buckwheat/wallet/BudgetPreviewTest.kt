package com.danilkinkin.buckwheat.wallet

import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class BudgetPreviewTest {
    private val start = LocalDate.of(2026, 12, 1)
    private val finish = LocalDate.of(2026, 12, 31)

    private fun spend(amount: String, date: LocalDate, accountId: Long? = null) =
        Transaction(TransactionType.SPENT, BigDecimal(amount), date.toDate(), accountId = accountId)

    @Test
    fun subtractsOnlySpendsInSelectedPeriodAndAccountScope() {
        val transactions = listOf(
            spend("26747", start, 1),
            spend("100", start, 2),
            spend("50", start.minusDays(1), 1),
        )
        val preview = previewDailyBudget(
            BigDecimal("30000"), transactions, start, finish, 2, setOf(1), 1,
        )
        assertEquals(BigDecimal("1626"), preview)
    }

    @Test
    fun legacyAccountUsesDefaultAndOverspendingDoesNotGiveNegativeAllowance() {
        val preview = previewDailyBudget(
            BigDecimal("10"), listOf(spend("20", finish)), start, finish, 1, setOf(1), 1,
        )
        assertEquals(BigDecimal.ZERO, preview)
    }
}
