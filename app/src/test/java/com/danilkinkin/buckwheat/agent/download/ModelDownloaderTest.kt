package com.danilkinkin.buckwheat.agent.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelDownloaderTest {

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
        // Gemma on Hugging Face answers 401 to anonymous downloads: retrying can never
        // succeed without a token, and the user must be told about the token option.
        for (code in listOf(401, 403)) {
            val failure = ModelDownloader.httpFailure(code)
            assertFalse("HTTP $code must not retry", failure.retryable)
            assertTrue(failure.message.contains("token"))
        }
    }

    @Test
    fun authorizationHeaderOnlyForRealTokens() {
        assertNull(ModelDownloader.authorizationHeader(null))
        assertNull(ModelDownloader.authorizationHeader("   "))
        assertEquals("Bearer hf_abc123", ModelDownloader.authorizationHeader(" hf_abc123 "))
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
