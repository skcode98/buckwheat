package com.danilkinkin.buckwheat.data.budget

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max

enum class PaceMode {
    /** Save toward a target (savings goal). */
    ACCUMULATE,
    /** Spend within a target ceiling (budget). */
    SPEND_CEILING,
}

enum class PaceStatus {
    ON_TRACK,
    AHEAD,
    BEHIND,
    DONE,
    OVERDUE,
    INSUFFICIENT_DATA,
}

data class TargetSpec(
    val targetAmount: BigDecimal,
    val startDate: LocalDate,
    val deadline: LocalDate,
    val mode: PaceMode,
)

data class TargetPaceResult(
    val remaining: BigDecimal,
    val progressPercent: BigDecimal,
    val elapsedDays: Long,
    val totalDays: Long,
    val remainingDaysInclusive: Long,
    val requiredPerDay: BigDecimal,
    val expectedAmount: BigDecimal,
    val status: PaceStatus,
)

/** Shared target/pace math for budgets and savings goals, with no Android dependencies. */
object TargetPace {
    fun calculate(spec: TargetSpec, current: BigDecimal, asOf: LocalDate): TargetPaceResult {
        val totalDays = max(ChronoUnit.DAYS.between(spec.startDate, spec.deadline) + 1, 0)
        val elapsed = when {
            asOf.isBefore(spec.startDate) -> 0L
            else -> minOf(ChronoUnit.DAYS.between(spec.startDate, asOf) + 1, totalDays)
        }
        val remainingDays = max(ChronoUnit.DAYS.between(asOf, spec.deadline) + 1, 0)
        val remaining = spec.targetAmount - current
        val progress = if (spec.targetAmount > BigDecimal.ZERO) {
            current.multiply(BigDecimal(100)).divide(spec.targetAmount, 2, RoundingMode.HALF_EVEN)
        } else {
            BigDecimal.ZERO.setScale(2, RoundingMode.HALF_EVEN)
        }
        val expected = if (spec.targetAmount > BigDecimal.ZERO && totalDays > 0) {
            spec.targetAmount
                .multiply(BigDecimal(elapsed))
                .divide(BigDecimal(totalDays), 2, RoundingMode.HALF_EVEN)
        } else {
            BigDecimal.ZERO.setScale(2, RoundingMode.HALF_EVEN)
        }

        if (spec.targetAmount <= BigDecimal.ZERO || spec.deadline.isBefore(spec.startDate)) {
            return TargetPaceResult(
                remaining = remaining,
                progressPercent = progress,
                elapsedDays = elapsed,
                totalDays = totalDays,
                remainingDaysInclusive = remainingDays,
                requiredPerDay = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_EVEN),
                expectedAmount = expected,
                status = PaceStatus.INSUFFICIENT_DATA,
            )
        }

        val required = targetPerDay(spec.mode, spec.targetAmount, current, remainingDays)

        val status = when (spec.mode) {
            PaceMode.ACCUMULATE -> when {
                current >= spec.targetAmount -> PaceStatus.DONE
                asOf.isAfter(spec.deadline) -> PaceStatus.OVERDUE
                current > expected -> PaceStatus.AHEAD
                current >= expected -> PaceStatus.ON_TRACK
                else -> PaceStatus.BEHIND
            }
            PaceMode.SPEND_CEILING -> when {
                current > spec.targetAmount -> PaceStatus.BEHIND
                current == spec.targetAmount -> PaceStatus.DONE
                asOf.isAfter(spec.deadline) -> PaceStatus.OVERDUE
                current > expected -> PaceStatus.BEHIND
                current < expected -> PaceStatus.AHEAD
                else -> PaceStatus.ON_TRACK
            }
        }

        return TargetPaceResult(
            remaining = remaining,
            progressPercent = progress,
            elapsedDays = elapsed,
            totalDays = totalDays,
            remainingDaysInclusive = remainingDays,
            requiredPerDay = required,
            expectedAmount = expected,
            status = status,
        )
    }

    private fun targetPerDay(
        mode: PaceMode,
        target: BigDecimal,
        current: BigDecimal,
        remainingDays: Long,
    ): BigDecimal {
        val base = when (mode) {
            PaceMode.ACCUMULATE -> target - current
            PaceMode.SPEND_CEILING -> target - current
        }
        if (base <= BigDecimal.ZERO || remainingDays <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_EVEN)
        }
        return base.divide(max(1L, remainingDays).toBigDecimal(), 2, RoundingMode.HALF_EVEN)
    }
}
