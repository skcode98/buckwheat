package com.danilkinkin.buckwheat.agent.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Unloads a model after a period with no activity (FR-6). Every sign of activity
// restarts the timer; when the timer fires while a generation is still running it
// waits another full period instead of unloading under it. A timeout <= 0 disables
// the timer.
//
// Kept separate from LocalLlmEngine so the timing logic is testable on the JVM
// with virtual time (kotlinx-coroutines-test) and no native engine.
class IdleModelUnload(
    private val scope: CoroutineScope,
    idleTimeoutMs: Long,
    private val isBusy: () -> Boolean,
    private val onIdle: suspend () -> Unit,
) {
    // Mutable so the idle period stays configurable at runtime.
    @Volatile
    var idleTimeoutMs: Long = idleTimeoutMs

    private val lock = Any()
    private var job: Job? = null

    // Call on load success, generation start/end and any explicit engine use.
    fun markActivity() {
        synchronized(lock) {
            job?.cancel()
            job = scope.launch {
                while (true) {
                    val timeout = idleTimeoutMs
                    if (timeout <= 0L) return@launch
                    delay(timeout)
                    if (!isBusy()) {
                        onIdle()
                        return@launch
                    }
                }
            }
        }
    }

    // Call on explicit unload/shutdown so a pending timer cannot fire afterwards.
    fun cancel() {
        synchronized(lock) {
            job?.cancel()
            job = null
        }
    }
}
