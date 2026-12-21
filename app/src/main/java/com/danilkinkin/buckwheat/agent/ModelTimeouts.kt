package com.danilkinkin.buckwheat.agent

// FR-7: answer timeouts scale with the loaded model instead of the fixed 180 s.
// Base 120 s covers prompt assembly and tool work; every started GB of weights
// adds 60 s. At ~1 GB (the 0.8B baseline) this is exactly the old 180 s, so small
// models do not regress, while 1.5-2B models get room to finish. Background work
// doubles the budget. Classification and retry keep their own shorter caps.
object ModelTimeouts {
    const val BASE_MS = 120_000L
    const val PER_GB_MS = 60_000L
    const val BACKGROUND_MULTIPLIER = 2L
    private const val BYTES_PER_GB = 1_000_000_000L

    // Started gigabytes, at least one: 486 MB -> 1, 1.44 GB -> 2.
    fun weightsGb(sizeBytes: Long): Int =
        ((sizeBytes.coerceAtLeast(0L) + BYTES_PER_GB - 1) / BYTES_PER_GB)
            .toInt()
            .coerceAtLeast(1)

    fun mainTimeoutMs(sizeBytes: Long, background: Boolean = false): Long {
        val ms = BASE_MS + PER_GB_MS * weightsGb(sizeBytes)
        return if (background) ms * BACKGROUND_MULTIPLIER else ms
    }
}
