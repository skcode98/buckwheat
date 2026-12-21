package com.danilkinkin.buckwheat.base

import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.withSheetOnTop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetStackTest {

    @Test
    fun `position follows the open order`() {
        val open = listOf("settings", "accounts", "accountDetail")

        assertEquals(SheetStackPosition(depth = 0, isTopmost = false), sheetStackPosition(open, "settings"))
        assertEquals(SheetStackPosition(depth = 1, isTopmost = false), sheetStackPosition(open, "accounts"))
        assertEquals(SheetStackPosition(depth = 2, isTopmost = true), sheetStackPosition(open, "accountDetail"))
    }

    @Test
    fun `closed sheet keeps its last depth while animating out`() {
        val position = sheetStackPosition(
            openSheets = listOf("settings"),
            name = "accounts",
            lastKnownDepth = 1,
        )

        assertEquals(1, position.depth)
        assertFalse(position.isTopmost)
    }

    @Test
    fun `reopening a sheet moves it to the top of the stack`() {
        val settings = PathState("settings")
        val chat = PathState("chat")
        val localAi = PathState("localAi")

        var stack = emptyMap<String, PathState>()
        stack = stack.withSheetOnTop(settings)
        stack = stack.withSheetOnTop(chat)
        stack = stack.withSheetOnTop(localAi)
        stack = stack.withSheetOnTop(chat)

        assertEquals(listOf("settings", "localAi", "chat"), stack.keys.toList())
        assertTrue(sheetStackPosition(stack.keys, "chat").isTopmost)
        assertEquals(2, sheetStackPosition(stack.keys, "chat").depth)
    }
}
