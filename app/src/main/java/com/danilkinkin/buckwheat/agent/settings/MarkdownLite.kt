package com.danilkinkin.buckwheat.agent.settings

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

// Display-only markdown-lite for model replies: **bold**, *italic*, `code`, and
// "- " list markers become "• ". The stored message text is untouched (the number
// guard already validated the raw text before it was saved).
internal fun renderMarkdownLite(text: String): AnnotatedString {
    val builder = AnnotatedString.Builder()
    var i = 0
    while (i < text.length) {
        val atLineStart = i == 0 || text[i - 1] == '\n'
        when {
            atLineStart && text.startsWith("- ", i) -> {
                builder.append("• ")
                i += 2
            }

            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    builder.pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    builder.append(text.substring(i + 2, end))
                    builder.pop()
                    i = end + 2
                } else {
                    builder.append("**")
                    i += 2
                }
            }

            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    builder.pushStyle(SpanStyle(fontFamily = FontFamily.Monospace))
                    builder.append(text.substring(i + 1, end))
                    builder.pop()
                    i = end + 1
                } else {
                    builder.append('`')
                    i += 1
                }
            }

            text[i] == '*' -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1) {
                    builder.pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    builder.append(text.substring(i + 1, end))
                    builder.pop()
                    i = end + 1
                } else {
                    builder.append('*')
                    i += 1
                }
            }

            else -> {
                builder.append(text[i])
                i += 1
            }
        }
    }
    return builder.toAnnotatedString()
}

// Plain-text twin for surfaces that cannot show spans (notifications): same
// stripping/bullet rules as the chat renderer, unmatched markers stay literal.
internal fun plainMarkdownLite(text: String): String = renderMarkdownLite(text).text

private val URL_REGEX = Regex("""https?://[^\s<>"']+""")

// Character ranges of http(s) links in already-rendered text, so the caller can
// style them and route taps by offset. Pure, no side effects.
internal fun linkRanges(text: String): List<IntRange> =
    URL_REGEX.findAll(text).map { it.range }.toList()
