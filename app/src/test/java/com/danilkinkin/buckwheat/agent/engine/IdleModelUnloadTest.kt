package com.danilkinkin.buckwheat.agent.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

// FR-16: idle unload timing on virtual time, no emulator or native engine.
@OptIn(ExperimentalCoroutinesApi::class)
class IdleModelUnloadTest {

    @Test
    fun unloadsAfterTheIdlePeriod() = runTest {
        var unloaded = 0
        val idle = IdleModelUnload(this, 3_000L, { false }) { unloaded++ }
        idle.markActivity()
        advanceTimeBy(2_999L)
        runCurrent()
        assertEquals(0, unloaded)
        advanceTimeBy(1L)
        runCurrent()
        assertEquals(1, unloaded)
    }

    @Test
    fun activityRestartsTheTimer() = runTest {
        var unloaded = 0
        val idle = IdleModelUnload(this, 3_000L, { false }) { unloaded++ }
        idle.markActivity()
        advanceTimeBy(2_000L)
        runCurrent()
        idle.markActivity()
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(0, unloaded)
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(1, unloaded)
    }

    @Test
    fun busyGenerationDelaysInsteadOfUnloadingUnderIt() = runTest {
        var busy = true
        var unloaded = 0
        val idle = IdleModelUnload(this, 1_000L, { busy }) { unloaded++ }
        idle.markActivity()
        advanceTimeBy(3_500L)
        runCurrent()
        assertEquals(0, unloaded)
        busy = false
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(1, unloaded)
    }

    @Test
    fun cancelStopsAPendingUnload() = runTest {
        var unloaded = 0
        val idle = IdleModelUnload(this, 1_000L, { false }) { unloaded++ }
        idle.markActivity()
        idle.cancel()
        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(0, unloaded)
    }

    @Test
    fun nonPositiveTimeoutDisablesTheTimer() = runTest {
        var unloaded = 0
        val idle = IdleModelUnload(this, 0L, { false }) { unloaded++ }
        idle.markActivity()
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(0, unloaded)
    }
}
