package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.util.DAY
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CategoryCapTrackerTest {

    private lateinit var context: Context
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var transactionDao: FakeTransactionDao
    private lateinit var tracker: CategoryCapTracker
    private val now = Date()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        runBlocking {
            context.budgetDataStore.edit { it.clear() }
            context.settingsDataStore.edit { it.clear() }
            context.budgetDataStore.edit {
                it[startPeriodDateStoreKey] = now.time - DAY
                it[finishPeriodDateStoreKey] = now.time + DAY
                it[currencyStoreKey] = "INR"
            }
        }
        settingsRepository = SettingsRepository(context)
        transactionDao = FakeTransactionDao()
        tracker = CategoryCapTracker(context, settingsRepository, transactionDao)
        runBlocking {
            settingsRepository.setCategoryCaps(mapOf("FOOD" to BigDecimal("100")))
        }
    }

    private fun spend(value: String): Transaction = Transaction(
        type = TransactionType.SPENT,
        value = BigDecimal(value),
        date = now,
        category = "FOOD",
    )

    @Test
    fun `cap level is persisted before the notification is posted`() = runTest {
        val transaction = spend("90")
        transactionDao.insertConfirmed(transaction)

        var persistedAtNotify: Map<String, Int>? = null
        var notifiedBucket = 0
        tracker.checkCategoryCapAlert(transaction) { _, bucket, _, _, _ ->
            notifiedBucket = bucket
            persistedAtNotify = settingsRepository.getCategoryCapNotified()
        }

        assertEquals(1, notifiedBucket)
        assertEquals(mapOf("FOOD" to 1), persistedAtNotify)
        assertEquals(mapOf("FOOD" to 1), settingsRepository.getCategoryCapNotified())
    }

    @Test
    fun `same crossing is not announced twice`() = runTest {
        val transaction = spend("90")
        transactionDao.insertConfirmed(transaction)

        tracker.checkCategoryCapAlert(transaction) { _, _, _, _, _ -> }

        var notifiedAgain = false
        tracker.checkCategoryCapAlert(transaction) { _, _, _, _, _ -> notifiedAgain = true }

        assertFalse(notifiedAgain)
    }

    @Test
    fun `reaching the cap upgrades the announced bucket`() = runTest {
        val first = spend("90")
        transactionDao.insertConfirmed(first)
        tracker.checkCategoryCapAlert(first) { _, _, _, _, _ -> }

        val second = spend("20")
        transactionDao.insertConfirmed(second)

        var persistedAtNotify: Map<String, Int>? = null
        var notifiedBucket = 0
        tracker.checkCategoryCapAlert(second) { _, bucket, _, _, _ ->
            notifiedBucket = bucket
            persistedAtNotify = settingsRepository.getCategoryCapNotified()
        }

        assertEquals(2, notifiedBucket)
        assertEquals(mapOf("FOOD" to 2), persistedAtNotify)
    }
}
