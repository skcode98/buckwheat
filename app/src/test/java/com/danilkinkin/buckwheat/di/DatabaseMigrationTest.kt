package com.danilkinkin.buckwheat.di

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Room migration tests over the exported schemas in app/schemas. Every shipped database
 * version must open, validate against the next schema, and keep user data that the
 * migration promises to preserve.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatabaseMigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testDb = context.getDatabasePath("migration-test").absolutePath

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        DatabaseModule::class.java,
        listOf(
            AutoMigration1to2(),
            AutoMigration2to3(),
            AutoMigration3to4(),
            AutoMigration7to8(),
            AutoMigration16to17(),
            AutoMigration17to18(),
        ),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun recurringProvenanceColumnsAreNullableForLegacyRows() {
        helper.createDatabase(testDb, 35).apply {
            execSQL(
                "INSERT INTO transactions (type, value, date, comment) " +
                    "VALUES ('SPENT', '10.00', 1, 'Pass')",
            )
            execSQL(
                "INSERT INTO budget_periods (budget, start_date, finish_date, currency_code, total_spent) " +
                    "VALUES ('0', 1, 2, '', '0')",
            )
            execSQL(
                "INSERT INTO archived_transactions (period_id, type, value, date, comment) " +
                    "VALUES (1, 'SPENT', '10.00', 1, 'Pass')",
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 36, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT comment, recurring_template_id FROM transactions").use {
                assertTrue(it.moveToFirst())
                assertEquals("Pass", it.getString(0))
                assertTrue(it.isNull(1))
            }
            query("SELECT comment, recurring_template_id FROM archived_transactions").use {
                assertTrue(it.moveToFirst())
                assertEquals("Pass", it.getString(0))
                assertTrue(it.isNull(1))
            }
            close()
        }
    }

    @Test
    fun moodColumnsAreNullableForLegacyRows() {
        helper.createDatabase(testDb, 36).apply {
            execSQL(
                "INSERT INTO transactions (type, value, date, comment) " +
                    "VALUES ('SPENT', '10.00', 1, 'Pass')",
            )
            execSQL(
                "INSERT INTO budget_periods (budget, start_date, finish_date, currency_code, total_spent) " +
                    "VALUES ('0', 1, 2, '', '0')",
            )
            execSQL(
                "INSERT INTO archived_transactions (period_id, type, value, date, comment) " +
                    "VALUES (1, 'SPENT', '10.00', 1, 'Pass')",
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 37, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT comment, mood_score, mood_source FROM transactions").use {
                assertTrue(it.moveToFirst())
                assertEquals("Pass", it.getString(0))
                assertTrue(it.isNull(1))
                assertTrue(it.isNull(2))
            }
            query("SELECT comment, mood_score, mood_source FROM archived_transactions").use {
                assertTrue(it.moveToFirst())
                assertEquals("Pass", it.getString(0))
                assertTrue(it.isNull(1))
                assertTrue(it.isNull(2))
            }
            close()
        }
    }

    @Test
    fun spendNotesLeaveLegacyTextIntact() {
        helper.createDatabase(testDb, 34).apply {
            execSQL("INSERT INTO transactions (type, value, date, comment) VALUES ('SPENT','10',123,'Petrol - Highway')")
            close()
        }
        helper.runMigrationsAndValidate(testDb, 35, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT comment, note FROM transactions").use {
                assertTrue(it.moveToFirst())
                assertEquals("Petrol - Highway", it.getString(0))
                assertTrue(it.isNull(1))
            }
            close()
        }
    }

    @Test
    fun paymentMethodsPreserveUnclassifiedHistory() {
        helper.createDatabase(testDb, 33).apply {
            execSQL("INSERT INTO transactions (type, value, date, comment) VALUES ('SPENT','10',123,'Tea')")
            close()
        }
        helper.runMigrationsAndValidate(testDb, 34, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT value, payment_method FROM transactions WHERE comment='Tea'").use {
                assertTrue(it.moveToFirst())
                assertEquals("10", it.getString(0))
                assertTrue(it.isNull(1))
            }
            close()
        }
    }

    @Test
    fun migratesFromVersion1To23AndPreservesLegacyTransaction() {
        helper.createDatabase(testDb, 1).apply {
            execSQL("INSERT INTO Spent (value, date, deleted) VALUES ('1234.56', 1700000000000, 0)")
            close()
        }

        helper.runMigrationsAndValidate(testDb, 23, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT type, value, date, comment FROM transactions").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.count)
                assertEquals("SPENT", cursor.getString(0))
                assertEquals("1234.56", cursor.getString(1))
                assertEquals(1700000000000L, cursor.getLong(2))
                assertEquals("", cursor.getString(3))
            }
            close()
        }
    }

    @Test
    fun everySchemaStepMigratesAndValidates() {
        for (version in 1 until 25) {
            val name = context.getDatabasePath("step-$version").absolutePath
            helper.createDatabase(name, version).close()
            helper.runMigrationsAndValidate(
                name,
                version + 1,
                true,
                *DatabaseModule.MANUAL_MIGRATIONS,
            ).close()
        }
    }

    @Test
    fun version8To9DedupesSavedTagsAndKeepsLowestId() {
        helper.createDatabase(testDb, 8).apply {
            execSQL("INSERT INTO saved_tags (name) VALUES ('food')")
            execSQL("INSERT INTO saved_tags (name) VALUES ('food')")
            execSQL("INSERT INTO saved_tags (name) VALUES ('rent')")
            close()
        }

        helper.runMigrationsAndValidate(testDb, 9, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT id, name FROM saved_tags ORDER BY id").use { cursor ->
                assertEquals(2, cursor.count)
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals("food", cursor.getString(1))
                assertTrue(cursor.moveToNext())
                assertEquals(3, cursor.getInt(0))
                assertEquals("rent", cursor.getString(1))
            }
            close()
        }
    }

    @Test
    fun version19To20SeedsCashAccountAndLeavesLegacyRowsUnassigned() {
        helper.createDatabase(testDb, 19).apply {
            execSQL("INSERT INTO transactions (type, value, date, comment) VALUES ('SPENT', '10.00', 123, '')")
            close()
        }

        helper.runMigrationsAndValidate(testDb, 20, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT COUNT(*) FROM accounts WHERE name = 'Cash'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
            query("SELECT account_id FROM transactions").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertTrue(cursor.isNull(0))
            }
            close()
        }
    }

    @Test
    fun version22To23MarksOnlySyntheticBudgetIncome() {
        helper.createDatabase(testDb, 22).apply {
            execSQL(
                "INSERT INTO budget_periods (budget, start_date, finish_date, currency_code, total_spent) " +
                    "VALUES ('1000', 1, 2, '', '0')",
            )
            execSQL("INSERT INTO transactions (type, value, date, comment) VALUES ('INCOME', '500', 1, '')")
            execSQL("INSERT INTO transactions (type, value, date, comment) VALUES ('INCOME', '700', 1, 'salary')")
            execSQL("INSERT INTO transactions (type, value, date, comment) VALUES ('SPENT', '100', 1, '')")
            execSQL(
                "INSERT INTO archived_transactions (period_id, type, value, date, comment) " +
                    "VALUES (1, 'INCOME', '300', 1, '')",
            )
            execSQL(
                "INSERT INTO archived_transactions (period_id, type, value, date, comment) " +
                    "VALUES (1, 'INCOME', '400', 1, 'bonus')",
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 23, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT type, comment, budget_marker FROM transactions ORDER BY uid").use { cursor ->
                val markers = mutableListOf<Triple<String, String, Int>>()
                while (cursor.moveToNext()) {
                    markers += Triple(cursor.getString(0), cursor.getString(1), cursor.getInt(2))
                }
                assertEquals(
                    listOf(
                        Triple("INCOME", "", 1),
                        Triple("INCOME", "salary", 0),
                        Triple("SPENT", "", 0),
                    ),
                    markers,
                )
            }
            query(
                "SELECT type, comment, budget_marker FROM archived_transactions ORDER BY uid",
            ).use { cursor ->
                val markers = mutableListOf<Triple<String, String, Int>>()
                while (cursor.moveToNext()) {
                    markers += Triple(cursor.getString(0), cursor.getString(1), cursor.getInt(2))
                }
                assertEquals(
                    listOf(
                        Triple("INCOME", "", 1),
                        Triple("INCOME", "bonus", 0),
                    ),
                    markers,
                )
            }
            close()
        }
    }

    @Test
    fun version23To24AddsBillTablesAndPreservesTransactions() {
        helper.createDatabase(testDb, 23).apply {
            execSQL("INSERT INTO transactions (type, value, date, comment) VALUES ('SPENT', '99.50', 1700000000000, '')")
            close()
        }

        helper.runMigrationsAndValidate(testDb, 24, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT COUNT(*) FROM bill_details").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            query("SELECT COUNT(*) FROM bill_items").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            query("SELECT value FROM transactions").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("99.50", cursor.getString(0))
            }
            close()
        }
    }

    @Test
    fun version24To25AddsBalanceSnapshotsAndAccountLookFields() {
        helper.createDatabase(testDb, 24).apply {
            execSQL(
                "INSERT INTO accounts (name, type, currency_code, last4_digits, initial_balance, archived, is_default, created_at) " +
                    "VALUES ('Cash', 'CASH', '', '', '120.00', 0, 1, 1700000000000)",
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 25, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT COUNT(*) FROM balance_snapshots").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            query(
                "SELECT name, initial_balance, credit_limit, icon, color FROM accounts",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Cash", cursor.getString(0))
                assertEquals("120.00", cursor.getString(1))
                assertEquals("0", cursor.getString(2))
                assertEquals("", cursor.getString(3))
                assertEquals(-1, cursor.getInt(4))
            }
            execSQL(
                "INSERT INTO balance_snapshots (account_id, balance, snapshot_date, note, created_at) " +
                    "VALUES (1, '100.00', 1700000000000, 'checked bank', 1700000000000)",
            )
            query("SELECT account_id, balance FROM balance_snapshots").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals("100.00", cursor.getString(1))
            }
            close()
        }
    }

    @Test
    fun version25To33AddsSoftDeleteColumnsAndPreservesTransactions() {
        helper.createDatabase(testDb, 25).apply {
            execSQL(
                "INSERT INTO transactions (type, value, date, comment) " +
                    "VALUES ('SPENT', '42.00', 1700000000000, 'kept')",
            )
            close()
        }

        // Starts at 25 (the newest committed schema) and validates against the current
        // schema: only the current version is exported, so intermediate JSONs may not exist.
        helper.runMigrationsAndValidate(testDb, 33, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query(
                "SELECT value, comment, is_deleted, deleted_at FROM transactions",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.count)
                assertEquals("42.00", cursor.getString(0))
                assertEquals("kept", cursor.getString(1))
                assertEquals(0, cursor.getInt(2))
                assertTrue(cursor.isNull(3))
            }
            close()
        }
    }

    @Test
    fun version25To33AddsRuleTablesAndKeepsTransactions() {
        helper.createDatabase(testDb, 25).apply {
            execSQL(
                "INSERT INTO transactions (type, value, date, comment) " +
                    "VALUES ('SPENT', '12.00', 1700000000000, 'kept')",
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 33, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT COUNT(*) FROM rules").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            query("SELECT COUNT(*) FROM rule_applications").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            query("SELECT value, comment FROM transactions").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("12.00", cursor.getString(0))
                assertEquals("kept", cursor.getString(1))
            }
            // Column defaults are what the engine relies on for fresh rows.
            execSQL(
                "INSERT INTO rules (name, conditions_json, actions_json, created_at, updated_at) " +
                    "VALUES ('Rent', '[]', '[]', 1, 1)",
            )
            query("SELECT name, priority, is_active, is_template FROM rules").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Rent", cursor.getString(0))
                assertEquals(100, cursor.getInt(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals(0, cursor.getInt(3))
            }
            close()
        }
    }

    @Test
    fun version25To33AddsMerchantLearningAndKeepsTransactions() {
        // Starts at 25 (the newest committed schema) so the whole chain through the
        // current version runs and the final schema is validated. Retargeted from 29
        // when F12 moved DB_VERSION to 30, then to 31 when F13 added category provenance:
        // only the current schema is exported, so older intermediate JSONs don't exist.
        helper.createDatabase(testDb, 25).apply {
            execSQL(
                "INSERT INTO transactions (type, value, date, comment) " +
                    "VALUES ('SPENT', '10.00', 1, 'Starbucks')",
            )
            execSQL(
                "INSERT INTO budget_periods (budget, start_date, finish_date, currency_code, total_spent) " +
                    "VALUES ('0', 1, 2, '', '0')",
            )
            execSQL(
                "INSERT INTO archived_transactions (period_id, type, value, date, comment) " +
                    "VALUES (1, 'SPENT', '5.00', 1, 'coffee')",
            )
            execSQL("INSERT INTO saved_categories (name) VALUES ('coffee')")
            close()
        }

        helper.runMigrationsAndValidate(testDb, 33, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT comment, category_locked, category_source FROM transactions").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Starbucks", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
                // Legacy rows have unknown provenance, never a fake user choice.
                assertTrue(cursor.isNull(2))
            }
            query(
                "SELECT comment, category_locked, category_source FROM archived_transactions",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("coffee", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
                assertTrue(cursor.isNull(2))
            }
            query("SELECT name, seed_name FROM saved_categories").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("coffee", cursor.getString(0))
                assertEquals("", cursor.getString(1))
            }
            query("SELECT COUNT(*) FROM merchant_rules").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            query("SELECT COUNT(*) FROM category_keyword_rules").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            // The unique pattern index and the column defaults are what the DAO relies on.
            execSQL(
                "INSERT INTO merchant_rules " +
                    "(pattern, category, locked_by_user, source, hit_count, created_at, updated_at) " +
                    "VALUES ('starbucks', 'FOOD', 1, 'USER', 0, 1, 1)",
            )
            query("SELECT pattern, category, locked_by_user, source FROM merchant_rules").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("starbucks", cursor.getString(0))
                assertEquals("FOOD", cursor.getString(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals("USER", cursor.getString(3))
            }
            close()
        }
    }

    @Test
    fun version25To33AddsRecurringLifecycleColumnsAndKeepsTemplates() {
        helper.createDatabase(testDb, 25).apply {
            execSQL(
                "INSERT INTO recurring_templates (amount, comment, day_of_month, enabled) " +
                    "VALUES ('499.00', 'Gym', 5, 1)",
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 33, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query(
                "SELECT amount, comment, day_of_month, enabled, cadence, anchor_date, " +
                    "next_payment_date, last_paid_date, state, source, mandate_key, category " +
                    "FROM recurring_templates",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.count)
                assertEquals("499.00", cursor.getString(0))
                assertEquals("Gym", cursor.getString(1))
                assertEquals(5, cursor.getInt(2))
                assertEquals(1, cursor.getInt(3))
                // Legacy rows stay monthly, active and manual; dates remain null until
                // the lazy derivation runs.
                assertEquals("MONTHLY", cursor.getString(4))
                assertTrue(cursor.isNull(5))
                assertTrue(cursor.isNull(6))
                assertTrue(cursor.isNull(7))
                assertEquals("ACTIVE", cursor.getString(8))
                assertEquals("MANUAL", cursor.getString(9))
                assertTrue(cursor.isNull(10))
                assertTrue(cursor.isNull(11))
            }
            // The (state, next_payment_date) index is still part of the current schema.
            query("PRAGMA index_list('recurring_templates')").use { cursor ->
                val names = mutableListOf<String>()
                while (cursor.moveToNext()) names += cursor.getString(1)
                assertTrue(names.contains("index_recurring_templates_state_next_payment_date"))
            }
            close()
        }
    }

    @Test
    fun version25To33DefaultsBudgetPeriodScope() {
        helper.createDatabase(testDb, 25).apply {
            execSQL(
                "INSERT INTO budget_periods " +
                    "(budget, start_date, finish_date, actual_finish_date, currency_code, total_spent, is_imported) " +
                    "VALUES ('1000.00', 1, 2, NULL, 'INR', '500.00', 0)",
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 33, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query(
                "SELECT period_type, track_type, budget_type, account_ids, paused FROM budget_periods",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.count)
                assertEquals("CUSTOM", cursor.getString(0))
                assertEquals("ALL", cursor.getString(1))
                assertEquals("EXPENSE", cursor.getString(2))
                assertEquals("", cursor.getString(3))
                assertEquals(0, cursor.getInt(4))
            }
            query("PRAGMA index_list('budget_periods')").use { cursor ->
                val names = mutableListOf<String>()
                while (cursor.moveToNext()) names += cursor.getString(1)
                assertTrue(names.contains("index_budget_periods_start_date"))
            }
            close()
        }
    }

    @Test
    fun debtsAssetsStatusesAndSavedFiltersDefaultForLegacyRows() {
        helper.createDatabase(testDb, 37).apply {
            execSQL(
                "INSERT INTO transactions (type, value, date, comment) " +
                    "VALUES ('SPENT', '10.00', 1, 'Legacy')",
            )
            execSQL(
                "INSERT INTO recurring_templates (amount, comment, day_of_month, enabled, id) " +
                    "VALUES ('5.00', 'Rent', 1, 1, 1)",
            )
            close()
        }

        helper.runMigrationsAndValidate(testDb, 38, true, *DatabaseModule.MANUAL_MIGRATIONS).apply {
            query("SELECT comment, status, debt_id FROM transactions").use {
                assertTrue(it.moveToFirst())
                assertEquals("Legacy", it.getString(0))
                assertTrue(it.isNull(1))
                assertTrue(it.isNull(2))
            }
            query("SELECT end_mode, end_date, remaining_count FROM recurring_templates WHERE id = 1").use {
                assertTrue(it.moveToFirst())
                assertEquals("NEVER", it.getString(0))
                assertTrue(it.isNull(1))
                assertTrue(it.isNull(2))
            }
            query("SELECT name FROM sqlite_master WHERE type='table' AND name IN ('debts','assets','asset_valuations','saved_transaction_filters') ORDER BY name").use {
                val names = mutableListOf<String>()
                while (it.moveToNext()) names += it.getString(0)
                assertEquals(listOf("asset_valuations", "assets", "debts", "saved_transaction_filters"), names)
            }
            close()
        }
    }
}
