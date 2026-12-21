package com.danilkinkin.buckwheat.base

/** Where a bottom sheet sits inside the currently open sheet stack. */
internal data class SheetStackPosition(
    val depth: Int,
    val isTopmost: Boolean,
)

/**
 * Resolves [name]'s position inside [openSheets] (oldest entry first).
 *
 * The depth drives drawing/pointer order ([depth] is applied as `zIndex`) and
 * [isTopmost] decides which sheet may consume system Back. [lastKnownDepth] is
 * used while a sheet animates out after it was already removed from the stack,
 * so the exit animation keeps running above its parent.
 */
internal fun sheetStackPosition(
    openSheets: Collection<String>,
    name: String,
    lastKnownDepth: Int = 0,
): SheetStackPosition {
    val index = openSheets.indexOf(name)
    return if (index >= 0) {
        SheetStackPosition(
            depth = index,
            isTopmost = index == openSheets.size - 1,
        )
    } else {
        SheetStackPosition(depth = lastKnownDepth, isTopmost = false)
    }
}
