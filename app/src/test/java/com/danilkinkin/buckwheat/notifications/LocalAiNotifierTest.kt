package com.danilkinkin.buckwheat.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAiNotifierTest {

    @Test
    fun previewStripsMarkdownAndCollapsesWhitespace() {
        assertEquals(
            "Total spent: 1,000 INR",
            LocalAiNotifier.notificationPreview("**Total   spent:** 1,000 INR"),
        )
    }

    @Test
    fun longPreviewCutsAtWordBoundaryNotMidWord() {
        val text = "**Total spent:** " + "word ".repeat(60)
        val preview = LocalAiNotifier.notificationPreview(text)

        assertFalse(preview.contains('*'))
        assertTrue(preview.endsWith('…'))
        val body = preview.dropLast(1)
        assertTrue(body.length <= 160)
        assertTrue(body.endsWith("word"))
        // The cut lands on a space in the plain text, never inside a word/number.
        val plain = "Total spent: " + "word ".repeat(60).trimEnd()
        assertEquals(' ', plain[body.length])
    }

    @Test
    fun shortPreviewUnchanged() {
        assertEquals("Hello there", LocalAiNotifier.notificationPreview("Hello   there"))
    }
}
