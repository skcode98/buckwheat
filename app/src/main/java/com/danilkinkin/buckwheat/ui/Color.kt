package com.danilkinkin.buckwheat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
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
    get() = MaterialTheme.colorScheme.surfaceContainerLowest

val colorOnButton
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.onSurface

val colorEditor
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.surface

val colorKeyboard: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalAppearance.current.amoled && MaterialTheme.colorScheme.background == Color.Black)
        Color.Black else MaterialTheme.colorScheme.surfaceContainerHigh

val colorOnEditor
    @Composable
    @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.onSurface

val colorSuccess
    @Composable
    @ReadOnlyComposable
    get() = harmonizeWithColor(colorGood, MaterialTheme.colorScheme.primary)