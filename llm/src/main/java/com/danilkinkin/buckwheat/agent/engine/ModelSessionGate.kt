package com.danilkinkin.buckwheat.agent.engine

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Native engine initialization, conversation lifetime and shutdown must never
// overlap. Check the selected model after acquiring the slot, not before waiting.
class ModelSessionGate {
    private val slot = Mutex()

    suspend fun <T> exclusive(block: suspend () -> T): T = slot.withLock { block() }

    suspend fun <T> generate(
        expectedModelId: String?,
        loadedModelId: () -> String?,
        block: suspend () -> T,
    ): T = exclusive {
        check(expectedModelId != null && expectedModelId == loadedModelId()) {
            "Local model changed before generation"
        }
        block()
    }
}
