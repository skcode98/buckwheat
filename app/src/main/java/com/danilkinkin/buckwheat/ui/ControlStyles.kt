package com.danilkinkin.buckwheat.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp

internal data class ControlPalette(val fill: Color, val ink: Color, val stroke: Color? = null)

@Composable
internal fun ControlStyle.palette(icon: Boolean = false): ControlPalette {
    val colors = MaterialTheme.colorScheme
    return when (this) {
        ControlStyle.MATERIAL -> if (icon) ControlPalette(colors.surfaceContainerHigh, colors.onSurfaceVariant)
            else ControlPalette(colors.primary, colors.onPrimary)
        ControlStyle.DARK -> ControlPalette(Color(0xFF202124), Color.White, colors.outline)
        ControlStyle.TONAL -> ControlPalette(colors.secondaryContainer, colors.onSecondaryContainer)
        ControlStyle.OUTLINE -> ControlPalette(Color.Transparent, colors.primary, colors.primary)
    }
}

@Composable
internal fun RowIcon(
    painter: Painter,
    style: ControlStyle = LocalAppearance.current.iconStyle,
    plainTint: Color? = null,
) {
    val plain = style == ControlStyle.MATERIAL && plainTint != null
    val palette = style.palette(icon = true)
    Surface(
        modifier = Modifier.size(40.dp),
        color = if (plain) Color.Transparent else palette.fill,
        shape = MaterialTheme.shapes.medium,
        border = palette.stroke?.let { BorderStroke(1.dp, it) },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painter, null, Modifier.size(if (plain) 24.dp else 20.dp),
                tint = if (plain) requireNotNull(plainTint) else palette.ink)
        }
    }
}

@Composable
internal fun PrimaryAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val style = LocalAppearance.current.buttonStyle
    val palette = style.palette()
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = contentPadding,
        shape = when (LocalAppearance.current.buttonCorners) {
            CornerStyle.SHARP -> androidx.compose.foundation.shape.RoundedCornerShape(4.dp)
            CornerStyle.DEFAULT -> ButtonDefaults.shape
            CornerStyle.ROUNDED -> androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
        },
        colors = ButtonDefaults.buttonColors(containerColor = palette.fill, contentColor = palette.ink),
        border = palette.stroke?.takeIf { enabled }?.let { BorderStroke(1.dp, it) },
        content = content,
    )
}
