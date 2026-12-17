package com.danilkinkin.buckwheat.base

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

@Composable
fun Divider() {
    androidx.compose.material3.HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant
    )
}