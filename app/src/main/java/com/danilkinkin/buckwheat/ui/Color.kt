package com.danilkinkin.buckwheat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.danilkinkin.buckwheat.util.combineColors
import com.danilkinkin.buckwheat.util.harmonizeWithColor

val colorSeed = Color(0xFFCC4C08)
val colorGood = Color(0xFF40AC02)
val colorNotGood = Color(0xFFFABC20)
val colorBad = Color(0xFFC70909)
val colorMin = Color(0xFF185ED6)
val colorMax = Color(0xFFDD1414)

// Semantic aliases for amounts rendered in both directions (income vs expense).
val colorIncome = colorGood
val colorExpense = colorBad


val colorBackground
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.surface

val colorButton: Color
    @Composable
    @ReadOnlyComposable
    get() {
        val base = combineColors(
            combineColors(
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.surfaceVariant,
                0.76F
            ),
            MaterialTheme.colorScheme.surface,
            0.68F
        )
        return if (
            LocalAppearance.current.amoled &&
            MaterialTheme.colorScheme.background == Color.Black
        ) {
            // AMOLED keeps keypad keys pure neutral grey (no accent cast).
            base
        } else {
            // Subtle accent cast so the most-tapped keys harmonize with the
            // tinted theme instead of reading as flat grey.
            combineColors(base, MaterialTheme.colorScheme.primaryContainer, 0.12F)
        }
    }

val colorOnButton
    @Composable
    @ReadOnlyComposable
    get() = combineColors(
        MaterialTheme.colorScheme.onSurfaceVariant,
        MaterialTheme.colorScheme.onSurface,
        0.56F
    )
val colorEditor
    @Composable
    @ReadOnlyComposable
    get() = if (
        LocalAppearance.current.amoled &&
        MaterialTheme.colorScheme.background == Color.Black
    ) {
        MaterialTheme.colorScheme.surface
    } else {
        combineColors(
            combineColors(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.surfaceVariant,
                0.56F,
            ),
            MaterialTheme.colorScheme.primaryContainer,
            0.08F,
        )
    }

val colorKeyboard: Color
    @Composable
    @ReadOnlyComposable
    get() = if (
        LocalAppearance.current.amoled &&
        MaterialTheme.colorScheme.background == Color.Black
    ) {
        MaterialTheme.colorScheme.surface
    } else {
        combineColors(
            MaterialTheme.colorScheme.surfaceContainerLow,
            MaterialTheme.colorScheme.secondaryContainer,
            0.10F,
        )
    }

val colorOnEditor
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.onSurface

val colorSuccess
    @Composable
    @ReadOnlyComposable
    get() = harmonizeWithColor(colorGood, MaterialTheme.colorScheme.primary)