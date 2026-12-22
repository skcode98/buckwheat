package com.danilkinkin.buckwheat.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable

/**
 * Pure motion helper: reduce motion removes animation time, never the state change itself,
 * so a transition still lands on its target instantly instead of being skipped or broken.
 */
fun motionDuration(reduceMotion: Boolean, standardMillis: Int): Int =
    if (reduceMotion) 0 else standardMillis

/** Composable companion of [motionDuration] reading the shared [LocalReduceMotion] flag. */
@Composable
@ReadOnlyComposable
fun motionDuration(standardMillis: Int): Int =
    motionDuration(LocalReduceMotion.current, standardMillis)

/** Replaces a finite spec with [snap] when motion is reduced. */
@Composable
@ReadOnlyComposable
fun <T> motionSpec(standard: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
    if (LocalReduceMotion.current) snap() else standard
