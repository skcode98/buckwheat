package com.danilkinkin.buckwheat.wealth.networth

import com.danilkinkin.buckwheat.data.entities.AssetEntity
import com.danilkinkin.buckwheat.data.entities.AssetType
import com.danilkinkin.buckwheat.data.entities.AssetValuationEntity
import com.danilkinkin.buckwheat.data.entities.DebtDirection
import com.danilkinkin.buckwheat.data.entities.DebtEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

class NetWorthEngineTest {
    private fun d(y: Int, m: Int, day: Int): Date = Date.from(LocalDate.of(y, m, day).atStartOfDay(ZoneId.systemDefault()).toInstant())

    @Test
    fun `borrowed cash does not change net worth and physical asset adds gross`() {
        val asOf = LocalDate.of(2026, 1, 10)
        val debt = DebtEntity("Loan", DebtDirection.BORROWED, BigDecimal("1000"), openedAt = d(2026, 1, 1), id = 1)
        val snap = NetWorthEngine.snapshot(asOf, BigDecimal("1000"), emptyList(), emptyList(), listOf(DebtBalanceInput(debt)))
        assertEquals(BigDecimal("1000"), snap.gross)
        assertEquals(BigDecimal("1000"), snap.borrowedDebt)
        assertEquals(BigDecimal("0"), snap.netWorth)
    }

    @Test
    fun `asset value uses latest valuation at or before date and zero before acquisition`() {
        val asset = AssetEntity("Laptop", AssetType.ELECTRONICS, BigDecimal("800"), acquiredAt = d(2026, 1, 5), id = 1)
        val vals = listOf(
            AssetValuationEntity(1, d(2026, 1, 6), BigDecimal("750"), id = 1),
            AssetValuationEntity(1, d(2026, 1, 9), BigDecimal("700"), id = 2),
        )
        assertEquals(BigDecimal.ZERO, NetWorthEngine.assetValueAt(asset, vals, LocalDate.of(2026, 1, 4)))
        assertEquals(BigDecimal("800"), NetWorthEngine.assetValueAt(asset, vals, LocalDate.of(2026, 1, 5)))
        assertEquals(BigDecimal("750"), NetWorthEngine.assetValueAt(asset, vals, LocalDate.of(2026, 1, 7)))
        assertEquals(BigDecimal("700"), NetWorthEngine.assetValueAt(asset, vals, LocalDate.of(2026, 1, 10)))
    }

    @Test
    fun `lent receivable increases net worth and repayment clamps`() {
        val asOf = LocalDate.of(2026, 1, 10)
        val lent = DebtEntity("Friend", DebtDirection.LENT, BigDecimal("500"), openedAt = d(2026, 1, 1), id = 2)
        val snap = NetWorthEngine.snapshot(asOf, BigDecimal("200"), emptyList(), emptyList(), listOf(DebtBalanceInput(lent, linkedTransactionNet = BigDecimal("200"))))
        assertEquals(BigDecimal("300"), snap.lentReceivable)
        assertEquals(BigDecimal("500"), snap.netWorth) // 200 cash + 300 receivable
        val repaid = NetWorthEngine.lentRemaining(BigDecimal("500"), BigDecimal("600"))
        assertEquals(BigDecimal.ZERO, repaid)
    }

    @Test
    fun `physical asset linked to debt is not double subtracted`() {
        val asOf = LocalDate.of(2026, 2, 1)
        val debt = DebtEntity("Car loan", DebtDirection.BORROWED, BigDecimal("10000"), openedAt = d(2026, 1, 1), id = 1)
        val asset = AssetEntity("Car", AssetType.VEHICLE, BigDecimal("12000"), acquiredAt = d(2026, 1, 1), linkedDebtId = 1, id = 1)
        val snap = NetWorthEngine.snapshot(asOf, BigDecimal("0"), listOf(asset), emptyList(), listOf(DebtBalanceInput(debt)))
        assertEquals(BigDecimal("12000"), snap.physicalAssets)
        assertEquals(BigDecimal("10000"), snap.borrowedDebt)
        assertEquals(BigDecimal("2000"), snap.netWorth)
    }
}
