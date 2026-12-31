package com.danilkinkin.buckwheat.prediction

import android.content.Context
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.archivedWithoutActiveCopies
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.util.toLocalDate
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

data class PredictionAccuracy(
    val rangeFrom: LocalDate,
    val rangeTo: LocalDate,
    val predicted: BigDecimal,
    val actual: BigDecimal,
    val errorPercent: BigDecimal,
)

private data class PredictionSnapshot(
    val rangeFrom: LocalDate,
    val rangeTo: LocalDate,
    val predicted: BigDecimal,
)

/**
 * Stores completed-range forecast snapshots locally (no database writes) and compares
 * them against actual usable spends once the range has fully passed.
 */
class PredictionAccuracyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun recordAndEvaluate(
        prediction: SpendingPrediction,
        activeSpends: List<Transaction>,
        archivedTransactions: List<ArchivedTransaction>,
        today: LocalDate,
    ): PredictionAccuracy? {
        val pending = loadSnapshots().toMutableList()
        val evaluations = loadEvaluations().toMutableList()
        val stillPending = mutableListOf<PredictionSnapshot>()
        pending.forEach { snapshot ->
            if (snapshot.rangeTo.isBefore(today)) {
                val actual = actualSpendInRange(
                    snapshot.rangeFrom,
                    snapshot.rangeTo,
                    activeSpends,
                    archivedTransactions,
                )
                evaluations += PredictionAccuracy(
                    rangeFrom = snapshot.rangeFrom,
                    rangeTo = snapshot.rangeTo,
                    predicted = snapshot.predicted,
                    actual = actual,
                    errorPercent = accuracyErrorPercent(snapshot.predicted, actual),
                )
            } else {
                stillPending += snapshot
            }
        }
        val current = PredictionSnapshot(
            rangeFrom = prediction.range.from,
            rangeTo = prediction.range.to,
            predicted = prediction.total,
        )
        stillPending.removeAll {
            it.rangeFrom == current.rangeFrom && it.rangeTo == current.rangeTo
        }
        stillPending += current
        saveSnapshots(stillPending.sortedBy { it.rangeTo }.take(MAX_PENDING_SNAPSHOTS))
        val keptEvaluations = evaluations.takeLast(MAX_EVALUATIONS)
        saveEvaluations(keptEvaluations)
        return keptEvaluations.lastOrNull()
    }

    fun latestAccuracy(): PredictionAccuracy? = loadEvaluations().lastOrNull()

    private fun actualSpendInRange(
        from: LocalDate,
        to: LocalDate,
        activeSpends: List<Transaction>,
        archivedTransactions: List<ArchivedTransaction>,
    ): BigDecimal {
        val archived = archivedWithoutActiveCopies(activeSpends, archivedTransactions.map { it.toTransaction() })
        return (activeSpends + archived)
            .filter { tx ->
                val date = tx.date.toLocalDate()
                tx.type == TransactionType.SPENT &&
                    !tx.isDeleted &&
                    !tx.isBudgetMarker &&
                    tx.value > BigDecimal.ZERO &&
                    !date.isBefore(from) &&
                    !date.isAfter(to)
            }
            .fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
            .setScale(2, RoundingMode.HALF_UP)
    }

    private fun loadSnapshots(): List<PredictionSnapshot> =
        readArray(KEY_SNAPSHOTS).mapNotNull { item ->
            runCatching {
                PredictionSnapshot(
                    rangeFrom = LocalDate.ofEpochDay(item.getLong("from")),
                    rangeTo = LocalDate.ofEpochDay(item.getLong("to")),
                    predicted = BigDecimal(item.getString("predicted")),
                )
            }.getOrNull()
        }

    private fun saveSnapshots(snapshots: List<PredictionSnapshot>) {
        val array = JSONArray()
        snapshots.forEach { snapshot ->
            array.put(
                JSONObject()
                    .put("from", snapshot.rangeFrom.toEpochDay())
                    .put("to", snapshot.rangeTo.toEpochDay())
                    .put("predicted", snapshot.predicted.toPlainString())
            )
        }
        prefs.edit().putString(KEY_SNAPSHOTS, array.toString()).apply()
    }

    private fun loadEvaluations(): List<PredictionAccuracy> =
        readArray(KEY_EVALUATIONS).mapNotNull { item ->
            runCatching {
                val predicted = BigDecimal(item.getString("predicted"))
                val actual = BigDecimal(item.getString("actual"))
                PredictionAccuracy(
                    rangeFrom = LocalDate.ofEpochDay(item.getLong("from")),
                    rangeTo = LocalDate.ofEpochDay(item.getLong("to")),
                    predicted = predicted,
                    actual = actual,
                    errorPercent = accuracyErrorPercent(predicted, actual),
                )
            }.getOrNull()
        }

    private fun saveEvaluations(evaluations: List<PredictionAccuracy>) {
        val array = JSONArray()
        evaluations.forEach { evaluation ->
            array.put(
                JSONObject()
                    .put("from", evaluation.rangeFrom.toEpochDay())
                    .put("to", evaluation.rangeTo.toEpochDay())
                    .put("predicted", evaluation.predicted.toPlainString())
                    .put("actual", evaluation.actual.toPlainString())
            )
        }
        prefs.edit().putString(KEY_EVALUATIONS, array.toString()).apply()
    }

    private fun readArray(key: String): List<JSONObject> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val PREFS_NAME = "spending_prediction_accuracy"
        const val KEY_SNAPSHOTS = "snapshots"
        const val KEY_EVALUATIONS = "evaluations"
        const val MAX_PENDING_SNAPSHOTS = 512
        const val MAX_EVALUATIONS = 10
    }
}

internal fun accuracyErrorPercent(predicted: BigDecimal, actual: BigDecimal): BigDecimal {
    if (actual <= BigDecimal.ZERO) {
        return if (predicted <= BigDecimal.ZERO) {
            BigDecimal.ZERO.setScale(2)
        } else {
            BigDecimal(100).setScale(2)
        }
    }
    return predicted.subtract(actual).abs()
        .multiply(BigDecimal(100))
        .divide(actual, 2, RoundingMode.HALF_UP)
}
