package com.danilkinkin.buckwheat.di

import android.content.Context
import android.util.Log
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.budget.budgetAccountIdsStoreKey
import com.danilkinkin.buckwheat.data.budget.budgetAccountIdsStoreKey
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.categories.categoryCapBucket
import com.danilkinkin.buckwheat.data.categories.categoryKey
import com.danilkinkin.buckwheat.data.categories.highestNewlyReachedCapBucket
import com.danilkinkin.buckwheat.notifications.CategoryCapNotifier
import com.danilkinkin.buckwheat.settingsDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CategoryCapTracker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val transactionDao: TransactionDao,
) {
    private val notificationMutex = Mutex()

    suspend fun checkCategoryCapAlert(
        newTransaction: Transaction,
        notify: suspend (CategoryKey, Int, BigDecimal, BigDecimal, ExtendCurrency) -> Unit =
            { key, bucket, progress, cap, currency ->
                CategoryCapNotifier.notify(context, key, bucket, progress, cap, currency)
            },
    ) {
        notificationMutex.withLock {
            if (newTransaction.type != TransactionType.SPENT) return
            val prefs = context.budgetDataStore.data.first()
            val start = prefs[startPeriodDateStoreKey]?.let { Date(it) } ?: return
            val finish = prefs[finishPeriodDateStoreKey]?.let { Date(it) } ?: return
            if (newTransaction.date.before(start) || newTransaction.date.after(finish)) return

            val key = categoryKey(newTransaction)
            val categoryName = categoryNameOf(key)
            // Read caps and notified atomically within mutex to prevent race conditions
            val caps = settingsRepository.getCategoryCaps().first()
            val cap = caps[categoryName] ?: return
            val total = periodCategoryTotal(start, finish, key)

            val newBucket = categoryCapBucket(total, cap)
            val notified = settingsRepository.getCategoryCapNotified()
            val newlyReached = highestNewlyReachedCapBucket(notified[categoryName] ?: 0, newBucket)
            if (newlyReached == 0) return

            val currency = prefs[currencyStoreKey]?.let { ExtendCurrency.getInstance(it) }
                ?: ExtendCurrency.none()
            // Record first, notify second: a crash between the two must never re-post the
            // same crossing on the next check.
            settingsRepository.setCategoryCapNotified(notified + (categoryName to newlyReached))
            notify(key, newlyReached, total, cap, currency)
        }
    }

    suspend fun resyncCategoryCapNotified(removed: Transaction) {
        notificationMutex.withLock {
            if (removed.type != TransactionType.SPENT) return@withLock
            val prefs = context.budgetDataStore.data.first()
            val start = prefs[startPeriodDateStoreKey]?.let { Date(it) } ?: return@withLock
            val finish = prefs[finishPeriodDateStoreKey]?.let { Date(it) } ?: return@withLock
            if (removed.date.before(start) || removed.date.after(finish)) return@withLock

            val key = categoryKey(removed)
            val categoryName = categoryNameOf(key)
            // Read caps and notified atomically within mutex to prevent race conditions
            val caps = settingsRepository.getCategoryCaps().first()
            val cap = caps[categoryName] ?: return@withLock
            val total = periodCategoryTotal(start, finish, key)
            val currentBucket = categoryCapBucket(total, cap)
            val notified = settingsRepository.getCategoryCapNotified()
            val storedBucket = notified[categoryName] ?: 0
            if (currentBucket >= storedBucket) return@withLock

            val updated = notified.toMutableMap()
            if (currentBucket == 0) {
                updated.remove(categoryName)
            } else {
                updated[categoryName] = currentBucket
            }
            settingsRepository.setCategoryCapNotified(updated)
        }
    }

    suspend fun clearCategoryCapNotifiedNow() {
        settingsRepository.clearCategoryCapNotified()
    }

    suspend fun getPeriodCategorySpends(): Map<String, BigDecimal> {
        val prefs = context.budgetDataStore.data.first()
        val start = prefs[startPeriodDateStoreKey]?.let { Date(it) } ?: return emptyMap()
        val finish = prefs[finishPeriodDateStoreKey]?.let { Date(it) } ?: return emptyMap()
        val scope = parseAccountIds(prefs[budgetAccountIdsStoreKey])

        return transactionDao.getAllNow(TransactionType.SPENT, start.time, finish.time)
            .filter { isAccountInBudgetScope(it.accountId, scope) }
            .groupBy { categoryNameOf(categoryKey(it)) }
            .mapValues { (_, txs) -> txs.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value } }
    }

    // Cap progress must only count accounts the budget covers - same rule as the
    // budget counters - or spends from other accounts inflate the category battery.
    private suspend fun periodCategoryTotal(start: Date, finish: Date, key: CategoryKey): BigDecimal {
        val scope = parseAccountIds(
            context.budgetDataStore.data.first()[budgetAccountIdsStoreKey]
        )
        return transactionDao.getAllNow(TransactionType.SPENT, start.time, finish.time)
            .filter { isAccountInBudgetScope(it.accountId, scope) && categoryKey(it) == key }
            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
    }

    private fun categoryNameOf(key: CategoryKey): String = when (key) {
        is CategoryKey.BuiltIn -> key.category.name
        is CategoryKey.Custom -> key.name
    }
}