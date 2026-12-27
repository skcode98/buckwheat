package com.danilkinkin.buckwheat.keyboard

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.editor.calcMaxFont
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.colorButton
import com.danilkinkin.buckwheat.ui.colorOnButton
import com.danilkinkin.buckwheat.ui.motionSpec
import com.danilkinkin.buckwheat.ui.ControlStyle
import com.danilkinkin.buckwheat.ui.LocalAppearance
import com.danilkinkin.buckwheat.ui.palette
import java.lang.Integer.MAX_VALUE
import kotlin.math.min

enum class KeyboardButtonType { DEFAULT, PRIMARY, SECONDARY, TERTIARY, DELETE }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeyboardButton(
    modifier: Modifier = Modifier,
    type: KeyboardButtonType,
    text: String? = null,
    icon: Painter? = null,
    contentDescription: String? = null,
    onClick: (() -> Unit) = {},
    onLongClick: (() -> Unit)? = null,
    // Null keeps the legacy animated rounded silhouette (20dp for digits, half the
    // short side for the rest); a shape overrides it for the key-shape setting.
    shape: Shape? = null,
) {
    val localDensity = LocalDensity.current
    var minSize by remember { mutableStateOf(MAX_VALUE.dp) }
    var minSizeFloat by remember { mutableStateOf(MAX_VALUE.toFloat()) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed = interactionSource.collectIsPressedAsState()
    val radius = animateDpAsState(
        targetValue = when {
            isPressed.value -> 12.dp
            type == KeyboardButtonType.DEFAULT -> 16.dp
            else -> minSize / 2
        },
        animationSpec = motionSpec(spring()),
    )
    val keyShape = shape ?: RoundedCornerShape(radius.value)

    val themed = LocalAppearance.current.buttonStyle.takeUnless {
        it == ControlStyle.MATERIAL || type == KeyboardButtonType.DELETE
    }?.palette()
    val color = themed?.fill ?: when (type) {
        KeyboardButtonType.DEFAULT -> colorButton
        KeyboardButtonType.PRIMARY -> MaterialTheme.colorScheme.primaryContainer
        KeyboardButtonType.SECONDARY -> MaterialTheme.colorScheme.secondaryContainer
        KeyboardButtonType.TERTIARY -> MaterialTheme.colorScheme.tertiaryContainer
        KeyboardButtonType.DELETE -> MaterialTheme.colorScheme.errorContainer
    }

    val contentColor = themed?.ink ?: when (type) {
        KeyboardButtonType.DEFAULT -> colorOnButton
        KeyboardButtonType.PRIMARY -> MaterialTheme.colorScheme.onPrimaryContainer
        KeyboardButtonType.SECONDARY -> MaterialTheme.colorScheme.onSecondaryContainer
        KeyboardButtonType.TERTIARY -> MaterialTheme.colorScheme.onTertiaryContainer
        KeyboardButtonType.DELETE -> MaterialTheme.colorScheme.onErrorContainer
    }
    val borderColor = when (type) {
        KeyboardButtonType.DEFAULT -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        KeyboardButtonType.DELETE -> MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }

    Surface(
        tonalElevation = 0.dp,
        shape = keyShape,
        color = color,
        border = if (themed == null) BorderStroke(1.dp, borderColor)
            else themed.stroke?.let { BorderStroke(1.dp, it) },
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned {
                minSize = with(localDensity) { min(it.size.height, it.size.width).toDp() }
                minSizeFloat = min(it.size.height, it.size.width).toFloat()
            }
            .clip(keyShape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(keyShape)
                .then(
                    if (contentDescription != null) {
                        Modifier.semantics(mergeDescendants = true) {
                            this.contentDescription = contentDescription
                        }
                    } else {
                        Modifier
                    },
                )
                .combinedClickable(
                    role = androidx.compose.ui.semantics.Role.Button,
                    interactionSource = interactionSource,
                    indication = ripple(),
                    onClick = { onClick.invoke() },
                    onLongClick = onLongClick,
                ),
            contentAlignment = Alignment.Center
        ) {
            if (text !== null) {
                // calcMaxFont fits the em box to the short side, which is taller
                // than the glyphs-in-key budget on flat keys and clipped their
                // tops/bottoms; 62% keeps digits inside the key at every height.
                val fontSize = com.danilkinkin.buckwheat.util.min(
                    calcMaxFont(minSizeFloat) * 0.62f,
                    40.sp,
                )

                Text(
                    text = text,
                    color = contentColor,
                    style = MaterialTheme.typography.displaySmall,
                    fontSize = fontSize,
                    // displaySmall's line height is meant for its own font size; keeping it
                    // while the glyph is fitted smaller clips the key at high font scale.
                    lineHeight = fontSize,
                    maxLines = 1,
                )
            }
            if (icon !== null) {
                Icon(
                    painter = icon,
                    tint = contentColor,
                    modifier = Modifier.size(min(minSize * 0.34f, 154.dp)),
                    contentDescription = null,
                )
            }
        }
    }
}

@Preview(name = "Text")
@Composable
private fun PreviewWithText() {
    BuckwheatTheme {
        KeyboardButton(
            type = KeyboardButtonType.DEFAULT,
            text = "4"
        )
    }
}

@Preview(name = "Icon")
@Composable
private fun PreviewWithIcon() {
    BuckwheatTheme {
        KeyboardButton(
            type = KeyboardButtonType.DEFAULT,
            icon = painterResource(R.drawable.ic_backspace)
        )
    }
}
