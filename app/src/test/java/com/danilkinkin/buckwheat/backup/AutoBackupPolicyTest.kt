package com.danilkinkin.buckwheat.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class AutoBackupPolicyTest {
    private val now = Instant.parse("2026-06-30T12:00:00Z")

    @Test
    fun `due immediately without last backup and after interval`() {
        assertTrue(AutoBackupPolicy.isDue(null, now, AutoBackupFrequency.WEEKLY))
        assertFalse(
            AutoBackupPolicy.isDue(now.minus(Duration.ofDays(6)), now, AutoBackupFrequency.WEEKLY),
        )
        assertTrue(
            AutoBackupPolicy.isDue(now.minus(Duration.ofDays(7)), now, AutoBackupFrequency.WEEKLY),
        )
        assertTrue(
            AutoBackupPolicy.isDue(now.plusSeconds(1), now, AutoBackupFrequency.MONTHLY),
        )
    }

    @Test
    fun `file name round trips and only own files match`() {
        val name = AutoBackupPolicy.fileName(now, ZoneOffset.UTC)
        assertEquals("buckwheat_autobackup_20260630_120000.json", name)
        assertTrue(AutoBackupPolicy.isOwnFile(name))
        assertFalse(AutoBackupPolicy.isOwnFile("buckwheat_autobackup_latest.json"))
        assertFalse(AutoBackupPolicy.isOwnFile("other_autobackup_20260630_120000.json"))
    }

    @Test
    fun `rotation keeps newest matching files and never foreign`() {
        val mine = listOf(
            "buckwheat_autobackup_20260101_000000.json",
            "buckwheat_autobackup_20260601_000000.json",
            "buckwheat_autobackup_20260301_000000.json",
            "buckwheat_autobackup_20260401_000000.json",
        )
        val all = mine + listOf("manual.json", "buckwheat_autobackup_20200101_000000.json.bak")
        val remove = AutoBackupPolicy.backupsToDelete(all, 2)
        assertEquals(
            listOf(
                "buckwheat_autobackup_20260301_000000.json",
                "buckwheat_autobackup_20260101_000000.json",
            ),
            remove,
        )
    }

    @Test
    fun `keep is clamped to at least one`() {
        val files = listOf(
            "buckwheat_autobackup_20260101_000000.json",
            "buckwheat_autobackup_20260201_000000.json",
        )
        assertEquals(listOf("buckwheat_autobackup_20260101_000000.json"), AutoBackupPolicy.backupsToDelete(files, 0))
    }

    @Test
    fun `reminder respects accounts sample size threshold and snooze`() {
        assertFalse(AutoBackupPolicy.needsBackupReminder(100, 0, false, null, now))
        assertFalse(AutoBackupPolicy.needsBackupReminder(0, 0, true, null, now))
        assertEquals(49, AutoBackupPolicy.changesSinceBackup(49, 0))
        assertFalse(AutoBackupPolicy.needsBackupReminder(49, 0, true, null, now))
        assertTrue(AutoBackupPolicy.needsBackupReminder(50, 0, true, null, now))
        assertTrue(AutoBackupPolicy.needsBackupReminder(10, 60, true, null, now))
        assertFalse(
            AutoBackupPolicy.needsBackupReminder(50, 0, true, now.plusSeconds(1), now),
        )
        assertTrue(
            AutoBackupPolicy.needsBackupReminder(50, 0, true, now.minusSeconds(1), now),
        )
    }

    @Test
    fun `rotation deletes nothing before successful write`() {
        val files = listOf(
            "buckwheat_autobackup_20260101_000000.json",
            "buckwheat_autobackup_20260201_000000.json",
        )
        var deleted = false
        val result = AutoBackupPolicy.rotateAfterWrite(files, 1, write = { false }, delete = { deleted = true; true })
        assertTrue(result.isEmpty())
        assertFalse(deleted)
    }
}
