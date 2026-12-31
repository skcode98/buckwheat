package com.danilkinkin.buckwheat.mood

import androidx.compose.ui.graphics.Color
import com.danilkinkin.buckwheat.data.entities.MoodKind

// Semantic palette for the five mood bands: warm red (angry) through neutral amber to
// calm green (happy). Shared by the editor slider, widget, calendar and report card so
// the same score always reads the same color.
object MoodPalette {
    val angry = Color(0xFFE5484D)
    val stressed = Color(0xFFF27A3D)
    val sad = Color(0xFFE6B84C)
    val normal = Color(0xFF9CB86A)
    val happy = Color(0xFF3FA66B)

    val track = listOf(happy, normal, sad, stressed, angry)

    fun color(kind: MoodKind): Color = when (kind) {
        MoodKind.ANGRY -> angry
        MoodKind.STRESSED -> stressed
        MoodKind.SAD -> sad
        MoodKind.NORMAL -> normal
        MoodKind.HAPPY -> happy
    }

    fun colorForScore(score: Int): Color =
        color(MoodKind.fromScore(score) ?: MoodKind.NORMAL)

    fun emoji(kind: MoodKind): String = when (kind) {
        MoodKind.ANGRY -> "\uD83D\uDE21"
        MoodKind.STRESSED -> "\uD83D\uDE23"
        MoodKind.SAD -> "\uD83D\uDE14"
        MoodKind.NORMAL -> "\uD83D\uDE10"
        MoodKind.HAPPY -> "\uD83D\uDE04"
    }

    fun emojiForScore(score: Int): String =
        emoji(MoodKind.fromScore(score) ?: MoodKind.NORMAL)
}
