package com.danilkinkin.buckwheat.data.entities

// Where a transaction's experimental mood estimate came from. MANUAL is the user's own
// slider choice and is never overwritten by background tagging; AUTO is a local,
// deterministic estimate derived from the spend context (no network or cloud calls).
enum class MoodSource {
    AUTO,
    MANUAL,
    ;

    companion object {
        fun fromStored(value: String?): MoodSource? {
            val trimmed = value?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            return entries.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
        }
    }
}

// Mood scale used across tagging, analytics and the editor slider. Scores are 1..5 from
// the red end (angry) to the green end (happy); 4 is the neutral/normal band.
enum class MoodKind(val score: Int) {
    ANGRY(1),
    STRESSED(2),
    SAD(3),
    NORMAL(4),
    HAPPY(5),
    ;

    companion object {
        fun fromScore(score: Int?): MoodKind? = when (score) {
            null -> null
            in Int.MIN_VALUE..1 -> ANGRY
            2 -> STRESSED
            3 -> SAD
            4 -> NORMAL
            else -> HAPPY
        }

        fun clampScore(score: Int): Int = score.coerceIn(1, 5)
    }
}
