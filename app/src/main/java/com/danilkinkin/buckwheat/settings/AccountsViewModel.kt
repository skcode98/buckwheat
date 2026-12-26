package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.data.entities.archivedWithoutActiveCopies
import com.danilkinkin.buckwheat.data.entities.toTransaction
import kotlinx.coroutines.flow.combine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.di.SpendsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val spendsRepository: SpendsRepository,
) : ViewModel() {
    val accounts = spendsRepository.getAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allAccounts = spendsRepository.getAllAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val balances = spendsRepository.getAccountBalances()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val balanceSnapshots = spendsRepository.getBalanceSnapshots()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Display currency, used to group net worth (foreign accounts are listed, not converted).
    val currency = spendsRepository.getCurrency()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ExtendCurrency.none())

    fun saveBalanceSnapshot(accountId: Long, balance: BigDecimal, date: java.util.Date, note: String) {
        viewModelScope.launch {
            spendsRepository.saveBalanceSnapshot(accountId, balance, date, note)
        }
    }

    fun deleteBalanceSnapshot(id: Long) {
        viewModelScope.launch {
            spendsRepository.deleteBalanceSnapshot(id)
        }
    }

    fun create(name: String, type: AccountType, currencyCode: String, initialBalance: BigDecimal, last4Digits: String = "", creditLimit: BigDecimal = BigDecimal.ZERO, icon: String = "", color: Int = -1,
        bankGroup: String = "", defaultMethod: String = "", debitCards: String = "",
    ) {
        viewModelScope.launch {
            spendsRepository.createAccount(name, type, currencyCode, initialBalance, last4Digits, creditLimit, icon, color,
                bankGroup, defaultMethod, debitCards)
        }
    }

    fun transfer(fromAccountId: Long, toAccountId: Long, amount: BigDecimal) {
        viewModelScope.launch {
            spendsRepository.transfer(fromAccountId, toAccountId, amount)
        }
    }

    fun update(account: Account) {
        viewModelScope.launch {
            spendsRepository.updateAccount(account)
        }
    }

    fun archive(account: Account) {
        viewModelScope.launch {
            spendsRepository.archiveAccount(account.id)
        }
    }

    fun setDefault(accountId: Long) {
        viewModelScope.launch {
            spendsRepository.setDefaultAccount(accountId)
        }
    }

    fun unarchive(account: Account) {
        viewModelScope.launch {
            spendsRepository.unarchiveAccount(account.id)
        }
    }

    // All current rows, shared by the transfers audit list and the account detail sheet.
    val allTransactions = spendsRepository.getAllTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Uids overlap between tables. Keep origin alongside each row for method-only edits.
    class PaymentRow(val transaction: com.danilkinkin.buckwheat.data.entities.Transaction, val archived: Boolean)

    val paymentRows = combine(allTransactions, spendsRepository.getAllArchivedTransactions()) { active, archive ->
        val past = archivedWithoutActiveCopies(active, archive.map { it.toTransaction() })
        active.map { PaymentRow(it, false) } + past.map { PaymentRow(it, true) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val paymentHistory = paymentRows.map { rows -> rows.map { it.transaction } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun assignMethod(row: PaymentRow, method: String?) {
        viewModelScope.launch {
            spendsRepository.setPaymentMethod(row.transaction.uid, row.archived, method)
        }
    }

    // Recent transfers for audit/delete (transfers deliberately stay out of the
    // main History totals, so the Accounts sheet is where they are managed).
    val transfers = allTransactions
        .map { txs ->
            txs.filter { it.type == TransactionType.TRANSFER }
                .sortedByDescending { it.date }
                .take(10)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun deleteTransfer(uid: Int) {
        viewModelScope.launch {
            spendsRepository.deleteTransfer(uid)
        }
    }
}
