package com.danilkinkin.buckwheat.agent.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ModelSessionGateTest {
    @Test fun unloadWaitsForGenerationCleanup() = runBlocking {
        val gate = ModelSessionGate()
        val events = mutableListOf<String>()
        val active = launch(start = CoroutineStart.UNDISPATCHED) {
            gate.generate("A", { "A" }) {
                try { CompletableDeferred<Unit>().await() } finally { events.add("closed") }
            }
        }
        val unload = launch(start = CoroutineStart.UNDISPATCHED) {
            gate.exclusive { events.add("unloaded") }
        }
        assertTrue(events.isEmpty())
        active.cancelAndJoin()
        unload.join()
        assertEquals(listOf("closed", "unloaded"), events)
    }

    @Test fun cancelledWaiterDoesNotStopActiveRequestAndReplacementIsRejected() = runBlocking {
        val gate = ModelSessionGate()
        gate.exclusive {
            val waiter = launch(start = CoroutineStart.UNDISPATCHED) {
                gate.generate("A", { "A" }) { fail("Cancelled request ran") }
            }
            waiter.cancelAndJoin()
        }
        val result = runCatching { gate.generate("A", { "B" }) { fail("Wrong model") } }
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }
}
