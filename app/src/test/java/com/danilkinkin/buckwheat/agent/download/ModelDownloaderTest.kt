package com.danilkinkin.buckwheat.agent.download

import androidx.work.WorkInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelDownloaderTest {
    @Test
    fun directRetryOnlyForUnexplainedWorkerFailure() {
        assertTrue(needsDirectRetry(WorkInfo.State.FAILED, null))
        assertTrue(needsDirectRetry(WorkInfo.State.FAILED, " "))
        assertFalse(needsDirectRetry(WorkInfo.State.FAILED, "Not enough storage"))
        assertFalse(needsDirectRetry(WorkInfo.State.FAILED, "HTTP 403"))
        assertFalse(needsDirectRetry(WorkInfo.State.CANCELLED, null))
        assertFalse(needsDirectRetry(WorkInfo.State.SUCCEEDED, null))
        assertFalse(needsDirectRetry(WorkInfo.State.ENQUEUED, null))
    }

    @Test
    fun progressReportsWholePercentChangesInsteadOfEveryRead() {
        val ticks = mutableListOf<Float>()
        val publish = downloadProgress { ticks.add(it) }
        for (index in 0..10000) publish(index / 10000f)
        publish(1f)
        assertEquals(101, ticks.size)
        assertEquals(0f, ticks.first())
        assertEquals(1f, ticks.last())
    }

    @Test
    fun partMetaRoundTrip() {
        val meta = PartMeta("https://example.com/model.litertlm", "\"abc\"", "Mon, 01 Jan 2024 00:00:00 GMT")
        assertEquals(meta, ModelDownloader.decodePartMeta(ModelDownloader.encodePartMeta(meta)))
    }

    @Test
    fun partMetaMissingValidatorsBecomeNull() {
        val meta = ModelDownloader.decodePartMeta("https://example.com/m\n\n")
        assertEquals("https://example.com/m", meta?.url)
        assertNull(meta?.etag)
        assertNull(meta?.lastModified)
    }

    @Test
    fun partMetaMalformedReturnsNull() {
        assertNull(ModelDownloader.decodePartMeta(null))
        assertNull(ModelDownloader.decodePartMeta(""))
        assertNull(ModelDownloader.decodePartMeta("\n\n"))
    }

    @Test
    fun gatedHttpCodesFailFastWithInstructions() {
        // Ungated models (Qwen) succeed anonymously; gated models fail fast with instructions.
        for (code in listOf(401, 403)) {
            val failure = ModelDownloader.httpFailure(code)
            assertFalse("HTTP $code must not retry", failure.retryable)
            assertTrue(failure.message.contains("gated"))
        }
    }

    @Test
    fun notFoundFailsFast() {
        val failure = ModelDownloader.httpFailure(404)
        assertFalse(failure.retryable)
        assertTrue(failure.message.contains("404"))
    }

    @Test
    fun serverErrorsAreRetryable() {
        for (code in listOf(500, 502, 503)) {
            assertTrue("HTTP $code should retry", ModelDownloader.httpFailure(code).retryable)
        }
        assertFalse(ModelDownloader.httpFailure(400).retryable)
    }
}
