package com.danilkinkin.buckwheat.agent.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
