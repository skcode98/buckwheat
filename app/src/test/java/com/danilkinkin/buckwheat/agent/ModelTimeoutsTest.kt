package com.danilkinkin.buckwheat.agent

import com.danilkinkin.buckwheat.agent.model.ModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelTimeoutsTest {

    @Test
    fun baselineKeepsTheOld180Seconds() {
        // 0.8B / ~486 MB -> one started GB -> exactly the previous fixed cap.
        assertEquals(1, ModelTimeouts.weightsGb(ModelCatalog.qwen.sizeBytes))
        assertEquals(180_000L, ModelTimeouts.mainTimeoutMs(ModelCatalog.qwen.sizeBytes))
    }

    @Test
    fun largerModelsGetMoreTime() {
        assertEquals(2, ModelTimeouts.weightsGb(ModelCatalog.lfm3.sizeBytes))
        assertEquals(240_000L, ModelTimeouts.mainTimeoutMs(ModelCatalog.lfm3.sizeBytes))
        assertEquals(240_000L, ModelTimeouts.mainTimeoutMs(ModelCatalog.qwen25.sizeBytes))
        assertEquals(300_000L, ModelTimeouts.mainTimeoutMs(2_480_000_000L))
    }

    @Test
    fun backgroundDoublesTheBudget() {
        assertEquals(
            360_000L,
            ModelTimeouts.mainTimeoutMs(ModelCatalog.qwen.sizeBytes, background = true),
        )
    }

    @Test
    fun emptyOrTinySizeStillScalesToTheBaseline() {
        assertEquals(1, ModelTimeouts.weightsGb(0))
        assertEquals(180_000L, ModelTimeouts.mainTimeoutMs(0))
    }

    @Test
    fun startedGigabytesRoundUp() {
        assertEquals(1, ModelTimeouts.weightsGb(1))
        assertEquals(2, ModelTimeouts.weightsGb(1_000_000_001))
        assertEquals(3, ModelTimeouts.weightsGb(2_000_000_001))
    }
}
