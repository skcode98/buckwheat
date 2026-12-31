package com.danilkinkin.buckwheat.wealth

import android.app.Application
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class WealthVaultDeviceTest {
    @Test fun legacyRowsSurviveNativeEncryptionAndReopen() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // Only seed a disposable installation. Never replace an existing database.
        assumeTrue(app.packageName.endsWith(".wealthqa1231"))
        val live = app.getDatabasePath("wealth.db")
        val stage = app.getDatabasePath("wealth.migrating")
        check(!live.exists() && !stage.exists())
        val row = Entry(YearMonth.of(2026, 12), Group.HOME, name = "Fixture", actual = 500)
        val original = WealthStore(wealthHelper(app, live.name, FrameworkSQLiteOpenHelperFactory()), Unit)
            .use { it.transact(Change.Save(row)) }
        assertEquals(500L, original.rows.single().actual)
        assertTrue(isLegacyWealth(live, stage))
        val migrated = withWealth(app) { it.transact(null) }
        assertEquals(original.rows, migrated.rows)
        assertEquals(original.history, migrated.history)
        assertTrue(live.isFile)
        assertFalse(isLegacyWealth(live, stage))
        assertFalse(stage.exists())
        val reopened = withWealth(app) { it.transact(null) }
        assertEquals(original.rows, reopened.rows)
        assertEquals(original.history, reopened.history)
    }
}
