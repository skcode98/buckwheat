package com.danilkinkin.buckwheat.editor

import androidx.compose.ui.unit.*
import com.danilkinkin.buckwheat.editor.tagging.DropdownMenuPositionProvider
import org.junit.Assert.assertEquals
import org.junit.Test

class EditorAlignmentTest {
    @Test
    fun suggestionsFollowTheTagFieldInsideTheFullWidthDismissLayer() {
        val window = IntSize(706, 1020)
        for (direction in LayoutDirection.entries) {
            val anchor = if (direction == LayoutDirection.Ltr) IntRect(333, 901, 682, 965)
                else IntRect(24, 901, 373, 965)
            var menu: IntRect? = null
            val provider = DropdownMenuPositionProvider(DpOffset(0.dp, 8.dp), Density(1.5f), 40.dp) { _, bounds ->
                menu = bounds
            }
            assertEquals(IntOffset(0, 60), provider.calculatePosition(anchor, window, direction, window))
            assertEquals(IntRect(anchor.left, 60, anchor.right, 889), menu)
        }
    }
}
