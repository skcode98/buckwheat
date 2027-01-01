package com.danilkinkin.buckwheat.mood

import com.danilkinkin.buckwheat.data.entities.MoodKind
import com.danilkinkin.buckwheat.data.entities.MoodSource
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Date

class MoodEngineTest {
    private fun tx(
        uid: Int,
        comment: String,
        category: String,
        time: LocalDateTime,
        score: Int? = null,
        source: MoodSource? = null,
    ) = Transaction(
        type = TransactionType.SPENT,
        value = BigDecimal("120"),
        date = Date.from(time.atZone(ZoneId.systemDefault()).toInstant()),
        comment = comment,
        category = category,
        moodScore = score,
        moodSource = source,
    ).apply { this.uid = uid }

    @Test
    fun weekendFoodAndTravelClusterIsOuting() {
        val spends = listOf(
            tx(1, "Bike ride fuel", "Travel", LocalDateTime.of(2026, 12, 27, 12, 0)),
            tx(2, "Lunch with friends", "Food", LocalDateTime.of(2026, 12, 27, 13, 30)),
        )
        val scores = MoodEngine.assignScores(spends)
        assertTrue(scores.values.all { it >= 4 })
        val summary = MoodEngine.analyze(spends)
        assertEquals(1, summary.clusters.size)
        assertEquals(MoodSituation.OUTING, summary.clusters.first().situation)
        assertEquals(100, summary.percentages.values.sum())
    }

    @Test
    fun lateNightEndOfMonthComfortScoresLow() {
        val spends = listOf(
            tx(1, "Late night snacks", "Food", LocalDateTime.of(2026, 12, 29, 23, 30)),
            tx(2, "Online shopping", "Shopping", LocalDateTime.of(2026, 12, 29, 23, 50)),
        )
        val summary = MoodEngine.analyze(spends)
        assertEquals(MoodSituation.IMPULSE_COMFORT, summary.clusters.first().situation)
        assertTrue(summary.averageScore <= 3.0)
    }

    @Test
    fun manualMoodIsPreservedAndCounted() {
        val manual = tx(
            1,
            "Lunch with friends",
            "Food",
            LocalDateTime.of(2026, 12, 27, 13, 0),
            score = 2,
            source = MoodSource.MANUAL,
        )
        val auto = tx(2, "Lunch with friends", "Food", LocalDateTime.of(2026, 12, 27, 13, 30))
        val scores = MoodEngine.assignScores(listOf(manual, auto))
        assertTrue(manual.uid !in scores)
        assertEquals(MoodKind.STRESSED, MoodKind.fromScore(2))

        val summary = MoodEngine.analyze(listOf(manual, auto))
        assertEquals(1, summary.manualCount)
        assertEquals(1, summary.autoCount)
        assertEquals(1, summary.days.size)
        assertEquals(2, summary.counts.values.sum())
        assertEquals(100, summary.percentages.values.sum())
    }

    @Test
    fun refinedMoodSurvivesRetaggingAndFeedsAnalytics() {
        val refined = tx(
            1, "Lunch with friends", "Food",
            LocalDateTime.of(2026, 12, 27, 13, 0),
            score = 1,
            source = MoodSource.fromStored("REFINED"),
        )
        assertEquals("REFINED", refined.moodSource?.name)
        val neighbour = tx(2, "Movie", "Travel", LocalDateTime.of(2026, 12, 27, 14, 0))
        assertTrue(refined.uid !in MoodEngine.assignScores(listOf(refined, neighbour)))
        val summary = MoodEngine.analyze(listOf(refined))
        assertEquals(1.0, summary.averageScore, 0.0)
        assertEquals(1.0, summary.days.single().averageScore, 0.0)
        assertEquals(0, summary.manualCount)
        assertEquals(1, summary.autoCount)
    }

    @Test
    fun percentagesAddUpToHundredEvenWithEmptyDays() {
        val spends = listOf(
            tx(1, "Tea", "Food", LocalDateTime.of(2026, 12, 1, 9, 0)),
            tx(2, "Groceries", "Home", LocalDateTime.of(2026, 12, 2, 18, 0)),
            tx(3, "Repair bill", "Home", LocalDateTime.of(2026, 12, 3, 19, 0)),
            tx(4, "Movie", "Travel", LocalDateTime.of(2026, 12, 5, 15, 0)),
            tx(5, "Snacks", "Food", LocalDateTime.of(2026, 12, 6, 23, 30)),
            tx(6, "Dinner", "Food", LocalDateTime.of(2026, 12, 6, 23, 50)),
        )
        val summary = MoodEngine.analyze(spends)
        assertEquals(6, summary.sampleSize)
        assertEquals(100, summary.percentages.values.sum())
        assertEquals(5, summary.days.size)
        assertEquals(6, summary.counts.values.sum())
    }
}
