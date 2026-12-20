package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.di.CAPTURE_RETENTION_DEFAULT_DAYS
import com.danilkinkin.buckwheat.di.CAPTURE_RETENTION_OPTIONS_DAYS
import com.danilkinkin.buckwheat.di.normalizeCaptureRetentionDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureStatsTest {

    @Test
    fun mergedAndDiscardedStartUnavailable() {
        val stats = captureStats(parsed = 4)

        assertEquals(4, stats.parsed)
        assertNull(stats.merged)
        assertNull(stats.discarded)
    }

    @Test
    fun negativeCountsAreTreatedAsUnavailable() {
        val stats = captureStats(parsed = -3, merged = -1, discarded = 2)

        assertEquals(0, stats.parsed)
        assertNull(stats.merged)
        assertEquals(2, stats.discarded)
    }

    @Test
    fun statLabelFormatsOnlyRealCounts() {
        assertEquals("0", captureStatLabel(0))
        assertEquals("12", captureStatLabel(12))
        assertNull(captureStatLabel(null))
        assertNull(captureStatLabel(-1))
    }

    @Test
    fun retentionFallsBackToTheDefaultWindow() {
        assertEquals(CAPTURE_RETENTION_DEFAULT_DAYS, normalizeCaptureRetentionDays(null))
        assertEquals(CAPTURE_RETENTION_DEFAULT_DAYS, normalizeCaptureRetentionDays(0))
        assertEquals(CAPTURE_RETENTION_DEFAULT_DAYS, normalizeCaptureRetentionDays(365))
        CAPTURE_RETENTION_OPTIONS_DAYS.forEach { days ->
            assertEquals(days, normalizeCaptureRetentionDays(days))
        }
    }
}
