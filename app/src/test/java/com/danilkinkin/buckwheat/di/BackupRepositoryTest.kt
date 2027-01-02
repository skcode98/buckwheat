package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.backup.BACKUP_CHECKSUM_KEY
import com.danilkinkin.buckwheat.backup.BACKUP_SCHEMA_VERSION_KEY
import com.danilkinkin.buckwheat.backup.BackupParseResult
import com.danilkinkin.buckwheat.backup.RestoreResult
import com.danilkinkin.buckwheat.billbreakdown.data.BillDetail
import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.billbreakdown.data.BillVerificationStatus
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.budget.BudgetAlertTracker
import com.danilkinkin.buckwheat.data.categories.CategoryAssigner
import com.danilkinkin.buckwheat.data.categories.CategoryAssignmentScheduler
import com.danilkinkin.buckwheat.data.appLockEnabledStoreKey
import com.danilkinkin.buckwheat.data.appLockPinHashStoreKey
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.SavedCategory
import com.danilkinkin.buckwheat.data.entities.SavedTag
import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupRepositoryTest {

    lateinit var backupRepository: BackupRepository
    lateinit var database: DatabaseModule
    lateinit var transactionDao: FakeTransactionDao
    lateinit var savedTagDao: FakeSavedTagDao
    lateinit var savedCategoryDao: FakeSavedCategoryDao
    lateinit var budgetPeriodDao: FakeBudgetPeriodDao
    lateinit var recurringDao: FakeRecurringDao
    lateinit var savingsGoalDao: FakeSavingsGoalDao

    @Before
    fun init() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        transactionDao = FakeTransactionDao()
        savedTagDao = FakeSavedTagDao()
        savedCategoryDao = FakeSavedCategoryDao()
        budgetPeriodDao = FakeBudgetPeriodDao()
        recurringDao = FakeRecurringDao()
        savingsGoalDao = FakeSavingsGoalDao()
        database = Room.inMemoryDatabaseBuilder(context, DatabaseModule::class.java)
            .allowMainThreadQueries()
            .build()
        val currentDateUseCase = FakeGetCurrentDateUseCase()
        val categoryAssigner = CategoryAssigner(context, transactionDao, budgetPeriodDao, database)
        val spendsRepository = SpendsRepository(
            context = context,
            transactionDao,
            FakeSavedTagDao(),
            FakeSavedCategoryDao(),
            budgetPeriodDao,
            currentDateUseCase,
            CategoryAssignmentScheduler(categoryAssigner),
            categoryAssigner,
            CategoryCapTracker(context, SettingsRepository(context), transactionDao),
            BudgetCalculator(context, currentDateUseCase),
            FakeAccountDao(),
            database,
            database.billDetailDao(),
            BudgetAlertTracker(context, SettingsRepository(context)),
        )
        backupRepository = BackupRepository(
            context = context,
            database = database,
            transactionDao = transactionDao,
            savedTagDao = savedTagDao,
            savedCategoryDao = savedCategoryDao,
            budgetPeriodDao = budgetPeriodDao,
            recurringDao = recurringDao,
            savingsGoalDao = savingsGoalDao,
            accountDao = FakeAccountDao(),
            billDetailDao = database.billDetailDao(),
            billItemDao = database.billItemDao(),
            merchantRuleDao = database.merchantRuleDao(),
            categoryKeywordRuleDao = database.categoryKeywordRuleDao(),
            debtDao = database.debtDao(),
            assetDao = database.assetDao(),
            savedTransactionFilterDao = database.savedTransactionFilterDao(),
            spendsRepository = spendsRepository,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun exportThenRestorePreservesAllData() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = Date(1_700_000_000_000L)

        val spend = Transaction(
            type = TransactionType.SPENT,
            value = BigDecimal("150.50"),
            date = Date(now.time + 1000),
            comment = "lunch",
            category = "FOOD",
        ).also { it.uid = 7 }
        transactionDao.insert(spend)

        val period = BudgetPeriod(
            budget = BigDecimal("1000.00"),
            startDate = now,
            finishDate = Date(now.time + 86_400_000L),
            actualFinishDate = null,
            currencyCode = "INR",
            totalSpent = BigDecimal("150.50"),
            isImported = false,
        ).also { it.id = 3 }
        budgetPeriodDao.insert(period)
        budgetPeriodDao.insertArchivedTransactions(
            listOf(
                ArchivedTransaction(
                    periodId = 3,
                    type = TransactionType.SPENT,
                    value = BigDecimal("20.00"),
                    date = now,
                    comment = "coffee",
                ).also { it.uid = 9 }
            )
        )

        savedTagDao.insert(SavedTag(name = "work").also { it.id = 1 })
        savedCategoryDao.insert(SavedCategory(name = "coffee").also { it.id = 2 })
        recurringDao.insert(RecurringTemplate(BigDecimal("99.00"), "Netflix", 5, true, 4))
        savingsGoalDao.insert(
            SavingsGoal("vacation", BigDecimal("50000.00"), BigDecimal.ZERO, null, now, false, 11)
        )

        context.budgetDataStore.edit { it[budgetStoreKey] = "500.00" }
        context.settingsDataStore.edit { it[debugStoreKey] = true }

        val json = backupRepository.exportBackup()
        assertTrue(json.contains("FOOD"))
        assertTrue(json.contains("coffee"))

        transactionDao.deleteAll()
        budgetPeriodDao.deleteAll()
        savedTagDao.deleteAll()
        savedCategoryDao.deleteAll()
        recurringDao.deleteAll()
        savingsGoalDao.deleteAll()
        context.budgetDataStore.edit { it.clear() }
        context.settingsDataStore.edit { it.clear() }

        val restored = backupRepository.restoreBackup(json)
        assertTrue(restored is RestoreResult.Success)

        val restoredTransactions = transactionDao.spends
        assertEquals(1, restoredTransactions.size)
        assertEquals("FOOD", restoredTransactions[0].category)
        assertEquals(7, restoredTransactions[0].uid)

        val restoredPeriods = budgetPeriodDao.getAllNow()
        assertEquals(1, restoredPeriods.size)
        assertEquals(3, restoredPeriods[0].id)

        val restoredArchived = budgetPeriodDao.getAllArchivedNow()
        assertEquals(1, restoredArchived.size)
        assertEquals(3, restoredArchived[0].periodId)
        assertEquals(9, restoredArchived[0].uid)

        assertEquals(1, savedTagDao.getAllNow().size)
        assertEquals(1, savedCategoryDao.getAllNow().size)
        assertEquals(1, recurringDao.getAllNow().size)
        assertEquals(1, savingsGoalDao.getAllNow().size)

        assertEquals("500.00", context.budgetDataStore.data.first()[budgetStoreKey])
        assertEquals(true, context.settingsDataStore.data.first()[debugStoreKey])
    }

    @Test
    fun replaceRestoreKeepsLocalAppLockConfiguration() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pinHash = "local-pin-hash"
        context.settingsDataStore.edit {
            it[appLockEnabledStoreKey] = true
            it[appLockPinHashStoreKey] = pinHash
        }

        val json = backupRepository.exportBackup()
        // The exported file never contains app-lock keys; restoring it in REPLACE mode
        // must not disable the lock that protects this device.
        val restored = backupRepository.restoreBackup(json)
        assertTrue(restored is RestoreResult.Success)

        val prefs = context.settingsDataStore.data.first()
        assertEquals(true, prefs[appLockEnabledStoreKey])
        assertEquals(pinHash, prefs[appLockPinHashStoreKey])
    }

    @Test
    fun restoreRejectsNewerSchemaAndKeepsData() = runTest {
        transactionDao.insert(
            Transaction(
                type = TransactionType.SPENT,
                value = BigDecimal("1.00"),
                date = Date(0),
                comment = "keep",
            ).also { it.uid = 1 }
        )
        val root = org.json.JSONObject(backupRepository.exportBackup())
        root.put(BACKUP_SCHEMA_VERSION_KEY, DB_VERSION + 1)
        root.remove(BACKUP_CHECKSUM_KEY)

        assertTrue(backupRepository.restoreBackup(root.toString()) is RestoreResult.Failure)
        assertEquals(1, transactionDao.spends.size)
    }

    @Test
    fun restoreRejectsInvalidJson() = runTest {
        assertTrue(backupRepository.restoreBackup("garbage") is RestoreResult.Failure)
        assertTrue(backupRepository.restoreBackup("") is RestoreResult.Failure)
        assertTrue(
            backupRepository.restoreBackup("{\"app\":\"other\",\"version\":1}")
                is RestoreResult.Failure
        )
    }

    @Test
    fun exportProducesParseableJson() = runTest {
        val json = backupRepository.exportBackup()
        val parsed = backupRepository.previewBackup(json) as BackupParseResult.Success

        assertTrue(parsed.data.transactions.isEmpty())
        assertTrue(parsed.data.budgetPeriods.isEmpty())
    }

    @Test
    fun exportOmitsSensitiveVoiceAiApiKey() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.settingsDataStore.edit {
            it[voiceAiApiKeyStoreKey] = "sk-secret-123"
            it[geminiApiKeyStoreKey] = "legacy-receipt-key"
        }

        val json = backupRepository.exportBackup()

        assertFalse(json.contains("sk-secret-123"))
        assertFalse(json.contains("voiceAiApiKey"))
        assertFalse(json.contains("legacy-receipt-key"))
        assertFalse(json.contains("geminiApiKey"))
        assertTrue(backupRepository.restoreBackup(json) is RestoreResult.Success)
        val settings = context.settingsDataStore.data.first()
        assertEquals("legacy-receipt-key", settings[geminiApiKeyStoreKey])
        assertEquals("sk-secret-123", settings[voiceAiApiKeyStoreKey])
    }

    @Test
    fun exportThenRestorePreservesBillDetailsAndItems() = runTest {
        val now = Date(1_700_000_000_000L)
        transactionDao.insert(
            Transaction(
                type = TransactionType.SPENT,
                value = BigDecimal("103.00"),
                date = now,
                comment = "groceries",
            ).also { it.uid = 7 }
        )

        val detailId = database.billDetailDao().insert(
            BillDetail(
                parentTransactionId = 7,
                merchantName = "DMART",
                billDate = now,
                receiptImagePath = "bills/receipt.jpg",
                verificationStatus = BillVerificationStatus.VERIFIED.name,
                subtotal = BigDecimal("100.00"),
                taxTotal = BigDecimal("5.00"),
                discountTotal = BigDecimal("2.00"),
                extractedTotal = BigDecimal("103.00"),
            )
        )
        database.billItemDao().insert(
            BillItem(
                billDetailId = detailId,
                itemName = "Milk",
                category = "FOOD",
                quantity = BigDecimal("2"),
                unitPrice = BigDecimal("10.00"),
                lineTotal = BigDecimal("20.00"),
                position = 0,
            )
        )

        val json = backupRepository.exportBackup()
        assertTrue(json.contains("DMART"))
        assertTrue(json.contains("Milk"))

        transactionDao.deleteAll()
        database.billItemDao().deleteAll()
        database.billDetailDao().deleteAll()

        assertTrue(backupRepository.restoreBackup(json) is RestoreResult.Success)

        val restoredDetails = database.billDetailDao().getAll()
        assertEquals(1, restoredDetails.size)
        assertEquals(7, restoredDetails[0].parentTransactionId)
        assertEquals("DMART", restoredDetails[0].merchantName)
        assertEquals(BillVerificationStatus.VERIFIED.name, restoredDetails[0].verificationStatus)
        assertEquals(0, BigDecimal("5.00").compareTo(restoredDetails[0].taxTotal))

        val restoredItems = database.billItemDao().getAll()
        assertEquals(1, restoredItems.size)
        assertEquals("Milk", restoredItems[0].itemName)
        assertEquals(restoredDetails[0].id, restoredItems[0].billDetailId)
        assertEquals(0, BigDecimal("20.00").compareTo(restoredItems[0].lineTotal))
    }

    @Test
    fun restoreRejectsBillWithMissingParentAndKeepsExistingData() = runTest {
        // A bill whose parent expense is not part of the backup must abort the whole
        // restore before anything is wiped.
        database.billDetailDao().insert(
            BillDetail(parentTransactionId = 99, billDate = Date())
        )
        val json = backupRepository.exportBackup()

        assertTrue(backupRepository.restoreBackup(json) is RestoreResult.Failure)
        assertEquals(1, database.billDetailDao().getAll().size)
    }
}
