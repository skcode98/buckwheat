package com.danilkinkin.buckwheat.wealth

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WealthPublicationTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun onlyAnEmptyDirectoryAllowsFirstRun() {
        val live = folder.root.resolve("wealth.db")
        val stage = folder.root.resolve("wealth.migrating")
        assertFalse(isLegacyWealth(live, stage))
        for (name in listOf("wealth.db-wal", "wealth.db-shm", "wealth.db-journal",
            "wealth.migrating", "wealth.migrating-wal", "wealth.migrating-shm", "wealth.migrating-journal")) {
            val dir = folder.newFolder()
            val orphan = dir.resolve(name).apply { writeText("recoverable") }
            assertThrows(IllegalStateException::class.java) {
                isLegacyWealth(dir.resolve(live.name), dir.resolve(stage.name))
            }
            assertEquals("recoverable", orphan.readText())
        }
    }

    @Test fun truncatedHeaderCannotBeMistakenForAnEncryptedDatabase() {
        val live = folder.newFile("wealth.db")
        val stage = folder.root.resolve("wealth.migrating")
        val header = "SQLite format 3\u0000".toByteArray()
        for (size in header.indices) {
            live.writeBytes(header.copyOf(size))
            assertThrows(IllegalStateException::class.java) { isLegacyWealth(live, stage) }
        }
        live.writeBytes(header)
        assertTrue(isLegacyWealth(live, stage))
        live.writeBytes(ByteArray(16) { 42 })
        assertFalse(isLegacyWealth(live, stage))
    }

    @Test fun replacesExistingFileAfterVerification() {
        val live = folder.newFile("wealth.db").apply { writeText("old") }
        val stage = folder.newFile("wealth.migrating").apply { writeText("verified") }
        publishWealth(stage, live)
        assertEquals("verified", live.readText())
        assertFalse(stage.exists())
    }

    @Test fun interruptedCopyOrPendingJournalPreservesOriginal() {
        val live = folder.newFile("wealth.db").apply { writeText("original") }
        val stage = folder.newFile("wealth.migrating")
        assertTrue(runCatching { publishWealth(stage, live) }.isFailure)
        stage.writeText("copy")
        folder.newFile("wealth.db-wal")
        assertTrue(runCatching { publishWealth(stage, live) }.isFailure)
        assertEquals("original", live.readText())
        assertEquals("copy", stage.readText())
    }

    @Test fun orphanedStageCannotBecomeLiveWithoutSourceComparison() {
        val stage = folder.newFile("wealth.migrating").apply { writeText("orphan") }
        val live = folder.root.resolve("wealth.db")
        assertTrue(runCatching { publishWealth(stage, live) }.isFailure)
        assertFalse(live.exists())
        assertEquals("orphan", stage.readText())
    }
}
