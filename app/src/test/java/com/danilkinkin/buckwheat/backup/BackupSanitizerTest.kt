package com.danilkinkin.buckwheat.backup

import com.danilkinkin.buckwheat.billbreakdown.data.BillDetail
import com.danilkinkin.buckwheat.billbreakdown.data.BillItem
import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.BalanceSnapshot
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.SavedCategory
import com.danilkinkin.buckwheat.data.entities.SavedTag
import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class BackupSanitizerTest {

    private fun secretData() = BackupData(
        version = 1,
        exportedAt = 0,
        transactions = listOf(
            Transaction(
                type = TransactionType.SPENT,
                value = BigDecimal("10.00"),
                date = Date(0),
                comment = "secret-comment",
                paymentMethod = "DEBIT:secret-blue",
                category = "FOOD",
                accountId = 1,
            ).also { it.uid = 1 }
        ),
        budgetPeriods = listOf(
            BudgetPeriod(
                budget = BigDecimal("100.00"),
                startDate = Date(0),
                finishDate = Date(1),
                actualFinishDate = null,
                currencyCode = "INR",
                totalSpent = BigDecimal("10.00"),
            ).also { it.id = 1 }
        ),
        archivedTransactions = listOf(
            ArchivedTransaction(
                periodId = 1,
                type = TransactionType.SPENT,
                value = BigDecimal("5.00"),
                date = Date(0),
                comment = "secret-archived",
                paymentMethod = "DEBIT:secret-gold",
                category = "FOOD",
            ).also { it.uid = 2 }
        ),
        savedTags = listOf(SavedTag("secret-tag").also { it.id = 1 }),
        savedCategories = listOf(SavedCategory("secret-category", "🍔").also { it.id = 2 }),
        recurringTemplates = listOf(
            RecurringTemplate(BigDecimal("5.00"), "secret-recurring", 1, true, 1)
        ),
        savingsGoals = listOf(
            SavingsGoal(
                name = "secret-goal",
                targetAmount = BigDecimal("100.00"),
                currentAmount = BigDecimal.ZERO,
                deadline = null,
                createdAt = Date(0),
                completed = false,
                id = 1,
            )
        ),
        budgetPreferences = mapOf(
            "budget" to BackupValue.Str("100.00"),
        ),
        settingsPreferences = mapOf(
            "profileName" to BackupValue.Str("secret-profile"),
            "currency" to BackupValue.Str("INR"),
            "debug" to BackupValue.Bool(true),
            "appearance_roundness" to BackupValue.Str("ROUNDED"),
            "appearance_key_shape" to BackupValue.Str("PILL"),
            "categoryOverrides" to BackupValue.Str("""{"FOOD":{"color":2}}"""),
            "homeCards" to BackupValue.Str("BUDGET:1"),
            "analyticsCards" to BackupValue.Str("HERO_SUMMARY:1,INSIGHTS:0"),
            "landingScreen" to BackupValue.Str("ANALYTICS"),
            "keyboardStartMode" to BackupValue.Str("CALCULATOR"),
            "backupPrivacyMode" to BackupValue.Str("MASKED"),
            "hapticsEnabled" to BackupValue.Bool(false),
            "blurRecentsAmounts" to BackupValue.Bool(true),
        ),
        accounts = listOf(
            Account(
                name = "secret-account",
                bankGroup = "secret-bank",
                debitCards = "secret-debit",
                defaultMethod = "DEBIT:secret-default",
                type = AccountType.BANK,
                last4Digits = "4242",
            ).also { it.id = 1 }
        ),
        billDetails = listOf(
            BillDetail(
                id = 1,
                parentTransactionId = 1,
                merchantName = "secret-merchant",
                billDate = Date(0),
                receiptImagePath = "secret/receipt.jpg",
            )
        ),
        billItems = listOf(
            BillItem(
                billDetailId = 1,
                itemName = "secret-item",
                unitPrice = BigDecimal.ONE,
                lineTotal = BigDecimal.ONE,
            )
        ),
    )

    private fun export(data: BackupData, mode: BackupMode): String =
        // The production export path sanitizes before serializing (BackupRepository);
        // this helper mirrors it so the tests exercise the sanitizer, not raw data.
        BackupSanitizer.sanitize(data, mode).toJsonString(schemaVersion = 26, mode = mode)

    @Test
    fun fullModeKeepsEverything() {
        val json = export(secretData(), BackupMode.FULL)

        assertTrue(json.contains("secret-comment"))
        assertTrue(json.contains("secret-merchant"))
        assertTrue(json.contains("4242"))
        assertTrue(json.contains("secret-profile"))
    }

    @Test
    fun maskedModeHidesFreeTextAndSecrets() {
        val json = export(secretData(), BackupMode.MASKED)

        listOf(
            "secret-comment",
            "secret-blue",
            "secret-gold",
            "secret-archived",
            "secret-tag",
            "secret-recurring",
            "secret-goal",
            "secret-account",
            "secret-bank",
            "secret-debit",
            "secret-default",
            "4242",
            "secret-merchant",
            "secret-item",
            "secret/receipt.jpg",
            "secret-profile",
        ).forEach { secret ->
            assertFalse("leaked: $secret", json.contains(secret))
        }
        // Categories are functional and stay.
        assertTrue(json.contains("FOOD"))

        val root = org.json.JSONObject(json)
        val settings = root.getJSONObject("settingsPreferences")
        assertFalse(settings.has("profileName"))
        assertTrue(settings.has("currency"))
        assertTrue(settings.has("debug"))
        // Appearance is functional, not personal content: privacy backups keep it.
        assertTrue(settings.has("appearance_roundness"))
        assertTrue(settings.has("appearance_key_shape"))
        // Category overrides are functional too; their category names are kept in MASKED.
        assertTrue(settings.has("categoryOverrides"))
        // Card layout preferences are functional, not personal content: keep them.
        assertTrue(settings.has("homeCards"))
        assertTrue(settings.has("analyticsCards"))
        // The landing screen is a functional navigation choice: keep it too.
        assertTrue(settings.has("landingScreen"))
        // Keypad start mode and feedback switches are functional settings, not content.
        assertTrue(settings.has("keyboardStartMode"))
        assertTrue(settings.has("hapticsEnabled"))
        // Booleans (such as the recents amount mask) pass masking automatically.
        assertTrue(settings.has("blurRecentsAmounts"))
        // The default export privacy mode is a functional enum name, not content.
        assertTrue(settings.has("backupPrivacyMode"))
        // Money-shaped preferences are not trusted redaction targets.
        assertFalse(root.getJSONObject("budgetPreferences").has("budget"))
    }

    @Test
    fun provenanceIsNotSensitiveAndSurvivesMasking() {
        val data = secretData().let { original ->
            original.copy(
                transactions = original.transactions.map {
                    it.copy(categorySource = CategorySource.AI)
                },
                archivedTransactions = original.archivedTransactions.map {
                    it.copy(categorySource = CategorySource.LEARNED)
                },
            )
        }

        val json = export(data, BackupMode.MASKED)

        // Provenance says how a category was produced, not who the user is: it stays.
        assertTrue(json.contains("\"categorySource\":\"AI\""))
        assertTrue(json.contains("\"categorySource\":\"LEARNED\""))
    }

    @Test
    fun anonymousModeUsesPlaceholders() {
        val json = export(secretData(), BackupMode.ANONYMOUS)

        assertFalse(json.contains("secret-category"))
        assertFalse(json.contains("FOOD"))
        assertTrue(json.contains("Category 1"))
        assertTrue(json.contains("Tag 1"))
        assertTrue(json.contains("Account 1"))
        assertTrue(json.contains("Goal 1"))
        // Overrides are keyed by category name, so an anonymized backup drops them.
        assertFalse(org.json.JSONObject(json).getJSONObject("settingsPreferences").has("categoryOverrides"))
        // Card layout carries no names, so it survives anonymization too.
        val settings = org.json.JSONObject(json).getJSONObject("settingsPreferences")
        assertTrue(settings.has("homeCards"))
        assertTrue(settings.has("analyticsCards"))
        // The landing screen is an enum name, so it survives anonymization as well.
        assertTrue(settings.has("landingScreen"))
        // Same for the keypad start mode; feedback switches are booleans.
        assertTrue(settings.has("keyboardStartMode"))
        assertTrue(settings.has("hapticsEnabled"))
        assertTrue(settings.has("blurRecentsAmounts"))
        // The default export privacy mode is an enum name, so it survives too.
        assertTrue(settings.has("backupPrivacyMode"))
    }

    @Test
    fun anonymousModeRedactsBillItemAndRecurringCategories() {
        val data = secretData().copy(
            billItems = listOf(
                BillItem(
                    billDetailId = 1,
                    itemName = "secret-item",
                    unitPrice = BigDecimal.ONE,
                    lineTotal = BigDecimal.ONE,
                    category = "SYNTHETIC-PRIVATE-CATEGORY",
                )
            ),
            recurringTemplates = listOf(
                RecurringTemplate(
                    BigDecimal("5.00"), "secret-recurring", 1, true, 1,
                    category = "SYNTHETIC-PRIVATE-CATEGORY",
                ),
                RecurringTemplate(
                    BigDecimal("7.00"), "secret-recurring-2", 2, true, 2,
                    category = "RECURRING-ONLY-CATEGORY",
                ),
            ),
        )

        val json = export(data, BackupMode.ANONYMOUS)

        assertFalse(json.contains("SYNTHETIC-PRIVATE-CATEGORY"))
        assertFalse(json.contains("RECURRING-ONLY-CATEGORY"))
    }

    @Test
    fun multipleBalanceSnapshotsSurviveEveryPrivacyMode() {
        val snapshots = listOf(
            BalanceSnapshot(1, BigDecimal("100.00"), Date(0), "checkpoint one").also { it.id = 21 },
            BalanceSnapshot(1, BigDecimal("200.00"), Date(1000), "checkpoint two").also { it.id = 22 },
        )
        val data = secretData().copy(balanceSnapshots = snapshots)

        for (mode in BackupMode.entries) {
            val json = export(data, mode)
            val parsed = parseBackupData(json, 26)
            assertTrue("mode $mode failed to parse: $parsed", parsed is BackupParseResult.Success)
            val restored = (parsed as BackupParseResult.Success).data.balanceSnapshots
            assertEquals(listOf(21L, 22L), restored.map { it.id })
            if (mode != BackupMode.FULL) {
                assertFalse(restored.any { it.note.contains("checkpoint") })
            }
        }
    }

    @Test
    fun maskedAccountsGetDistinctPlaceholderNames() {
        val data = secretData().copy(
            accounts = listOf(
                Account(name = "Bank A", type = AccountType.BANK, last4Digits = "1111").also { it.id = 1 },
                Account(name = "Bank B", type = AccountType.BANK, last4Digits = "2222").also { it.id = 2 },
            )
        )

        val sanitized = BackupSanitizer.sanitize(data, BackupMode.MASKED)

        assertEquals(2, sanitized.accounts.map { it.name }.distinct().size)
        assertFalse(sanitized.accounts.any { it.name.contains("Bank") || it.last4Digits.contains("1111") })
    }
}
