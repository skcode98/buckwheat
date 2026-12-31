package com.danilkinkin.buckwheat.backup

import com.danilkinkin.buckwheat.billbreakdown.data.BillDetail
import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.MoodSource
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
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
        moodScore: Int? = null,
        moodSource: MoodSource? = null,
    ) = Transaction(
        type = TransactionType.SPENT,
        value = BigDecimal(value),
        date = Date(date),
        comment = comment,
        categorySource = categorySource,
        moodScore = moodScore,
        moodSource = moodSource,
    ).also { it.uid = uid }

    private fun archived(
        uid: Int,
        periodId: Int,
        comment: String = "a",
        moodScore: Int? = null,
        moodSource: MoodSource? = null,
    ) = ArchivedTransaction(
        periodId = periodId,
        type = TransactionType.SPENT,
        value = BigDecimal.ONE,
        date = Date(0),
        comment = comment,
        moodScore = moodScore,
        moodSource = moodSource,
    ).also { it.uid = uid }

    private fun template(id: Int, comment: String = "Bill") = RecurringTemplate(
        amount = BigDecimal.TEN,
        comment = comment,
        dayOfMonth = 15,
        enabled = true,
        id = id,
    )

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
    fun moodIsMetadataNotIdentityAndNewRowsKeepIt() {
        val matched = buildMergePlan(
            backup = emptyBackup().copy(
                transactions = listOf(
                    transaction(1, moodScore = 5, moodSource = MoodSource.MANUAL)
                ),
                budgetPeriods = listOf(period(3, 100, 200)),
                archivedTransactions = listOf(
                    archived(9, 3, moodScore = 4, moodSource = MoodSource.AUTO)
                ),
            ),
            existing = ExistingBackupRows(
                transactions = listOf(
                    transaction(5, moodScore = 2, moodSource = MoodSource.AUTO)
                ),
            ),
        )
        assertTrue(matched.transactions.isEmpty())
        assertEquals(mapOf(1 to 5), matched.idMaps.transactions)
        assertEquals(MoodSource.AUTO, matched.archivedTransactions.single().moodSource)
        assertEquals(4, matched.archivedTransactions.single().moodScore)

        val inserted = buildMergePlan(
            backup = emptyBackup().copy(
                transactions = listOf(
                    transaction(1, moodScore = 1, moodSource = MoodSource.MANUAL)
                ),
            ),
            existing = ExistingBackupRows(),
        )
        assertEquals(1, inserted.transactions.single().moodScore)
        assertEquals(MoodSource.MANUAL, inserted.transactions.single().moodSource)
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
    fun recurringProvenanceFollowsNewTemplateIdForLiveAndArchivedRows() {
        val plan = buildMergePlan(
            backup = emptyBackup().copy(
                recurringTemplates = listOf(template(7)),
                transactions = listOf(
                    transaction(1).copy(recurringTemplateId = 7).also { it.uid = 1 }
                ),
                budgetPeriods = listOf(period(3, 100, 200)),
                archivedTransactions = listOf(
                    archived(9, 3).copy(recurringTemplateId = 7)
                ),
            ),
            existing = ExistingBackupRows(recurringTemplates = listOf(template(20, "Other"))),
        )

        val newId = plan.recurringTemplates.single().id
        assertEquals(21, newId)
        assertEquals(newId, plan.transactions.single().recurringTemplateId)
        assertEquals(newId, plan.archivedTransactions.single().recurringTemplateId)
    }

    @Test
    fun recurringProvenanceFollowsMatchedExistingTemplateId() {
        val plan = buildMergePlan(
            backup = emptyBackup().copy(
                recurringTemplates = listOf(template(7)),
                transactions = listOf(
                    transaction(1).copy(recurringTemplateId = 7).also { it.uid = 1 }
                ),
            ),
            existing = ExistingBackupRows(recurringTemplates = listOf(template(20))),
        )

        assertTrue(plan.recurringTemplates.isEmpty())
        assertEquals(20, plan.transactions.single().recurringTemplateId)
    }

    @Test
    fun recurringProvenanceIsDroppedWhenTemplateIsNotRestored() {
        val plan = buildMergePlan(
            backup = emptyBackup().copy(
                transactions = listOf(
                    transaction(1).copy(recurringTemplateId = 7).also { it.uid = 1 }
                ),
            ),
            existing = ExistingBackupRows(),
        )

        assertTrue(plan.transactions.single().recurringTemplateId == null)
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

    @Test
    fun identicalBackupTransactionsAreNotCollapsed() {
        // Two genuine purchases with identical matching fields must both survive a merge.
        val plan = buildMergePlan(
            backup = emptyBackup().copy(transactions = listOf(transaction(11), transaction(12))),
            existing = ExistingBackupRows(),
        )

        assertEquals(2, plan.transactions.size)
        assertEquals(setOf(11, 12), plan.idMaps.transactions.keys)
        assertEquals(2, plan.idMaps.transactions.values.toSet().size)
    }

    @Test
    fun noteOnlyDifferenceMatchesExistingTransaction() {
        // Editing only the note locally must not make a re-merge insert a duplicate.
        val local = transaction(5).copy(note = "station").also { it.uid = 5 }
        val plan = buildMergePlan(
            backup = emptyBackup().copy(transactions = listOf(transaction(11))),
            existing = ExistingBackupRows(transactions = listOf(local)),
        )

        assertTrue(plan.transactions.isEmpty())
        assertEquals(mapOf(11 to 5), plan.idMaps.transactions)
    }

    @Test
    fun noteDistinctBackupTransactionsArePreservedWhenOneMatchesLocal() {
        val local = transaction(5).copy(note = "station").also { it.uid = 5 }
        val backupA = transaction(11).copy(note = "home").also { it.uid = 11 }
        val backupB = transaction(12).copy(note = "station").also { it.uid = 12 }
        val plan = buildMergePlan(
            backup = emptyBackup().copy(transactions = listOf(backupA, backupB)),
            existing = ExistingBackupRows(transactions = listOf(local)),
        )

        // Exact match consumes the local row; the note-distinct backup row must survive.
        assertEquals(1, plan.transactions.size)
        assertEquals(mapOf(11 to 6, 12 to 5), plan.idMaps.transactions)
    }

    @Test
    fun duplicateMaskedAccountsDoNotCollapse() {
        // Old masked exports give every bank account the same placeholder name/last4.
        // They are still distinct source rows and must not merge into one account.
        fun maskedBank(id: Long) = Account(
            name = "\u2022\u2022\u2022", type = AccountType.BANK, last4Digits = "\u2022\u2022\u2022",
        ).also { it.id = id }

        val plan = buildMergePlan(
            backup = emptyBackup().copy(accounts = listOf(maskedBank(4), maskedBank(8))),
            existing = ExistingBackupRows(),
        )

        assertEquals(2, plan.accounts.size)
        assertEquals(2, plan.idMaps.accounts.values.toSet().size)
    }

    @Test
    fun periodAccountScopeIsRemappedToLocalAccount() {
        val backupPeriod = period(1, 0, 1000).copy(accountIds = "1").also { it.id = 1 }
        val backupTransaction = transaction(11).copy(accountId = 1).also { it.uid = 11 }
        val plan = buildMergePlan(
            backup = emptyBackup().copy(
                accounts = listOf(account(1, "Bank", AccountType.BANK)),
                budgetPeriods = listOf(backupPeriod),
                transactions = listOf(backupTransaction),
            ),
            existing = ExistingBackupRows(accounts = listOf(account(5, "Cash"))),
        )

        val localBankId = plan.idMaps.accounts.getValue(1L)
        assertEquals(localBankId.toString(), plan.periods.single().accountIds)
        assertEquals(localBankId, plan.transactions.single().accountId)
    }
}
