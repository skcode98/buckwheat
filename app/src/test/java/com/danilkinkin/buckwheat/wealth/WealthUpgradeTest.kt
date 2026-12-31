package com.danilkinkin.buckwheat.wealth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WealthUpgradeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val month = YearMonth.of(2026, 12)

    @Test fun versionThreeUpgradeKeepsLinkedHistoryRestorable() {
        app.openOrCreateDatabase("wealth.db", 0, null).use { db ->
            db.execSQL("""CREATE TABLE entries (id INTEGER PRIMARY KEY AUTOINCREMENT,
                origin INTEGER, period TEXT, kind TEXT, title TEXT, owner TEXT, planned INTEGER,
                actual INTEGER, balance INTEGER, basis INTEGER, day INTEGER, deadline TEXT, months INTEGER,
                account INTEGER, destination INTEGER)""")
            db.execSQL("CREATE TABLE closed (period TEXT PRIMARY KEY)")
            db.execSQL("INSERT INTO entries VALUES (1,0,'2026-12','ACCOUNT','Cash','',0,0,500,0,0,NULL,0,0,0)")
            db.execSQL("INSERT INTO entries VALUES (2,0,'2026-12','LOAN','EMI','',100,0,5000,0,1,NULL,50,1,0)")
            db.execSQL("CREATE TABLE checkpoints (id INTEGER PRIMARY KEY AUTOINCREMENT, period TEXT, created INTEGER, backup INTEGER, size INTEGER)")
            db.execSQL("INSERT INTO checkpoints VALUES (1,'2026-12',123,1,2)")
            db.execSQL("CREATE TABLE snapshots AS SELECT 1 AS checkpoint, * FROM entries")
            db.version = 3
        }
        val factory = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory()
        migrateWealth(app, factory)
        WealthStore(app).use { store ->
            val old = store.transact(null)
            assertFalse(old.automatic)
            assertEquals(0, old.rows.last().statementDay)
            val card = old.rows.last().copy(statementDay = 20)
            val updated = store.transact(Change.Save(card))
            assertEquals(card, updated.rows.last())
            val restored = store.transact(Change.Restore(month, old.history.single().id))
            assertEquals(old.rows, restored.rows)
        }
    }

    @Test fun multipleYearsOfRecordsSurviveImportAndSingleMonthCorrection() {
        val records = List(2400) { index ->
            Entry(month.minusMonths((index / 40).toLong()), Group.HOME, id = index + 1L,
                name = "Expense $index", actual = 100)
        }
        WealthStore(app).use { store ->
            val book = store.importEmpty(Book(records))
            val edited = store.transact(Change.Save(records.first().copy(actual = 50)))
            assertEquals(2400, edited.rows.size)
            assertEquals(239950L, edited.rows.sumOf { it.actual })
            assertEquals(book.rows, store.transact(Change.Restore(month, edited.history.first().id)).rows)
        }
    }
}
