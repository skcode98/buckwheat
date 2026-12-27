package com.danilkinkin.buckwheat.agent.settings

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownLiteTest {

    @Test
    fun boldMarkersBecomeBoldSpanWithoutAsterisks() {
        val rendered = renderMarkdownLite("Your money went to **SHOPPING** (1,000 INR).")

        assertEquals("Your money went to SHOPPING (1,000 INR).", rendered.text)
        val bold = rendered.spanStyles.firstOrNull { it.item.fontWeight == FontWeight.Bold }
        assertTrue(bold != null)
        assertEquals("SHOPPING", rendered.text.substring(bold!!.start, bold.end))
    }

    @Test
    fun italicAndCodeSpansRender() {
        val rendered = renderMarkdownLite("Use *Food* and `250` here")

        assertEquals("Use Food and 250 here", rendered.text)
        assertTrue(rendered.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(rendered.spanStyles.any { it.item.fontFamily != null })
    }

    @Test
    fun unmatchedMarkersStayLiteral() {
        val rendered = renderMarkdownLite("2 ** 3 and a * b")

        assertEquals("2 ** 3 and a * b", rendered.text)
    }

    @Test
    fun dashListMarkersBecomeBullets() {
        val rendered = renderMarkdownLite("- one\n- two")

        assertEquals("• one\n• two", rendered.text)
    }

    @Test
    fun plainTextStripsMarkersAndKeepsBullets() {
        assertEquals(
            "Total: 1,690 and Food 250\n• one",
            plainMarkdownLite("**Total:** 1,690 and *Food* `250`\n- one"),
        )
        assertEquals("2 ** 3 and a * b", plainMarkdownLite("2 ** 3 and a * b"))
    }

    @Test
    fun linkRangesFindsHttpLinks() {
        val text = "See https://example.com/a?b=1 and http://x.y for details"

        val ranges = linkRanges(text)

        assertEquals(2, ranges.size)
        assertEquals("https://example.com/a?b=1", text.substring(ranges[0]))
        assertEquals("http://x.y", text.substring(ranges[1]))
    }

    @Test
    fun linkRangesIgnoresTextWithoutLinks() {
        assertTrue(linkRanges("no links here, just 100 INR").isEmpty())
    }
}
