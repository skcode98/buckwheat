package com.danilkinkin.buckwheat.mood

import com.danilkinkin.buckwheat.data.entities.MoodKind
import com.danilkinkin.buckwheat.data.entities.MoodSource
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import kotlin.math.roundToInt

// Situational context derived from a short cluster of nearby spends. Kept deliberately
// deterministic and local: no network, no model download, no raw text leaves the device.
enum class MoodSituation {
    ROUTINE,
    OUTING,
    ERRAND_FIX,
    IMPULSE_COMFORT,
    SOCIAL,
}

data class MoodCluster(
    val start: Date,
    val end: Date,
    val transactionUids: List<Int>,
    val situation: MoodSituation,
    val averageScore: Double,
    val dominantMood: MoodKind,
)

data class MoodDay(
    val date: LocalDate,
    val averageScore: Double,
    val mood: MoodKind,
    val count: Int,
)

data class MoodSummary(
    val sampleSize: Int,
    val averageScore: Double,
    val dominantMood: MoodKind?,
    val percentages: Map<MoodKind, Int>,
    val counts: Map<MoodKind, Int>,
    val days: List<MoodDay>,
    val clusters: List<MoodCluster>,
    val manualCount: Int,
    val autoCount: Int,
)

/**
 * Local, deterministic mood estimator.
 *
 * Layer 1 groups spends into 4-hour rolling windows (split by day) and tags the cluster's
 * situation from tag/category keywords plus time-of-day/day-of-week/day-of-month.
 * Layer 2 scores each spend from that context and cross-checks manual slider logs; wins
 * for the same tag or category gradually pull the estimate toward the user's own mapping.
 */
object MoodEngine {
    private const val FOUR_HOURS_MS = 4L * 60L * 60L * 1000L

    private val outingWords = listOf(
        "trip", "travel", "outing", "holiday", "vacation", "movie", "cinema", "picnic",
        "beach", "park", "ride", "bike", "fuel", "petrol", "diesel", "cab", "taxi", "uber",
        "ola", "train", "flight", "resort", "tour", "zoo", "museum", "party", "birthday",
    )
    private val foodWords = listOf(
        "food", "restaurant", "cafe", "coffee", "tea", "snack", "snacks", "lunch", "dinner",
        "breakfast", "pizza", "burger", "ice cream", "dessert", "cake", "sweets", "chocolate",
        "fast food", "juice", "meal", "eat", "zomato", "swiggy",
    )
    private val errandWords = listOf(
        "grocery", "groceries", "vegetable", "vegetables", "fruit", "fruits", "milk", "bread",
        "supermarket", "mart", "home", "hardware", "repair", "fix", "fixing", "plumbing",
        "electric", "electrician", "furniture", "cleaning", "laundry", "medicine", "pharmacy",
        "medical", "bill", "utility", "rent", "maintenance",
    )
    private val comfortWords = listOf(
        "snack", "snacks", "tea", "coffee", "fast food", "shopping", "impulse", "takeaway",
        "delivery", "cigarette", "alcohol", "drink", "chocolate", "sweets", "binge", "online",
        "order",
    )
    private val socialWords = listOf(
        "friend", "friends", "family", "party", "together", "group", "treat", "dinner",
        "lunch", "date", "anniversary", "gift",
    )
    private val stressWords = listOf(
        "repair", "broken", "fix", "fixing", "emergency", "urgent", "hospital", "doctor",
        "medicine", "fine", "penalty", "fee", "late fee", "tax", "loan", "emi", "debt",
        "lost", "damage", "fraud", "argument", "fight", "problem",
    )
    private val angerWords = listOf("fine", "penalty", "fraud", "damage", "broken", "fight", "argument", "tax")
    private val sadWords = listOf("sad", "lonely", "hospital", "medicine", "breakup", "cry", "miss", "sick")
    private val rewardWords = listOf(
        "gift", "birthday", "anniversary", "party", "trip", "holiday", "movie", "ice cream",
        "cake", "celebrate", "reward", "outing",
    )

    fun assignScores(spends: List<Transaction>): Map<Int, Int> {
        val rows = spends
            .filter { it.type == TransactionType.SPENT && !it.isDeleted && !it.isBudgetMarker && it.uid != 0 }
            .sortedBy { it.date.time }
        if (rows.isEmpty()) return emptyMap()

        val manual = rows.filter { it.moodSource == MoodSource.MANUAL && it.moodScore != null }
        val clusters = buildClusters(rows)
        val result = mutableMapOf<Int, Int>()

        for (cluster in clusters) {
            val situation = classifySituation(cluster)
            val base = baseScore(situation)
            for (tx in cluster) {
                if (tx.moodSource == MoodSource.MANUAL && tx.moodScore != null) continue
                val contextual = adjustForContext(base, situation, tx, cluster.size)
                val personal = personalAdjustment(tx, manual)
                result[tx.uid] = MoodKind.clampScore((contextual * (1.0 - personal.second) + personal.first * personal.second).roundToInt())
            }
        }
        return result
    }

    fun analyze(
        transactions: List<Transaction>,
        startMillis: Long? = null,
        endMillis: Long? = null,
    ): MoodSummary {
        val spends = transactions.filter {
            it.type == TransactionType.SPENT && !it.isDeleted && !it.isBudgetMarker &&
                (startMillis == null || it.date.time >= startMillis) &&
                (endMillis == null || it.date.time <= endMillis)
        }.sortedBy { it.date.time }
        if (spends.isEmpty()) {
            return MoodSummary(
                sampleSize = 0,
                averageScore = 0.0,
                dominantMood = null,
                percentages = MoodKind.entries.associateWith { 0 },
                counts = MoodKind.entries.associateWith { 0 },
                days = emptyList(),
                clusters = emptyList(),
                manualCount = 0,
                autoCount = 0,
            )
        }
        val auto = assignScores(spends)
        val scored = spends.map { tx ->
            val score = if (tx.moodSource == MoodSource.MANUAL && tx.moodScore != null) {
                MoodKind.clampScore(tx.moodScore)
            } else {
                auto[tx.uid] ?: MoodEngine.scoreSingle(tx)
            }
            tx to score
        }
        val counts = MoodKind.entries.associateWith { kind ->
            scored.count { (_, score) -> MoodKind.fromScore(score) == kind }
        }
        val total = scored.size
        val percentages = counts.mapValues { (_, count) -> (count * 100.0 / total).roundToInt() }
        // Make the displayed percentages add up to 100 by assigning the rounding residual
        // to the largest bucket.
        val residual = 100 - percentages.values.sum()
        val dominant = counts.maxByOrNull { it.value }?.key
        val fixedPercentages = if (residual != 0 && dominant != null) {
            percentages + (dominant to ((percentages[dominant] ?: 0) + residual))
        } else percentages
        val avg = scored.map { it.second }.average()

        val byDay = scored.groupBy { toLocalDate(it.first.date) }
        val days = byDay.entries.sortedBy { it.key }.map { (day, values) ->
            val dayAvg = values.map { it.second }.average()
            MoodDay(
                date = day,
                averageScore = dayAvg,
                mood = MoodKind.fromScore(dayAvg.roundToInt()) ?: MoodKind.NORMAL,
                count = values.size,
            )
        }

        val scoreByUid = scored.associate { (tx, score) -> tx.uid to score }
        val clusters = buildClusters(spends).map { cluster ->
            val situation = classifySituation(cluster)
            val clusterScores = cluster.mapNotNull { scoreByUid[it.uid] }
            val clusterAvg = if (clusterScores.isEmpty()) 4.0 else clusterScores.average()
            MoodCluster(
                start = cluster.first().date,
                end = cluster.last().date,
                transactionUids = cluster.map { it.uid },
                situation = situation,
                averageScore = clusterAvg,
                dominantMood = MoodKind.fromScore(clusterAvg.roundToInt()) ?: MoodKind.NORMAL,
            )
        }.sortedByDescending { it.averageScore }

        return MoodSummary(
            sampleSize = total,
            averageScore = avg,
            dominantMood = MoodKind.fromScore(avg.roundToInt()),
            percentages = MoodKind.entries.associateWith { fixedPercentages[it] ?: 0 },
            counts = counts,
            days = days,
            clusters = clusters,
            manualCount = spends.count { it.moodSource == MoodSource.MANUAL },
            autoCount = total - spends.count { it.moodSource == MoodSource.MANUAL },
        )
    }

    private fun scoreSingle(tx: Transaction): Int {
        val text = textOf(tx)
        var score = 4
        if (stressWords.any { text.contains(it) }) score -= 1
        if (angerWords.any { text.contains(it) }) score = minOf(score, 2)
        if (sadWords.any { text.contains(it) }) score = minOf(score, 3)
        if (rewardWords.any { text.contains(it) }) score += 1
        val hour = toLocalDateTime(tx.date).hour
        if (hour >= 22 || hour < 2) score -= 1
        return MoodKind.clampScore(score)
    }

    private fun buildClusters(rows: List<Transaction>): List<List<Transaction>> {
        val clusters = mutableListOf<MutableList<Transaction>>()
        for (tx in rows.sortedBy { it.date.time }) {
            val current = clusters.lastOrNull()
            val canJoin = current != null && current.last().let { prev ->
                val sameDay = toLocalDate(prev.date) == toLocalDate(tx.date)
                sameDay && tx.date.time - prev.date.time in 0..FOUR_HOURS_MS
            }
            if (canJoin && current != null) current.add(tx) else clusters.add(mutableListOf(tx))
        }
        return clusters
    }

    private fun classifySituation(cluster: List<Transaction>): MoodSituation {
        val text = cluster.joinToString(" ") { textOf(it) }
        val first = toLocalDateTime(cluster.first().date)
        val anyLate = cluster.any {
            val h = toLocalDateTime(it.date).hour
            h >= 22 || h < 2
        }
        val hasTravel = outingWords.any { text.contains(it) }
        val hasFood = foodWords.any { text.contains(it) }
        val hasErrand = errandWords.any { text.contains(it) }
        val comfortCount = cluster.count { tx ->
            val t = textOf(tx)
            comfortWords.any { t.contains(it) }
        }
        val hasSocial = socialWords.any { text.contains(it) }
        val weekend = first.dayOfWeek.value >= 6
        val midday = first.hour in 10..16
        val saturdayMorning = first.dayOfWeek.value == 6 && first.hour in 6..12
        val evening = first.hour in 17..22
        val endOfMonth = first.dayOfMonth >= 25

        return when {
            hasTravel && (hasFood || first.dayOfWeek.value >= 5) && (weekend || midday) -> MoodSituation.OUTING
            hasErrand && (cluster.size >= 2 || text.contains("fix") || text.contains("repair")) &&
                (weekdayEvening(first) || saturdayMorning || cluster.size >= 2) -> MoodSituation.ERRAND_FIX
            anyLate && endOfMonth && (comfortCount > 0 || hasFood) -> MoodSituation.IMPULSE_COMFORT
            hasSocial && (comfortCount >= 2 || cluster.size >= 2) -> MoodSituation.SOCIAL
            comfortCount >= 2 || (hasSocial && cluster.size >= 2) -> MoodSituation.SOCIAL
            anyLate && (comfortCount > 0 || hasFood) -> MoodSituation.IMPULSE_COMFORT
            else -> MoodSituation.ROUTINE
        }
    }

    private fun weekdayEvening(first: java.time.LocalDateTime): Boolean =
        first.dayOfWeek.value <= 5 && first.hour in 17..22

    private fun baseScore(situation: MoodSituation): Int = when (situation) {
        MoodSituation.OUTING -> 5
        MoodSituation.ERRAND_FIX -> 4
        MoodSituation.IMPULSE_COMFORT -> 2
        MoodSituation.SOCIAL -> 4
        MoodSituation.ROUTINE -> 4
    }

    private fun adjustForContext(
        base: Int,
        situation: MoodSituation,
        tx: Transaction,
        clusterSize: Int,
    ): Int {
        val text = textOf(tx)
        var score = base
        val hour = toLocalDateTime(tx.date).hour
        val late = hour >= 22 || hour < 2
        if (stressWords.any { text.contains(it) }) score -= 1
        if (angerWords.any { text.contains(it) }) score = minOf(score, 2)
        if (sadWords.any { text.contains(it) }) score = minOf(score, 3)
        if (rewardWords.any { text.contains(it) }) score += 1
        if (late && situation != MoodSituation.OUTING) score -= 1
        if (situation == MoodSituation.ERRAND_FIX && !stressWords.any { text.contains(it) }) score = 4
        if (situation == MoodSituation.SOCIAL && clusterSize >= 3) score += 1
        return MoodKind.clampScore(score)
    }

    // Returns (learned average score, blend weight). Same tag is stronger evidence than
    // the same category; one logged slider starts nudging, several lock in the pattern.
    private fun personalAdjustment(tx: Transaction, manual: List<Transaction>): Pair<Double, Double> {
        if (manual.isEmpty()) return 4.0 to 0.0
        val tag = normalize(textOf(tx))
        val category = tx.category?.trim()?.lowercase().orEmpty()
        val sameTag = manual.filter { normalize(it.comment) == tag && tag.isNotEmpty() }
        val sameCategory = if (category.isNotEmpty()) {
            manual.filter { it.category?.trim()?.lowercase().orEmpty() == category }
        } else emptyList()
        val samples = (sameTag + sameCategory).distinctBy { it.uid }
        if (samples.isEmpty()) return 4.0 to 0.0
        val avg = samples.mapNotNull { it.moodScore }.map { MoodKind.clampScore(it) }.average()
        val weight = minOf(0.45, 0.15 * samples.size)
        return avg to weight
    }

    private fun textOf(tx: Transaction): String =
        listOfNotNull(tx.comment, tx.category, tx.note).joinToString(" ").lowercase()

    private fun normalize(input: String): String =
        input.lowercase().trim().replace(Regex("\\s+"), " ")

    private fun toLocalDateTime(date: Date) =
        Instant.ofEpochMilli(date.time).atZone(ZoneId.systemDefault()).toLocalDateTime()

    private fun toLocalDate(date: Date): LocalDate =
        Instant.ofEpochMilli(date.time).atZone(ZoneId.systemDefault()).toLocalDate()
}
