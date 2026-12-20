package com.danilkinkin.buckwheat.data.db

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DatabaseRecoveryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun databaseWithSidecars(dir: File): File {
        val database = File(dir, "buckwheat-db").apply { writeText("main") }
        File(dir, "buckwheat-db-wal").writeText("wal")
        File(dir, "buckwheat-db-shm").writeText("shm")
        return database
    }

    @Test
    fun renameMovesDatabaseAndSidecarsAsideWithoutDeletingContent() {
        val dir = temporaryFolder.newFolder()
        val database = databaseWithSidecars(dir)

        val renamed = DatabaseRecovery.renameUnreadable(database, 1234L)

        assertNotNull(renamed)
        val recovered = renamed!!
        assertFalse(database.exists())
        assertFalse(File(dir, "buckwheat-db-wal").exists())
        assertFalse(File(dir, "buckwheat-db-shm").exists())

        assertEquals("buckwheat-db.unreadable-1234", recovered.database.name)
        assertEquals("main", recovered.database.readText())
        assertEquals("wal", File(recovered.database.path + "-wal").readText())
        assertEquals("shm", File(recovered.database.path + "-shm").readText())
        assertEquals(2, recovered.sidecars.size)
    }

    @Test
    fun renameSkipsMissingSidecars() {
        val dir = temporaryFolder.newFolder()
        val database = File(dir, "buckwheat-db").apply { writeText("main") }

        val renamed = DatabaseRecovery.renameUnreadable(database, 42L)

        assertNotNull(renamed)
        val recovered = renamed!!
        assertEquals("main", recovered.database.readText())
        assertTrue(recovered.sidecars.isEmpty())
    }

    @Test
    fun renameDoesNotOverwriteAnEarlierUnreadableCopy() {
        val dir = temporaryFolder.newFolder()
        val database = databaseWithSidecars(dir)
        File(dir, "buckwheat-db.unreadable-1234").writeText("older copy")

        val renamed = DatabaseRecovery.renameUnreadable(database, 1234L)

        assertNotNull(renamed)
        val recovered = renamed!!
        assertEquals("buckwheat-db.unreadable-1234-1", recovered.database.name)
        assertEquals("older copy", File(dir, "buckwheat-db.unreadable-1234").readText())
        assertEquals("main", recovered.database.readText())
    }

    @Test
    fun renameMissingDatabaseReturnsNull() {
        val dir = temporaryFolder.newFolder()
        assertNull(DatabaseRecovery.renameUnreadable(File(dir, "buckwheat-db"), 1L))
    }
}
