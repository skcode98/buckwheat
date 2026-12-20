package com.danilkinkin.buckwheat.backup

import com.danilkinkin.buckwheat.billbreakdown.data.BillDetail
import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.SavedCategory
import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class BackupMergeTest {

    private fun account(id: Long, name: String = "Cash", type: AccountType = AccountType.CASH) =
        Account(name = name, type = type).also { it.id = id }

    private fun period(id: Int, start: Long, finish: Long) = BudgetPeriod(
        budget = BigDecimal.TEN,
        startDate = Date(start),
        finishDate = Date(finish),
        actualFinishDate = null,
        currencyCode = "INR",
        totalSpent = BigDecimal.ZERO,
    ).also { it.id = id }

    private fun transaction(
        uid: Int,
        value: String = "10.00",
        date: Long = 0,
        comment: String = "x",
        categorySource: CategorySource? = null,
    ) = Transaction(
        type = TransactionType.SPENT,
        value = BigDecimal(value),
        date = Date(date),
        comment = comment,
        categorySource = categorySource,
    ).also { it.uid = uid }

    private fun archived(uid: Int, periodId: Int, comment: String = "a") = ArchivedTransaction(
        periodId = periodId,
        type = TransactionType.SPENT,
        value = BigDecimal.ONE,
        date = Date(0),
        comment = comment,
    ).also { it.uid = uid }

    private fun emptyBackup() = BackupData(
        version = 1,
        exportedAt = 0,
        transactions = emptyList(),
        budgetPeriods = emptyList(),
        archivedTransactions = emptyList(),
        savedTags = emptyList(),
        savedCategories = emptyList(),
        recurringTemplates = emptyList(),
        savingsGoals = emptyList(),
        budgetPreferences = emptyMap(),
        settingsPreferences = emptyMap(),
    )

    @Test
    fun accountMatchingExistingNaturalKeyIsNotInserted() {
        val plan = buildMergePlan(
            backup = emptyBackup().copy(accounts = listOf(account(1, "Cash"))),
            existing = ExistingBackupRows(accounts = listOf(account(5, "Cash"))),
        )

        assertTrue(plan.accounts.isEmpty())
        assertEquals(mapOf(1L to 5L), plan.idMaps.accounts)
        assertEquals(1, plan.skipped[BackupTable.ACCOUNTS])
    }

    @Test
    fun newAccountGetsFreshId() {
        val plan = buildMergePlan(
            backup = emptyBackup().copy(accounts = listOf(account(1, "Bank", AccountType.BANK))),
            existing = ExistingBackupRows(accounts = listOf(account(5, "Cash"))),
        )

        assertEquals(6L, plan.accounts.single().id)
        assertEquals(mapOf(1L to 6L), plan.idMaps.accounts)
    }

    @Test
    fun categoryProvenanceIsMetadataNotIdentity() {
        // Same row, different provenance: a merge must match it, not insert a duplicate.
        val plan = buildMergePlan(
            backup = emptyBackup().copy(
                transactions = listOf(transaction(1, categorySource = CategorySource.AI)),
            ),
            existing = ExistingBackupRows(
                transactions = listOf(transaction(5, categorySource = CategorySource.USER)),
            ),
        )

        assertTrue(plan.transactions.isEmpty())
        assertEquals(mapOf(1 to 5), plan.idMaps.transactions)
        assertEquals(1, plan.skipped[BackupTable.TRANSACTIONS])
    }

    @Test
    fun newTransactionKeepsCategoryProvenance() {
        val plan = buildMergePlan(
            backup = emptyBackup().copy(
                transactions = listOf(transaction(1, categorySource = CategorySource.AI)),
            ),
            existing = ExistingBackupRows(),
        )

        assertEquals(CategorySource.AI, plan.transactions.single().categorySource)
    }

    @Test
    fun archivedTransactionFollowsRemappedPeriod() {
        val plan = buildMergePlan(
            backup = emptyBackup().copy(
                budgetPeriods = listOf(period(3, 100, 200)),
                archivedTransactions = listOf(archived(9, 3)),
            ),
            existing = ExistingBackupRows(
                periods = listOf(period(10, 100, 200)),
                archived = listOf(archived(50, 10, comment = "existing")),
            ),
        )

        assertTrue(plan.periods.isEmpty())
        assertEquals(mapOf(3 to 10), plan.idMaps.budgetPeriods)
        val inserted = plan.archivedTransactions.single()
        assertEquals(10, inserted.periodId)
        assertEquals(51, inserted.uid)
    }

    @Test
    fun billAndItemIdsFollowTransactionRemap() {
        val plan = buildMergePlan(
            backup = emptyBackup().copy(
                transactions = listOf(transaction(1)),
                billDetails = listOf(
                    BillDetail(id = 7, parentTransactionId = 1, billDate = Date(0))
                ),
                billItems = listOf(
                    BillItem(
                        id = 8,
                        billDetailId = 7,
                        itemName = "Milk",
                        unitPrice = BigDecimal.ONE,
                        lineTotal = BigDecimal.ONE,
                        position = 0,
                    )
                ),
            ),
            existing = ExistingBackupRows(),
        )

        assertEquals(1, plan.transactions.single().uid)
        assertEquals(1L, plan.billDetails.single().id)
        assertEquals(1, plan.billDetails.single().parentTransactionId)
        assertEquals(1L, plan.billItems.single().billDetailId)
        assertEquals(mapOf(7L to 1L), plan.idMaps.billDetails)
    }

    @Test
    fun duplicateTransactionKeepsLocalRow() {
        val plan = buildMergePlan(
            backup = emptyBackup().copy(transactions = listOf(transaction(1))),
            existing = ExistingBackupRows(transactions = listOf(transaction(42))),
        )

        assertTrue(plan.transactions.isEmpty())
        assertEquals(mapOf(1 to 42), plan.idMaps.transactions)
        assertEquals(1, plan.skipped[BackupTable.TRANSACTIONS])
    }

    @Test
    fun mergeAllocatorSkipsSoftDeletedUids() {
        // A tombstone keeps its uid reserved until purge; a merge must not reuse it.
        val tombstone = transaction(5)
            .copy(isDeleted = true, deletedAt = Date(0))
            .also { it.uid = 5 }

        val plan = buildMergePlan(
            backup = emptyBackup().copy(transactions = listOf(transaction(1))),
            existing = ExistingBackupRows(deletedTransactions = listOf(tombstone)),
        )

        assertEquals(6, plan.transactions.single().uid)
        assertEquals(mapOf(1 to 6), plan.idMaps.transactions)
    }

    @Test
    fun selectKeepsOnlyChosenTable() {
        val data = emptyBackup().copy(
            savingsGoals = listOf(
                SavingsGoal("goal", BigDecimal.TEN, BigDecimal.ZERO, null, Date(0), false, 1)
            ),
            savedCategories = listOf(SavedCategory("food", "🍔").also { it.id = 1 }),
        )

        val selected = data.select(setOf(BackupTable.SAVINGS_GOALS))

        assertEquals(1, selected.savingsGoals.size)
        assertTrue(selected.savedCategories.isEmpty())
        assertTrue(selected.transactions.isEmpty())
    }
}
