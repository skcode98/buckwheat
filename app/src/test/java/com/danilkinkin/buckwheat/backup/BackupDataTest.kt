package com.danilkinkin.buckwheat.backup

import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordKind
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordRule
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.MerchantRule
import com.danilkinkin.buckwheat.data.entities.MerchantRuleSource
import com.danilkinkin.buckwheat.data.entities.MoodSource
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.RecurringTemplateSource
import com.danilkinkin.buckwheat.data.entities.RecurringTemplateState
import com.danilkinkin.buckwheat.data.entities.SavedCategory
import com.danilkinkin.buckwheat.data.entities.SavedTag
import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.recurring.RecurringCadence
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class BackupDataTest {

    private val schema = 26

    private fun emptyData() = BackupData(
        version = BACKUP_VERSION,
        exportedAt = 0L,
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

    private fun sampleData(): BackupData {
        val now = Date(1_700_000_000_000L)
        val account = Account(
            name = "Bank",
            bankGroup = "Main",
            defaultMethod = "UPI",
            debitCards = "Blue, Gold",
            type = AccountType.BANK,
            currencyCode = "INR",
            last4Digits = "1234",
            initialBalance = BigDecimal("500.00"),
            creditLimit = BigDecimal("2000.00"),
            icon = "bank",
            color = 3,
        ).also { it.id = 1 }
        val tx = Transaction(
            type = TransactionType.SPENT,
            value = BigDecimal("150.50"),
            date = Date(now.time + 1000),
            comment = "lunch",
            paymentMethod = "DEBIT:Blue",
            category = "FOOD",
            accountId = 1,
        ).also { it.uid = 7 }

        val period = BudgetPeriod(
            budget = BigDecimal("1000.00"),
            startDate = now,
            finishDate = Date(now.time + 10 * 86_400_000L),
            actualFinishDate = null,
            currencyCode = "INR",
            totalSpent = BigDecimal("150.50"),
            isImported = false,
            periodType = "MONTHLY",
            trackType = "ALL",
            budgetType = "EXPENSE",
            accountIds = "1,3",
            paused = true,
        ).also { it.id = 3 }

        val archived = ArchivedTransaction(
            periodId = 3,
            type = TransactionType.SPENT,
            value = BigDecimal("20.00"),
            date = now,
            comment = "coffee",
            paymentMethod = "UPI",
            category = "FOOD",
            accountId = 1,
        ).also { it.uid = 9 }

        val tag = SavedTag(name = "work").also { it.id = 1 }
        val category = SavedCategory(name = "coffee", emoji = "☕").also { it.id = 2 }
        val recurring = RecurringTemplate(
            amount = BigDecimal("99.00"),
            comment = "Netflix",
            dayOfMonth = 5,
            enabled = true,
            id = 4,
            cadence = RecurringCadence.Quarterly.storageKey,
            anchorDate = now,
            nextPaymentDate = Date(now.time + 7 * 86_400_000L),
            lastPaidDate = Date(now.time - 20 * 86_400_000L),
            state = RecurringTemplateState.HIDDEN,
            source = RecurringTemplateSource.MANDATE,
            mandateKey = "mandate-hash",
            category = "ENTERTAINMENT",
        )
        val goal = SavingsGoal(
            name = "vacation",
            targetAmount = BigDecimal("50000.00"),
            currentAmount = BigDecimal("1200.50"),
            deadline = Date(now.time + 30 * 86_400_000L),
            createdAt = now,
            completed = false,
            id = 11,
        )

        return BackupData(
            version = BACKUP_VERSION,
            exportedAt = now.time,
            transactions = listOf(tx),
            budgetPeriods = listOf(period),
            archivedTransactions = listOf(archived),
            savedTags = listOf(tag),
            savedCategories = listOf(category),
            recurringTemplates = listOf(recurring),
            savingsGoals = listOf(goal),
            budgetPreferences = mapOf(
                "budget" to BackupValue.Str("1000.00"),
                "lastChangeDailyBudgetDate" to BackupValue.LongValue(now.time),
            ),
            settingsPreferences = mapOf(
                "debug" to BackupValue.Bool(true),
                "voiceAiModel" to BackupValue.Str("model"),
                "reminderHour" to BackupValue.IntValue(20),
                "rating" to BackupValue.FloatValue(2.5f),
                "knownSet" to BackupValue.StrSet(setOf("a", "b")),
            ),
            accounts = listOf(account),
        )
    }

    private fun parse(json: String): BackupParseResult = parseBackupData(json, schema)

    private fun success(json: String): BackupParseResult.Success =
        parse(json) as BackupParseResult.Success

    private fun failure(json: String): BackupParseResult.Failure =
        parse(json) as BackupParseResult.Failure

    @Test
    fun roundTripPreservesAllData() {
        val original = sampleData()
        val parsed = success(original.toJsonString(schemaVersion = schema)).data

        assertEquals(original.version, parsed.version)
        assertEquals(original.exportedAt, parsed.exportedAt)
        assertEquals(original.transactions, parsed.transactions)
        assertEquals(7, parsed.transactions.single().uid)
        assertEquals(1L, parsed.transactions.single().accountId)
        assertEquals(original.budgetPeriods, parsed.budgetPeriods)
        assertEquals(3, parsed.budgetPeriods.single().id)
        assertEquals(original.archivedTransactions, parsed.archivedTransactions)
        assertEquals(9, parsed.archivedTransactions.single().uid)
        assertEquals(3, parsed.archivedTransactions.single().periodId)
        assertEquals(original.savedTags, parsed.savedTags)
        assertEquals(original.savedCategories, parsed.savedCategories)
        assertEquals(original.recurringTemplates, parsed.recurringTemplates)
        assertEquals(RecurringTemplateState.HIDDEN, parsed.recurringTemplates.single().state)
        assertEquals(RecurringTemplateSource.MANDATE, parsed.recurringTemplates.single().source)
        assertEquals("mandate-hash", parsed.recurringTemplates.single().mandateKey)
        assertEquals(original.savingsGoals, parsed.savingsGoals)
        assertEquals(original.budgetPreferences, parsed.budgetPreferences)
        assertEquals(original.settingsPreferences, parsed.settingsPreferences)
        assertEquals(original.accounts, parsed.accounts)
        assertEquals(1L, parsed.accounts.single().id)
    }

    @Test
    fun roundTripEmptyData() {
        val original = emptyData()
        val parsed = success(original.toJsonString(schemaVersion = schema)).data

        assertEquals(original.version, parsed.version)
        assertTrue(parsed.transactions.isEmpty())
        assertTrue(parsed.budgetPeriods.isEmpty())
        assertTrue(parsed.archivedTransactions.isEmpty())
        assertTrue(parsed.savedTags.isEmpty())
        assertTrue(parsed.savedCategories.isEmpty())
        assertTrue(parsed.recurringTemplates.isEmpty())
        assertTrue(parsed.savingsGoals.isEmpty())
        assertTrue(parsed.budgetPreferences.isEmpty())
        assertTrue(parsed.settingsPreferences.isEmpty())
    }

    @Test
    fun recurringProvenanceRoundTripsAndLegacyRowsParseUnknown() {
        val original = emptyData().copy(
            budgetPeriods = listOf(
                BudgetPeriod(
                    budget = BigDecimal("100.00"),
                    startDate = Date(0),
                    finishDate = Date(86_400_000L),
                    actualFinishDate = null,
                    currencyCode = "INR",
                    totalSpent = BigDecimal("10.00"),
                ).also { it.id = 1 }
            ),
            transactions = listOf(
                Transaction(
                    TransactionType.SPENT, BigDecimal("10.00"), Date(0), "Bill",
                    recurringTemplateId = 4,
                ).also { it.uid = 1 }
            ),
            archivedTransactions = listOf(
                ArchivedTransaction(
                    1, TransactionType.SPENT, BigDecimal("10.00"), Date(0), "Bill",
                    recurringTemplateId = 4,
                ).also { it.uid = 2 }
            ),
        )
        val parsed = success(original.toJsonString(schemaVersion = schema)).data
        assertEquals(4, parsed.transactions.single().recurringTemplateId)
        assertEquals(4, parsed.archivedTransactions.single().recurringTemplateId)

        val root = JSONObject(original.toJsonString(schemaVersion = schema))
        root.getJSONArray(BackupTable.TRANSACTIONS.jsonKey)
            .getJSONObject(0).remove("recurringTemplateId")
        root.getJSONArray(BackupTable.ARCHIVED_TRANSACTIONS.jsonKey)
            .getJSONObject(0).remove("recurringTemplateId")
        root.put(BACKUP_CHECKSUM_KEY, computeBackupChecksum(root))
        val legacy = success(root.toString()).data
        assertNull(legacy.transactions.single().recurringTemplateId)
        assertNull(legacy.archivedTransactions.single().recurringTemplateId)
    }

    @Test
    fun transactionWithNullCategoryRoundTrips() {
        val original = emptyData().copy(
            transactions = listOf(
                Transaction(TransactionType.SPENT, BigDecimal("10.00"), Date(0), "c", null)
                    .also { it.uid = 1 }
            )
        )
        val parsed = success(original.toJsonString(schemaVersion = schema)).data

        assertNull(parsed.transactions.single().category)
        assertEquals(1, parsed.transactions.single().uid)
    }

    @Test
    fun accountCodecPreservesCreditLimitIconAndColor() {        val account = Account(
            name = "Card",
            type = AccountType.CARD,
            creditLimit = BigDecimal("15000.00"),
            icon = "credit_card",
            color = 2,
        ).also { it.id = 5 }

        val parsed = success(
            emptyData().copy(accounts = listOf(account)).toJsonString(schemaVersion = schema)
        ).data

        val restored = parsed.accounts.single()
        assertEquals(5L, restored.id)
        assertEquals(0, BigDecimal("15000.00").compareTo(restored.creditLimit))
        assertEquals("credit_card", restored.icon)
        assertEquals(2, restored.color)
    }

    @Test
    fun merchantLearningRoundTrips() {
        val original = emptyData().copy(
            transactions = listOf(
                Transaction(
                    type = TransactionType.SPENT,
                    value = BigDecimal("10.00"),
                    date = Date(0),
                    comment = "Starbucks",
                    category = "FOOD",
                    categoryLocked = true,
                ).also { it.uid = 1 },
            ),
            savedCategories = listOf(
                SavedCategory(name = "coffee", emoji = "☕", seedName = "FOOD")
                    .also { it.id = 2 },
            ),
            merchantRules = listOf(
                MerchantRule(
                    pattern = "starbucks",
                    category = "FOOD",
                    lockedByUser = true,
                    source = MerchantRuleSource.USER.name,
                    hitCount = 3,
                    createdAt = 10L,
                    updatedAt = 20L,
                ).also { it.id = 3 },
            ),
            categoryKeywordRules = listOf(
                CategoryKeywordRule(
                    category = "FOOD",
                    keyword = "pizza",
                    kind = CategoryKeywordKind.EXCLUDE.name,
                    position = 1,
                    createdAt = 30L,
                ).also { it.id = 4 },
            ),
        )

        val parsed = success(original.toJsonString(schemaVersion = schema)).data

        assertEquals(true, parsed.transactions.single().categoryLocked)
        assertEquals("FOOD", parsed.savedCategories.single().seedName)
        assertEquals(original.merchantRules, parsed.merchantRules)
        assertEquals(3L, parsed.merchantRules.single().id)
        assertEquals(original.categoryKeywordRules, parsed.categoryKeywordRules)
        assertEquals(4L, parsed.categoryKeywordRules.single().id)
    }

    @Test
    fun categoryProvenanceRoundTrips() {
        val original = sampleData()
        val data = original.copy(
            transactions = original.transactions.map {
                it.copy(categorySource = CategorySource.AI).also { row -> row.uid = it.uid }
            },
            archivedTransactions = original.archivedTransactions.map {
                it.copy(categorySource = CategorySource.LEARNED).also { row -> row.uid = it.uid }
            },
        )

        val parsed = success(data.toJsonString(schemaVersion = schema)).data

        assertEquals(CategorySource.AI, parsed.transactions.single().categorySource)
        assertEquals(CategorySource.LEARNED, parsed.archivedTransactions.single().categorySource)
    }

    @Test
    fun moodRoundTripsAndLegacyRowsParseWithoutMood() {
        val original = sampleData()
        val data = original.copy(
            transactions = original.transactions.map {
                it.copy(moodScore = 5, moodSource = MoodSource.MANUAL).also { row -> row.uid = it.uid }
            },
            archivedTransactions = original.archivedTransactions.map {
                it.copy(moodScore = 2, moodSource = MoodSource.AUTO).also { row -> row.uid = it.uid }
            },
        )

        val parsed = success(data.toJsonString(schemaVersion = schema)).data
        assertEquals(5, parsed.transactions.single().moodScore)
        assertEquals(MoodSource.MANUAL, parsed.transactions.single().moodSource)
        assertEquals(2, parsed.archivedTransactions.single().moodScore)
        assertEquals(MoodSource.AUTO, parsed.archivedTransactions.single().moodSource)

        val root = JSONObject(data.toJsonString(schemaVersion = schema))
        root.getJSONArray(BackupTable.TRANSACTIONS.jsonKey)
            .getJSONObject(0).remove("moodScore")
        root.getJSONArray(BackupTable.TRANSACTIONS.jsonKey)
            .getJSONObject(0).remove("moodSource")
        root.getJSONArray(BackupTable.ARCHIVED_TRANSACTIONS.jsonKey)
            .getJSONObject(0).remove("moodScore")
        root.getJSONArray(BackupTable.ARCHIVED_TRANSACTIONS.jsonKey)
            .getJSONObject(0).remove("moodSource")
        root.put(BACKUP_CHECKSUM_KEY, computeBackupChecksum(root))

        val legacy = success(root.toString()).data
        assertNull(legacy.transactions.single().moodScore)
        assertNull(legacy.transactions.single().moodSource)
        assertNull(legacy.archivedTransactions.single().moodScore)
        assertNull(legacy.archivedTransactions.single().moodSource)
    }

    @Test
    fun missingOrUnknownCategorySourceParsesAsUnknown() {
        val root = JSONObject(sampleData().toJsonString(schemaVersion = schema))
        val transactions = root.getJSONArray(BackupTable.TRANSACTIONS.jsonKey)
        // A backup written before F13 simply has no key.
        transactions.getJSONObject(0).remove("categorySource")
        // A newer writer may use a value this build does not know.
        root.getJSONArray(BackupTable.ARCHIVED_TRANSACTIONS.jsonKey)
            .getJSONObject(0)
            .put("categorySource", "FROM_THE_FUTURE")
        root.put(BACKUP_CHECKSUM_KEY, computeBackupChecksum(root))

        val parsed = success(root.toString()).data

        assertNull(parsed.transactions.single().categorySource)
        assertNull(parsed.archivedTransactions.single().categorySource)
    }

    @Test
    fun legacyLockedRowWithoutSourceParsesAsUser() {
        val root = JSONObject(sampleData().toJsonString(schemaVersion = schema))
        val row = root.getJSONArray(BackupTable.TRANSACTIONS.jsonKey).getJSONObject(0)
        row.remove("categorySource")
        row.put("categoryLocked", true)
        root.put(BACKUP_CHECKSUM_KEY, computeBackupChecksum(root))

        assertEquals(
            CategorySource.USER,
            success(root.toString()).data.transactions.single().categorySource,
        )
    }

    @Test
    fun olderFormat2BackupWithoutLearningTablesStillParses() {
        val root = JSONObject(sampleData().toJsonString(schemaVersion = schema))
        root.remove(BackupTable.MERCHANT_RULES.jsonKey)
        root.remove(BackupTable.CATEGORY_KEYWORD_RULES.jsonKey)
        root.remove(BACKUP_CHECKSUM_KEY)

        val parsed = success(root.toString())

        assertTrue(parsed.data.merchantRules.isEmpty())
        assertTrue(parsed.data.categoryKeywordRules.isEmpty())
    }

    @Test
    fun legacyRecurringTemplateJsonParsesWithLifecycleDefaults() {
        val root = JSONObject(sampleData().toJsonString(schemaVersion = schema))
        val row = root.getJSONArray(BackupTable.RECURRING_TEMPLATES.jsonKey).getJSONObject(0)
        listOf(
            "cadence", "anchorDate", "nextPaymentDate", "lastPaidDate",
            "state", "source", "mandateKey", "category",
        ).forEach { row.remove(it) }
        root.put(BACKUP_CHECKSUM_KEY, computeBackupChecksum(root))

        val template = success(root.toString()).data.recurringTemplates.single()

        assertEquals(RecurringCadence.Monthly, template.cadenceSpec)
        assertEquals(RecurringTemplateState.ACTIVE, template.state)
        assertEquals(RecurringTemplateSource.MANUAL, template.source)
        assertNull(template.anchorDate)
        assertNull(template.nextPaymentDate)
        assertNull(template.lastPaidDate)
        assertNull(template.mandateKey)
        assertNull(template.category)
    }

    @Test
    fun summaryIsBuiltFromPayload() {
        val parsed = success(sampleData().toJsonString(schemaVersion = schema))

        assertEquals(1, parsed.summary.tableCounts[BackupTable.TRANSACTIONS])
        assertEquals(1, parsed.summary.tableCounts[BackupTable.ARCHIVED_TRANSACTIONS])
        assertEquals(listOf("Bank"), parsed.summary.accountNames)
        assertEquals(BACKUP_FORMAT_VERSION, parsed.summary.formatVersion)
        assertEquals(schema, parsed.summary.schemaVersion)
    }

    @Test
    fun invalidJsonReturnsMalformed() {
        assertEquals(BackupFailureReason.MALFORMED_JSON, failure("not json").reason)
        assertEquals(BackupFailureReason.MALFORMED_JSON, failure("").reason)
    }

    @Test
    fun truncatedJsonReturnsMalformed() {
        val json = sampleData().toJsonString(schemaVersion = schema)
        assertEquals(
            BackupFailureReason.MALFORMED_JSON,
            failure(json.substring(0, json.length / 2)).reason,
        )
    }

    @Test
    fun wrongAppTagReturnsNotBuckwheat() {
        val json = JSONObject()
            .put("app", "other")
            .put(BACKUP_VERSION_KEY, BACKUP_VERSION)
            .toString()
        assertEquals(BackupFailureReason.NOT_BUCKWHEAT, failure(json).reason)
    }

    @Test
    fun newerFormatVersionIsRejected() {
        val json = JSONObject()
            .put(BACKUP_APP_TAG_KEY, BACKUP_APP_TAG)
            .put(BACKUP_FORMAT_VERSION_KEY, BACKUP_FORMAT_VERSION + 1)
            .toString()
        assertEquals(BackupFailureReason.FORMAT_TOO_NEW, failure(json).reason)
    }

    @Test
    fun legacyVersionAboveSupportedIsRejected() {
        val json = JSONObject()
            .put(BACKUP_APP_TAG_KEY, BACKUP_APP_TAG)
            .put(BACKUP_VERSION_KEY, BACKUP_VERSION + 1)
            .toString()
        assertEquals(BackupFailureReason.FORMAT_TOO_NEW, failure(json).reason)
    }

    @Test
    fun newerSchemaVersionIsRejected() {
        val json = JSONObject()
            .put(BACKUP_APP_TAG_KEY, BACKUP_APP_TAG)
            .put(BACKUP_FORMAT_VERSION_KEY, BACKUP_FORMAT_VERSION)
            .put(BACKUP_SCHEMA_VERSION_KEY, schema + 1)
            .toString()
        assertEquals(BackupFailureReason.SCHEMA_TOO_NEW, failure(json).reason)
    }

    @Test
    fun checksumMismatchIsRejected() {
        val root = JSONObject(sampleData().toJsonString(schemaVersion = schema))
        root.getJSONArray("transactions").getJSONObject(0).put("comment", "tampered")

        assertEquals(BackupFailureReason.CHECKSUM_MISMATCH, failure(root.toString()).reason)
    }

    @Test
    fun missingTableIsRejectedForNewFormat() {
        val root = JSONObject(sampleData().toJsonString(schemaVersion = schema))
        root.remove(BackupTable.ACCOUNTS.jsonKey)
        root.remove(BACKUP_CHECKSUM_KEY)

        val result = failure(root.toString())
        assertEquals(BackupFailureReason.MISSING_TABLE, result.reason)
        assertEquals("accounts", result.detail)
    }

    @Test
    fun legacyFileWithoutHeaderStillParses() {
        val root = JSONObject(sampleData().toJsonString(schemaVersion = schema))
        root.remove(BACKUP_FORMAT_VERSION_KEY)
        root.remove(BACKUP_SCHEMA_VERSION_KEY)
        root.remove(BACKUP_APP_VERSION_KEY)
        root.remove(BACKUP_MODE_KEY)
        root.remove(BACKUP_CHECKSUM_KEY)
        root.put(BACKUP_VERSION_KEY, BACKUP_VERSION)

        val result = success(root.toString())
        assertEquals(1, result.header.formatVersion)
        assertEquals(1, result.header.schemaVersion)
        assertEquals(BackupMode.FULL, result.header.mode)
    }

    @Test
    fun minimalLegacyFileParses() {
        val json = JSONObject()
            .put(BACKUP_APP_TAG_KEY, BACKUP_APP_TAG)
            .put(BACKUP_VERSION_KEY, BACKUP_VERSION)
            .put("budgetPreferences", JSONObject())
            .toString()

        val parsed = success(json)
        assertTrue(parsed.data.transactions.isEmpty())
        assertTrue(parsed.data.budgetPeriods.isEmpty())
        assertTrue(parsed.data.budgetPreferences.isEmpty())
    }

    @Test
    fun danglingArchivedPeriodIsRejected() {
        val data = emptyData().copy(
            archivedTransactions = listOf(
                ArchivedTransaction(
                    periodId = 99,
                    type = TransactionType.SPENT,
                    value = BigDecimal("5.00"),
                    date = Date(0),
                    comment = "orphan",
                ).also { it.uid = 1 }
            )
        )
        assertEquals(
            BackupFailureReason.INVALID_ROW,
            failure(data.toJsonString(schemaVersion = schema)).reason,
        )
    }

    @Test
    fun danglingBillParentIsRejected() {
        val data = emptyData().copy(
            billDetails = listOf(
                com.danilkinkin.buckwheat.billbreakdown.data.BillDetail(
                    parentTransactionId = 99,
                    billDate = Date(0),
                )
            )
        )
        assertEquals(
            BackupFailureReason.INVALID_ROW,
            failure(data.toJsonString(schemaVersion = schema)).reason,
        )
    }

    @Test
    fun restoredReceiptPathOutsideBillsIsDropped() {
        val data = emptyData().copy(
            transactions = listOf(
                Transaction(TransactionType.SPENT, BigDecimal("10.00"), Date(0), "lunch")
                    .also { it.uid = 1 },
            ),
            billDetails = listOf(
                com.danilkinkin.buckwheat.billbreakdown.data.BillDetail(
                    parentTransactionId = 1,
                    billDate = Date(0),
                    receiptImagePath = "../databases/buckwheat.db",
                )
            ),
        )
        val parsed = success(data.toJsonString(schemaVersion = schema)).data
        assertNull(parsed.billDetails.single().receiptImagePath)
    }

    @Test
    fun storedReceiptPathIsPreserved() {
        val data = emptyData().copy(
            transactions = listOf(
                Transaction(TransactionType.SPENT, BigDecimal("10.00"), Date(0), "lunch")
                    .also { it.uid = 1 },
            ),
            billDetails = listOf(
                com.danilkinkin.buckwheat.billbreakdown.data.BillDetail(
                    parentTransactionId = 1,
                    billDate = Date(0),
                    receiptImagePath = "bills/receipt-123.jpg",
                )
            ),
        )
        val parsed = success(data.toJsonString(schemaVersion = schema)).data
        assertEquals("bills/receipt-123.jpg", parsed.billDetails.single().receiptImagePath)
    }

    @Test
    fun duplicateTransactionUidIsRejected() {
        val data = emptyData().copy(
            transactions = listOf(
                Transaction(TransactionType.SPENT, BigDecimal("1.00"), Date(0), "a")
                    .also { it.uid = 5 },
                Transaction(TransactionType.SPENT, BigDecimal("2.00"), Date(1), "b")
                    .also { it.uid = 5 },
            )
        )
        assertEquals(
            BackupFailureReason.INVALID_ROW,
            failure(data.toJsonString(schemaVersion = schema)).reason,
        )
    }

    @Test
    fun unknownTransactionTypeIsReportedAsInvalidRow() {
        val root = JSONObject(emptyData().toJsonString(schemaVersion = schema))
        root.getJSONArray("transactions").put(
            JSONObject()
                .put("uid", 1)
                .put("type", "NOT_A_TYPE")
                .put("value", "1.00")
                .put("date", 0)
        )
        root.put(BACKUP_CHECKSUM_KEY, computeBackupChecksum(root))

        assertEquals(BackupFailureReason.INVALID_ROW, failure(root.toString()).reason)
    }

    @Test
    fun unparseableMoneyIsReportedAsInvalidRow() {
        val root = JSONObject(emptyData().toJsonString(schemaVersion = schema))
        root.getJSONArray("transactions").put(
            JSONObject()
                .put("uid", 1)
                .put("type", TransactionType.SPENT.name)
                .put("value", "not-a-number")
                .put("date", 0)
        )
        root.put(BACKUP_CHECKSUM_KEY, computeBackupChecksum(root))

        assertEquals(BackupFailureReason.INVALID_ROW, failure(root.toString()).reason)
    }

    @Test
    fun tombstoneTransactionsAreNeverExportedOrRestored() {
        val live = Transaction(TransactionType.SPENT, BigDecimal("10.00"), Date(0), "live")
            .also { it.uid = 1 }
        val deleted = Transaction(
            type = TransactionType.SPENT,
            value = BigDecimal("20.00"),
            date = Date(0),
            comment = "deleted",
            isDeleted = true,
            deletedAt = Date(0),
        ).also { it.uid = 2 }

        val parsed = success(
            emptyData().copy(transactions = listOf(live, deleted))
                .toJsonString(schemaVersion = schema),
        ).data
        assertEquals(listOf(1), parsed.transactions.map { it.uid })

        // A crafted file that still carries a tombstone row is dropped on parse.
        val root = JSONObject(emptyData().toJsonString(schemaVersion = schema))
        root.getJSONArray("transactions").put(
            JSONObject()
                .put("uid", 3)
                .put("type", TransactionType.SPENT.name)
                .put("value", "1.00")
                .put("date", 0)
                .put("isDeleted", true),
        )
        root.put(BACKUP_CHECKSUM_KEY, computeBackupChecksum(root))
        assertTrue(success(root.toString()).data.transactions.isEmpty())
    }

    @Test
    fun backupValueAllTypesRoundTrip() {
        val values = listOf(
            BackupValue.Bool(true),
            BackupValue.IntValue(42),
            BackupValue.LongValue(9_000_000_000_000L),
            BackupValue.FloatValue(2.5f),
            BackupValue.Str("hello"),
            BackupValue.StrSet(setOf("a", "b")),
        )
        values.forEach { value ->
            assertEquals(value, BackupValue.fromJson(value.toJson()))
        }
        assertNull(BackupValue.fromJson(JSONObject()))
    }
}
