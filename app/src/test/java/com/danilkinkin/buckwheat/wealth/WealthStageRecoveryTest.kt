package com.danilkinkin.buckwheat.wealth

import android.app.Application
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WealthStageRecoveryTest {
    @Test fun unsupportedSourcePreservesPreviousStage() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.openOrCreateDatabase("wealth.db", 0, null).use { it.version = 999 }
        val stage = app.getDatabasePath("wealth.migrating")
        stage.writeText("recoverable")
        assertTrue(runCatching { migrateWealth(app, FrameworkSQLiteOpenHelperFactory()) }.isFailure)
        assertEquals("recoverable", stage.readText())
    }
}
