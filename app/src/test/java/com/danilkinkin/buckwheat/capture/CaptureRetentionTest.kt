package com.danilkinkin.buckwheat.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureRetentionTest {

    private val now = 1_700_000_000_000L
    private val day = 24L * 60L * 60L * 1000L

    @Test
    fun cutoffDefaultsTo30Days() {
        assertEquals(now - 30 * day, CaptureRetention.cutoff(now))
    }

    @Test
    fun cutoffUsesTheConfiguredSetting() {
        assertEquals(now - 7 * day, CaptureRetention.cutoff(now, retentionDays = 7))
        assertEquals(now - 90 * day, CaptureRetention.cutoff(now, retentionDays = 90))
    }

    @Test
    fun cutoffNeverPrunesEverythingForANonPositiveSetting() {
        assertEquals(now - day, CaptureRetention.cutoff(now, retentionDays = 0))
        assertEquals(now - day, CaptureRetention.cutoff(now, retentionDays = -3))
    }
}
