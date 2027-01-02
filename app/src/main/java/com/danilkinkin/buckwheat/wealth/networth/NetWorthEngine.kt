package com.danilkinkin.buckwheat.wealth.networth

import com.danilkinkin.buckwheat.data.entities.AssetEntity
import com.danilkinkin.buckwheat.data.entities.AssetValuationEntity
import com.danilkinkin.buckwheat.data.entities.DebtDirection
import com.danilkinkin.buckwheat.data.entities.DebtEntity
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

data class DebtBalanceInput(
    val debt: DebtEntity,
    /** Net posted linked transaction effect in debt currency units (positive increases borrowed exposure / reduces lent exposure per formula use). */
    val linkedTransactionNet: BigDecimal = BigDecimal.ZERO,
)

data class NetWorthSnapshot(
    val asOf: LocalDate,
    val accountCash: BigDecimal,
    val physicalAssets: BigDecimal,
    val gross: BigDecimal,
    val borrowedDebt: BigDecimal,
    val lentReceivable: BigDecimal,
    val netDebts: BigDecimal,
    val netWorth: BigDecimal,
)

/**
 * Pure net-worth engine. No Room/Android.
 *
 * Formulas (plan P2 / Monekin concept parity):
 * - Asset value at t = 0 before acquisition; latest valuation <= t else initial value.
 * - Borrowed remaining = max(initial + linked tx balance, 0).
 * - Lent remaining = max(initial - linked tx balance, 0).
 * - NetWorth(t) = (accountCash + physicalAssets) - (borrowedRemaining - lentRemaining).
 * - Linked debt is NOT subtracted globally from physical assets; display-only net asset value handled by UI.
 */
object NetWorthEngine {
    fun assetValueAt(asset: AssetEntity, valuations: List<AssetValuationEntity>, asOf: LocalDate): BigDecimal {
        val acquired = asset.acquiredAt.toLocalDateCompat()
        if (asOf.isBefore(acquired) || asset.archived) return BigDecimal.ZERO
        val latest = valuations
            .asSequence()
            .filter { it.assetId == asset.id }
            .map { it.date.toLocalDateCompat() to it.value }
            .filter { (date, _) -> !date.isAfter(asOf) }
            .maxByOrNull { it.first }
        return latest?.second ?: asset.initialValue
    }

    fun borrowedRemaining(initial: BigDecimal, linkedTransactionNet: BigDecimal): BigDecimal =
        (initial + linkedTransactionNet).max(BigDecimal.ZERO)

    fun lentRemaining(initial: BigDecimal, linkedTransactionNet: BigDecimal): BigDecimal =
        (initial - linkedTransactionNet).max(BigDecimal.ZERO)

    fun snapshot(
        asOf: LocalDate,
        accountCash: BigDecimal,
        assets: List<AssetEntity>,
        valuations: List<AssetValuationEntity>,
        debts: List<DebtBalanceInput>,
    ): NetWorthSnapshot {
        val physicalAssets = assets.fold(BigDecimal.ZERO) { acc, asset -> acc + assetValueAt(asset, valuations, asOf) }
        val gross = accountCash + physicalAssets
        var borrowed = BigDecimal.ZERO
        var lent = BigDecimal.ZERO
        debts.forEach { input ->
            val isOpenAtDate = !input.debt.openedAt.toLocalDateCompat().isAfter(asOf) &&
                (input.debt.closedAt?.toLocalDateCompat()?.let { !asOf.isAfter(it) } ?: true)
            if (!isOpenAtDate) return@forEach
            when (input.debt.direction) {
                DebtDirection.BORROWED -> borrowed += borrowedRemaining(input.debt.initialAmount, input.linkedTransactionNet)
                DebtDirection.LENT -> lent += lentRemaining(input.debt.initialAmount, input.linkedTransactionNet)
            }
        }
        val netDebts = borrowed - lent
        return NetWorthSnapshot(
            asOf = asOf,
            accountCash = accountCash,
            physicalAssets = physicalAssets,
            gross = gross,
            borrowedDebt = borrowed,
            lentReceivable = lent,
            netDebts = netDebts,
            netWorth = gross - netDebts,
        )
    }

    private fun Date.toLocalDateCompat(): LocalDate = toInstant().atZone(ZoneId.systemDefault()).toLocalDate()
}
