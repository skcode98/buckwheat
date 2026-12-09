package com.danilkinkin.buckwheat.di

import com.danilkinkin.buckwheat.data.dao.AccountDao
import com.danilkinkin.buckwheat.data.entities.Account
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeAccountDao : AccountDao {
    private val accounts = MutableStateFlow<List<Account>>(emptyList())
    private var nextId = 1L

    override fun getAll(): Flow<List<Account>> =
        accounts.map { list -> list.filter { !it.archived } }

    override fun getAllIncludingArchived(): Flow<List<Account>> = accounts

    override suspend fun getAllNow(): List<Account> = accounts.value

    override suspend fun getById(id: Long): Account? =
        accounts.value.firstOrNull { it.id == id }

    override suspend fun insert(account: Account): Long {
        if (account.id == 0L) {
            account.id = nextId++
        } else if (account.id >= nextId) {
            nextId = account.id + 1
        }
        accounts.value = accounts.value + account
        return account.id
    }

    override suspend fun insertAll(accounts: List<Account>) {
        accounts.forEach { insert(it) }
    }

    override suspend fun update(account: Account) {
        accounts.value = accounts.value.map {
            if (it.id == account.id) account else it
        }
    }

    override suspend fun archiveById(id: Long) {
        accounts.value = accounts.value.map {
            if (it.id == id) it.copy(archived = true).also { updated -> updated.id = it.id } else it
        }
    }

    override suspend fun unarchiveById(id: Long) {
        accounts.value = accounts.value.map {
            if (it.id == id) it.copy(archived = false).also { updated -> updated.id = it.id } else it
        }
    }

    override suspend fun clearDefaults() {
        accounts.value = accounts.value.map {
            if (it.isDefault) it.copy(isDefault = false).also { updated -> updated.id = it.id } else it
        }
    }

    override suspend fun setDefaultById(id: Long) {
        accounts.value = accounts.value.map {
            if (it.id == id && !it.archived) {
                it.copy(isDefault = true).also { updated -> updated.id = it.id }
            } else {
                it
            }
        }
    }

    override suspend fun deleteAll() {
        accounts.value = emptyList()
    }
}
