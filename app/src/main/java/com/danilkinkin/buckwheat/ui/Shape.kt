package com.danilkinkin.buckwheat.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Material shape set for [style]. Every Material component (cards, sheets, buttons, text
 * fields, dialogs) reads these, so one choice changes the whole app consistently.
 */
fun materialShapes(style: CornerStyle): Shapes = when (style) {
    CornerStyle.SHARP -> Shapes(
        extraSmall = RoundedCornerShape(0.dp),
        small = RoundedCornerShape(2.dp),
        medium = RoundedCornerShape(4.dp),
        large = RoundedCornerShape(6.dp),
        extraLarge = RoundedCornerShape(8.dp),
    )
    CornerStyle.DEFAULT -> shapes
    CornerStyle.ROUNDED -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )
}

/** Large radius used by feature cards; follows the same corner choice as Material shapes. */
internal val featureCardRadius: Dp
    @Composable
    @ReadOnlyComposable
    get() = when (LocalAppearance.current.roundness) {
        CornerStyle.SHARP -> 8.dp
        CornerStyle.DEFAULT -> 24.dp
        CornerStyle.ROUNDED -> 32.dp
    }

internal val featureCardShape: Shape
    @Composable
    @ReadOnlyComposable
    get() = RoundedCornerShape(featureCardRadius)

@Composable
internal fun featureCardColors() = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
)
