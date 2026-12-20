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
}
