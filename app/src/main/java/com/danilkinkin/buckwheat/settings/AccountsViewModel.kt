package com.danilkinkin.buckwheat.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

    fun create(name: String, type: AccountType, currencyCode: String, initialBalance: BigDecimal, last4Digits: String = "") {
        viewModelScope.launch {
            spendsRepository.createAccount(name, type, currencyCode, initialBalance, last4Digits)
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

    // Recent transfers for audit/delete (transfers deliberately stay out of the
    // main History totals, so the Accounts sheet is where they are managed).
    val transfers = spendsRepository.getAllTransactions()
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
