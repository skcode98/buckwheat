package com.danilkinkin.buckwheat.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupModeTest {

    @Test
    fun missingOrBlankValueDefaultsToFull() {
        assertEquals(BackupMode.FULL, BackupMode.parse(null))
        assertEquals(BackupMode.FULL, BackupMode.parse(""))
        assertEquals(BackupMode.FULL, BackupMode.parse("   "))
    }

    @Test
    fun unknownValueFallsBackToFull() {
        assertEquals(BackupMode.FULL, BackupMode.parse("PARTIAL"))
        assertEquals(BackupMode.FULL, BackupMode.parse("MASK"))
        assertEquals(BackupMode.FULL, BackupMode.parse("123"))
    }

    @Test
    fun parsesEveryStoredValue() {
        BackupMode.entries.forEach { mode ->
            assertEquals(mode, BackupMode.parse(mode.name))
        }
    }

    @Test
    fun parseToleratesCaseAndWhitespace() {
        assertEquals(BackupMode.MASKED, BackupMode.parse(" masked "))
        assertEquals(BackupMode.ANONYMOUS, BackupMode.parse("Anonymous"))
        assertEquals(BackupMode.FULL, BackupMode.parse("\tfull\n"))
    }

    @Test
    fun defaultIsFullBecauseThatIsWhatExportUsedBefore() {
        assertEquals(BackupMode.FULL, BackupMode.DEFAULT)
    }
}
