package com.danilkinkin.buckwheat.wealth.networth

import com.danilkinkin.buckwheat.accounts.AccountBalances
import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.dao.AssetDao
import com.danilkinkin.buckwheat.data.dao.DebtDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.countsForStats
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetWorthRepository @Inject constructor(
    private val accountDao: AccountDao,
    private val transactionDao: TransactionDao,
    private val debtDao: DebtDao,
    private val assetDao: AssetDao,
) {
    suspend fun snapshot(asOf: LocalDate = LocalDate.now()): NetWorthSnapshot {
        val accounts = accountDao.getAllNow().filter { !it.archived }
        val countedTxs = transactionDao.getAllNow() // excludes deleted + pending/voided
        val balances = AccountBalances.calculate(accounts = accounts, transactions = countedTxs)
        val accountCash = balances.values.fold(BigDecimal.ZERO) { acc, v -> acc + v }
        val debts = debtDao.getAllNow().map { debt ->
            val linkedNet = countedTxs
                .asSequence()
                .filter { it.debtId == debt.id }
                .filter { it.type == TransactionType.INCOME || it.type == TransactionType.SPENT }
                .fold(BigDecimal.ZERO) { acc, tx ->
                    when (tx.type) {
                        TransactionType.INCOME -> acc + tx.value
                        TransactionType.SPENT -> acc - tx.value
                        else -> acc
                    }
                }
            DebtBalanceInput(
                debt = debt,
                linkedTransactionNet = linkedNet,
            )
        }
        val assets = assetDao.getAllNow()
        val valuations = assetDao.getValuationsNow()
        return NetWorthEngine.snapshot(
            asOf = asOf,
            accountCash = accountCash,
            assets = assets,
            valuations = valuations,
            debts = debts,
        )
    }
}
