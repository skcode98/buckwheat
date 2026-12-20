package com.danilkinkin.buckwheat.backup

import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.SavingsGoal
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class BackupFormatTest {

    @Test
    fun canonicalJsonSortsKeysAndIsStable() {
        val a = JSONObject()
            .put("b", 1)
            .put("a", JSONObject().put("y", 2).put("x", 1))
        val b = JSONObject()
            .put("a", JSONObject().put("x", 1).put("y", 2))
            .put("b", 1)

        assertEquals(canonicalJson(a), canonicalJson(b))
        assertEquals("{\"a\":{\"x\":1,\"y\":2},\"b\":1}", canonicalJson(a))
        assertEquals("null", canonicalJson(JSONObject.NULL))
        assertEquals("[1,\"a\",true]", canonicalJson(org.json.JSONArray().put(1).put("a").put(true)))
    }

    @Test
    fun sha256MatchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc"),
        )
    }

    @Test
    fun checksumRoundTripsAndDetectsTampering() {
        val root = JSONObject().put("app", "buckwheat").put("value", 1)
        root.put(BACKUP_CHECKSUM_KEY, computeBackupChecksum(root))

        assertTrue(verifyBackupChecksum(root))

        root.put("value", 2)
        assertFalse(verifyBackupChecksum(root))
    }

    @Test
    fun missingChecksumIsLegacyNotFailure() {
        assertTrue(verifyBackupChecksum(JSONObject().put("app", "buckwheat")))
    }

    @Test
    fun emptyChecksumFails() {
        assertFalse(verifyBackupChecksum(JSONObject().put(BACKUP_CHECKSUM_KEY, "")))
    }

    @Test
    fun dependenciesCloseTransitively() {
        assertEquals(
            setOf(
                BackupTable.BILL_ITEMS,
                BackupTable.BILL_DETAILS,
                BackupTable.TRANSACTIONS,
                BackupTable.ARCHIVED_TRANSACTIONS,
                BackupTable.BUDGET_PERIODS,
                BackupTable.ACCOUNTS,
            ),
            setOf(BackupTable.BILL_ITEMS).withDependencies(),
        )
    }

    @Test
    fun selectKeepsOnlyEnabledTablesAndDateRange() {
        val data = BackupData(
            version = 1,
            exportedAt = 0,
            transactions = listOf(
                Transaction(TransactionType.SPENT, BigDecimal.ONE, Date(1_000), "old"),
                Transaction(TransactionType.SPENT, BigDecimal.ONE, Date(2_000), "in range"),
            ),
            budgetPeriods = emptyList(),
            archivedTransactions = emptyList(),
            savedTags = emptyList(),
            savedCategories = emptyList(),
            recurringTemplates = emptyList(),
            savingsGoals = listOf(
                SavingsGoal("goal", BigDecimal.TEN, BigDecimal.ZERO, null, Date(0), false, 1)
            ),
            budgetPreferences = mapOf("budget" to BackupValue.Str("1")),
            settingsPreferences = mapOf("debug" to BackupValue.Bool(true)),
            accounts = listOf(
                Account(name = "Cash", type = AccountType.CASH).also { it.id = 1 }
            ),
        )

        val selected = data.select(
            tables = setOf(BackupTable.TRANSACTIONS),
            dateRange = 1_500L..2_500L,
        )

        // Transactions pull accounts in as a dependency, everything else is dropped.
        assertEquals(1, selected.transactions.size)
        assertEquals("in range", selected.transactions.single().comment)
        assertEquals(1, selected.accounts.size)
        assertTrue(selected.savingsGoals.isEmpty())
        assertTrue(selected.budgetPreferences.isEmpty())
        assertTrue(selected.settingsPreferences.isEmpty())
    }
}
