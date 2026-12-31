package com.danilkinkin.buckwheat.prediction

import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.data.entities.ArchivedTransaction
import com.danilkinkin.buckwheat.data.entities.BudgetPeriod
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.RecurringTemplateState
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.util.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class SpendingPredictionTest {

    private fun spend(
        amount: String,
        date: LocalDate,
        category: String? = null,
        comment: String = "",
        type: TransactionType = TransactionType.SPENT,
        recurringTemplateId: Int? = null,
        deleted: Boolean = false,
    ) = Transaction(
        type = type,
        value = BigDecimal(amount),
        date = date.toDate(),
        comment = comment,
        category = category,
        accountId = 1,
        recurringTemplateId = recurringTemplateId,
        isDeleted = deleted,
    )

    private fun archived(periodId: Int, amount: String, date: LocalDate, comment: String = "") =
        ArchivedTransaction(
            periodId = periodId,
            type = TransactionType.SPENT,
            value = BigDecimal(amount),
            date = date.toDate(),
            comment = comment,
            accountId = 1,
        )

    private fun template(
        id: Int = 1,
        amount: String,
        day: Int = 20,
        anchor: LocalDate? = null,
        next: LocalDate? = null,
        category: String? = null,
        comment: String = "Rent",
    ) = RecurringTemplate(
        amount = BigDecimal(amount),
        comment = comment,
        dayOfMonth = day,
        id = id,
        anchorDate = anchor?.toDate(),
        nextPaymentDate = next?.toDate(),
        state = RecurringTemplateState.ACTIVE,
        category = category,
    )

    @Test
    fun resolvesForwardOnlyPeriodPresets() {
        val today = LocalDate.of(2026, 12, 15)
        assertEquals(
            PredictionRange(LocalDate.of(2026, 12, 15), LocalDate.of(2027, 1, 13)),
            resolvePredictionRange(PredictionPeriod.NEXT_30_DAYS, today),
        )
        assertEquals(
            PredictionRange(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31)),
            resolvePredictionRange(PredictionPeriod.NEXT_MONTH, today),
        )
        assertEquals(
            PredictionRange(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 31)),
            resolvePredictionRange(PredictionPeriod.REST_OF_PERIOD, today, finishDate = LocalDate.of(2026, 12, 31)),
        )
        assertEquals(
            PredictionRange(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 15)),
            resolvePredictionRange(PredictionPeriod.REST_OF_PERIOD, today, finishDate = today),
        )
        assertNull(resolvePredictionRange(PredictionPeriod.REST_OF_PERIOD, today, finishDate = today.minusDays(1)))
        assertEquals(
            PredictionRange(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 20)),
            resolvePredictionRange(
                PredictionPeriod.CUSTOM,
                today,
                customStart = LocalDate.of(2026, 12, 1),
                customEnd = LocalDate.of(2026, 12, 20),
            ),
        )
        assertNull(
            resolvePredictionRange(
                PredictionPeriod.CUSTOM,
                today,
                customStart = LocalDate.of(2026, 12, 20),
                customEnd = LocalDate.of(2026, 12, 19),
            )
        )
    }

    @Test
    fun usesWeekdayBehaviourAndSplitsCategoriesExactly() {
        val today = LocalDate.of(2027, 1, 15)
        val history = listOf(
            spend("70", LocalDate.of(2027, 1, 8), category = "FOOD"),
            spend("35", LocalDate.of(2027, 1, 11), category = "SHOPPING"),
        )
        val prediction = predictSpending(
            activeSpends = history,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.CUSTOM,
            lookback = PredictionLookback.ALL,
            customStart = LocalDate.of(2027, 1, 16),
            customEnd = LocalDate.of(2027, 1, 22),
        )
        assertNotNull(prediction)
        prediction!!
        assertEquals(7, prediction.days.size)
        assertTrue(prediction.total > BigDecimal.ZERO)
        assertEquals(0, prediction.variableTotal.compareTo(prediction.total))
        assertEquals(BigDecimal.ZERO.setScale(2), prediction.recurringTotal)
        assertEquals(LocalDate.of(2027, 1, 8), prediction.historyFrom)
        assertEquals(LocalDate.of(2027, 1, 14), prediction.historyTo)
        assertEquals(2, prediction.historySampleSize)
        assertEquals(PredictionConfidence.LOW, prediction.confidence)
        assertTrue(prediction.lowTotal <= prediction.total)
        assertTrue(prediction.highTotal >= prediction.total)

        val friday = prediction.days.first { it.date == LocalDate.of(2027, 1, 22) }
        val monday = prediction.days.first { it.date == LocalDate.of(2027, 1, 18) }
        val tuesday = prediction.days.first { it.date == LocalDate.of(2027, 1, 19) }
        assertTrue(friday.variable > monday.variable)
        assertTrue(monday.variable > tuesday.variable)

        prediction.days.forEach { day ->
            val sum = day.categories.fold(BigDecimal.ZERO) { acc, item -> acc + item.amount }
            assertEquals(0, sum.compareTo(day.amount))
        }
        val categorySum = prediction.categories.fold(BigDecimal.ZERO) { acc, item -> acc + item.amount }
        assertEquals(0, categorySum.compareTo(prediction.total))
        assertEquals(2, prediction.categories.size)
    }

    @Test
    fun addsRecurringSeparatelyWithoutDoubleCounting() {
        val today = LocalDate.of(2027, 1, 15)
        val rent = template(
            id = 7,
            amount = "500",
            anchor = LocalDate.of(2026, 12, 20),
            next = LocalDate.of(2027, 1, 20),
            category = "BILLS",
        )
        val spends = listOf(
            spend("100", LocalDate.of(2027, 1, 10), category = "FOOD"),
            spend("400", LocalDate.of(2027, 1, 5), category = "BILLS", recurringTemplateId = 7),
        )
        val pending = listOf(
            spend("500", LocalDate.of(2027, 1, 20), category = "BILLS", recurringTemplateId = 7),
        )
        val prediction = predictSpending(
            activeSpends = spends,
            archivedTransactions = emptyList(),
            recurringTemplates = listOf(rent),
            pendingRecurringCharges = pending,
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.ALL,
        )!!
        assertEquals(LocalDate.of(2027, 1, 10), prediction.historyFrom)
        assertEquals(BigDecimal("500.00"), prediction.recurringTotal)
        val rentDay = prediction.days.first { it.date == LocalDate.of(2027, 1, 20) }
        assertEquals(BigDecimal("500.00"), rentDay.recurring)
        assertTrue(rentDay.variable > BigDecimal.ZERO)
        assertEquals(
            BigDecimal("500.00"),
            rentDay.categories.first { it.amount == BigDecimal("500.00") }.amount,
        )
        val total = prediction.variableTotal + prediction.recurringTotal
        assertEquals(0, total.compareTo(prediction.total))
    }

    @Test
    fun dedupesArchivedCopyOfActiveSpend() {
        val today = LocalDate.of(2027, 1, 15)
        val active = spend("100", LocalDate.of(2027, 1, 8), category = "FOOD")
        val archivedRow = archived(1, "100", LocalDate.of(2027, 1, 8))
        fun project(activeSpends: List<Transaction>, archivedRows: List<ArchivedTransaction>) =
            predictSpending(
                activeSpends = activeSpends,
                archivedTransactions = archivedRows,
                recurringTemplates = emptyList(),
                pendingRecurringCharges = emptyList(),
                today = today,
                period = PredictionPeriod.CUSTOM,
                lookback = PredictionLookback.ALL,
                customStart = LocalDate.of(2027, 1, 16),
                customEnd = LocalDate.of(2027, 1, 22),
            )!!
        val withDuplicate = project(listOf(active), listOf(archivedRow))
        val activeOnly = project(listOf(active), emptyList())
        val archivedOnly = project(emptyList(), listOf(archivedRow))
        assertEquals(0, withDuplicate.total.compareTo(activeOnly.total))
        assertEquals(0, withDuplicate.total.compareTo(archivedOnly.total))
    }

    @Test
    fun fallsBackToAvailableHistoryWhenLookbackIsNarrower() {
        val today = LocalDate.of(2027, 1, 15)
        val old = listOf(spend("100", LocalDate.of(2025, 1, 10), category = "FOOD"))
        val prediction = predictSpending(
            activeSpends = old,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.SIX,
        )!!
        assertEquals(LocalDate.of(2025, 1, 10), prediction.historyFrom)
        assertTrue(prediction.total > BigDecimal.ZERO)
    }

    @Test
    fun returnsNullWithoutHistoryOrRecurringAndSupportsRecurringOnly() {
        val today = LocalDate.of(2027, 1, 15)
        assertNull(
            predictSpending(
                activeSpends = emptyList(),
                archivedTransactions = emptyList(),
                recurringTemplates = emptyList(),
                pendingRecurringCharges = emptyList(),
                today = today,
                period = PredictionPeriod.NEXT_30_DAYS,
            )
        )
        val recurringOnly = predictSpending(
            activeSpends = emptyList(),
            archivedTransactions = emptyList(),
            recurringTemplates = listOf(
                template(id = 3, amount = "200", anchor = LocalDate.of(2026, 12, 20), next = LocalDate.of(2027, 1, 20)),
            ),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
        )
        assertNotNull(recurringOnly)
        recurringOnly!!
        assertEquals(BigDecimal("200.00"), recurringOnly.recurringTotal)
        assertEquals(BigDecimal.ZERO.setScale(2), recurringOnly.variableTotal)
        assertNull(recurringOnly.historyFrom)
    }

    @Test
    fun ignoresDeletedAndNonSpendRows() {
        val today = LocalDate.of(2027, 1, 15)
        val rows = listOf(
            spend("100", LocalDate.of(2027, 1, 10), category = "FOOD"),
            spend("500", LocalDate.of(2027, 1, 10), category = "FOOD", type = TransactionType.INCOME),
            spend("400", LocalDate.of(2027, 1, 10), category = "FOOD", deleted = true),
        )
        val prediction = predictSpending(
            activeSpends = rows,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.CUSTOM,
            lookback = PredictionLookback.ALL,
            customStart = today.plusDays(1),
            customEnd = today.plusDays(1),
        )!!
        assertTrue(prediction.total < BigDecimal("100.00"))
        assertEquals(LocalDate.of(2027, 1, 10), prediction.historyFrom)
    }

    @Test
    fun recencyWeightingReactsToRecentBehaviourWithTwoYearsOfHistory() {
        val today = LocalDate.of(2027, 1, 15)
        val history = buildList {
            var date = today.minusDays(730)
            while (date.isBefore(today)) {
                val recent = !date.isBefore(today.minusDays(60))
                add(spend(if (recent) "100" else "10", date, category = "FOOD"))
                date = date.plusDays(1)
            }
        }
        val prediction = predictSpending(
            activeSpends = history,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.ALL,
        )!!
        assertEquals(730, prediction.historySampleSize)
        assertEquals(PredictionConfidence.HIGH, prediction.confidence)
        // Flat two-year average would be about 17.40/day; recent behaviour must pull it up.
        assertTrue(prediction.averagePerDay > BigDecimal("25.00"))
        assertTrue(prediction.total > BigDecimal("750.00"))
        assertTrue(prediction.lowTotal <= prediction.total)
        assertTrue(prediction.highTotal >= prediction.total)
    }

    @Test
    fun shortHistoryGetsWideRangeAndLowConfidence() {
        val today = LocalDate.of(2027, 1, 15)
        val prediction = predictSpending(
            activeSpends = listOf(spend("100", today.minusDays(3), category = "FOOD")),
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.ALL,
        )!!
        assertEquals(PredictionConfidence.LOW, prediction.confidence)
        assertTrue(prediction.lowTotal < prediction.total)
        assertTrue(prediction.highTotal > prediction.total)
        assertTrue(prediction.lowTotal >= BigDecimal.ZERO)
        assertTrue(prediction.total < BigDecimal("2000.00"))
    }

    @Test
    fun learnsDayOfMonthCycleFromLongHistory() {
        val today = LocalDate.of(2027, 1, 15)
        val history = buildList {
            var date = today.minusDays(730)
            while (date.isBefore(today)) {
                add(spend("10", date, category = "FOOD"))
                if (date.dayOfMonth == 1) {
                    add(spend("500", date, category = "SHOPPING"))
                }
                date = date.plusDays(1)
            }
        }
        val prediction = predictSpending(
            activeSpends = history,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_MONTH,
            lookback = PredictionLookback.TWENTY_FOUR,
        )!!
        assertEquals(PredictionConfidence.HIGH, prediction.confidence)
        val first = prediction.days.first { it.date == LocalDate.of(2027, 2, 1) }
        val nextMonday = prediction.days.first { it.date == LocalDate.of(2027, 2, 8) }
        assertTrue(first.amount > nextMonday.amount)
    }

    @Test
    fun detectsRecurringChargeFromHistoryWithoutCreatingTemplate() {
        val today = LocalDate.of(2027, 1, 15)
        val history = listOf(
            spend("500", LocalDate.of(2026, 8, 20), category = "BILLS", comment = "Rent"),
            spend("500", LocalDate.of(2026, 9, 20), category = "BILLS", comment = "Rent"),
            spend("500", LocalDate.of(2026, 10, 20), category = "BILLS", comment = "Rent"),
            spend("500", LocalDate.of(2026, 11, 20), category = "BILLS", comment = "Rent"),
            spend("500", LocalDate.of(2026, 12, 20), category = "BILLS", comment = "Rent"),
        )
        val prediction = predictSpending(
            activeSpends = history,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.ALL,
        )!!
        assertEquals(1, prediction.detectedRecurring.size)
        val detected = prediction.detectedRecurring.first()
        assertEquals("Rent", detected.comment)
        assertEquals(PredictionRecurringCadence.MONTHLY, detected.cadence)
        assertEquals(0, detected.amount.compareTo(BigDecimal("500.00")))
        assertEquals(LocalDate.of(2027, 1, 20), detected.nextExpectedDate)
        assertEquals(5, detected.occurrences)
        // Treated as fixed for this forecast only; variable history excludes the detected rows.
        assertEquals(0, prediction.variableTotal.compareTo(BigDecimal.ZERO))
        assertEquals(0, prediction.recurringTotal.compareTo(BigDecimal("500.00")))
        assertTrue(prediction.days.first { it.date == LocalDate.of(2027, 1, 20) }.recurring > BigDecimal.ZERO)
    }

    @Test
    fun learnsIncomeCycleWithoutDayOfMonthModelForShorterHistory() {
        val today = LocalDate.of(2027, 1, 15)
        val rows = buildList {
            var date = today.minusDays(120)
            while (date.isBefore(today)) {
                add(
                    spend(
                        if (date.dayOfMonth >= 15) "80" else "10",
                        date,
                        category = "FOOD",
                    )
                )
                if (date.dayOfMonth == 15) {
                    add(spend("1000", date, comment = "Salary", type = TransactionType.INCOME))
                }
                date = date.plusDays(1)
            }
        }
        val prediction = predictSpending(
            activeSpends = rows.filter { it.type == TransactionType.SPENT },
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.ALL,
            activeTransactions = rows,
        )!!
        assertEquals(15, prediction.explanation.incomeDay)
        assertTrue(prediction.explanation.incomeCycleAdjusted)
        assertTrue(!prediction.explanation.dayOfMonthAdjusted)
    }

    @Test
    fun backtestProducesRollingOriginMetricsAndCoverage() {
        val today = LocalDate.of(2027, 1, 15)
        val history = buildList {
            var date = today.minusDays(200)
            while (date.isBefore(today)) {
                val weekend = date.dayOfWeek.value >= 6
                add(spend(if (weekend) "40" else "20", date, category = "FOOD"))
                if (date.dayOfMonth % 10 == 0) add(spend("15", date, category = "SHOPPING"))
                date = date.plusDays(1)
            }
        }
        val result = runPredictionBacktest(
            activeSpends = history,
            archivedTransactions = emptyList(),
            today = today,
            lookback = PredictionLookback.ALL,
            horizonDays = 7,
            origins = 2,
            stepDays = 7,
        )
        assertEquals(2, result.samples.size)
        assertTrue(result.samples.all { it.range.to < today })
        assertTrue(result.mae >= BigDecimal.ZERO)
        assertTrue(result.wapePercent!! >= BigDecimal.ZERO)
        assertTrue(result.intervalCoveragePercent in 0..100)
    }

    @Test
    fun backtestWithNoActualSpendingHasNoPercentageError() {
        val today = LocalDate.of(2027, 1, 15)
        val history = (50..100).map { days ->
            spend("20", today.minusDays(days.toLong()), comment = "food")
        }
        val result = runPredictionBacktest(
            activeSpends = history,
            archivedTransactions = emptyList(),
            today = today,
            lookback = PredictionLookback.ALL,
            horizonDays = 7,
            origins = 1,
            stepDays = 7,
        )
        assertEquals(1, result.samples.size)
        assertTrue(result.samples.single().predicted > BigDecimal.ZERO)
        assertEquals(BigDecimal.ZERO.setScale(2), result.samples.single().actual)
        assertNull(result.wapePercent)
    }

    @Test
    fun oldRecurringPatternIsNotProjectedIndefinitely() {
        val today = LocalDate.of(2027, 1, 15)
        val history = listOf(180L, 150L, 120L).map {
            spend("50", today.minusDays(it), comment = "Old subscription")
        } + spend("10", today.minusDays(1), comment = "Food")
        val prediction = predictSpending(
            activeSpends = history,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
        )!!
        assertTrue(prediction.detectedRecurring.isEmpty())
        assertEquals(BigDecimal.ZERO.setScale(2), prediction.recurringTotal)
    }

    @Test
    fun lessThanNinetyDaysNeverGetsMediumConfidence() {
        val today = LocalDate.of(2027, 1, 15)
        val history = (1..70).map { spend("10", today.minusDays(it.toLong())) }
        val prediction = predictSpending(
            activeSpends = history,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
        )!!
        assertEquals(PredictionConfidence.LOW, prediction.confidence)
    }

    @Test
    fun defaultBacktestWindowsDoNotOverlap() {
        val today = LocalDate.of(2027, 1, 15)
        val history = (1..300).map { spend("10", today.minusDays(it.toLong())) }
        val result = runPredictionBacktest(
            activeSpends = history,
            archivedTransactions = emptyList(),
            today = today,
            lookback = PredictionLookback.ALL,
        )
        assertEquals(4, result.samples.size)
        assertTrue(result.samples.zipWithNext().all { (first, second) ->
            first.range.to.isBefore(second.range.from)
        })
    }

    @Test
    fun staleRecordingHistoryHasLowConfidence() {
        val today = LocalDate.of(2027, 1, 15)
        val history = (45..245).map { spend("10", today.minusDays(it.toLong())) }
        val prediction = predictSpending(
            activeSpends = history,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
        )!!
        assertEquals(PredictionConfidence.LOW, prediction.confidence)
    }

    @Test
    fun safeDailySpendReservesForecastAndNeverGoesNegative() {
        val today = LocalDate.of(2027, 1, 15)
        val prediction = predictSpending(
            activeSpends = listOf(spend("10", LocalDate.of(2027, 1, 10), category = "FOOD")),
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.ALL,
        )!!
        val budget = BigDecimal("500")
        val leftover = budget.subtract(prediction.total)
        val expected = if (leftover > BigDecimal.ZERO) {
            leftover.divide(BigDecimal(prediction.days.size), 2, java.math.RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO.setScale(2)
        }
        assertEquals(0, safeDailySpend(budget, prediction).compareTo(expected))
        assertEquals(0, safeDailySpend(BigDecimal.ZERO, prediction).compareTo(BigDecimal.ZERO))
    }

    @Test
    fun accuracyErrorPercentHandlesActualAndEmptyRanges() {
        assertEquals(
            0,
            accuracyErrorPercent(BigDecimal("100"), BigDecimal("80"))
                .compareTo(BigDecimal("25.00")),
        )
        assertEquals(
            0,
            accuracyErrorPercent(BigDecimal.ZERO, BigDecimal.ZERO)
                .compareTo(BigDecimal.ZERO),
        )
        assertEquals(
            0,
            accuracyErrorPercent(BigDecimal("5"), BigDecimal.ZERO)
                .compareTo(BigDecimal("100.00")),
        )
    }

    @Test
    fun mergesCustomCategoryTyposFromHistory() {
        val today = LocalDate.of(2027, 1, 15)
        val history = buildList {
            var date = today.minusDays(90)
            var index = 0
            while (date.isBefore(today)) {
                val category = if (index % 2 == 0) "Restaurant" else "Resturant"
                add(spend("25", date, category = category, comment = "Lunch"))
                date = date.plusDays(1)
                index++
            }
        }
        val prediction = predictSpending(
            activeSpends = history,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.ALL,
        )!!
        val customCategories = prediction.categories.filter { it.key is CategoryKey.Custom }
        assertEquals(1, customCategories.size)
        assertEquals("Restaurant", (customCategories.first().key as CategoryKey.Custom).name)
        assertEquals(0, customCategories.first().amount.compareTo(prediction.total))
    }

    @Test
    fun downweightsOneOffAnomalyDaysInHistory() {
        val today = LocalDate.of(2027, 1, 15)
        val history = buildList {
            var date = LocalDate.of(2026, 10, 1)
            while (date.isBefore(today)) {
                add(spend("10", date, category = "FOOD"))
                if (date == LocalDate.of(2026, 11, 12)) {
                    add(spend("5000", date, category = "SHOPPING"))
                }
                date = date.plusDays(1)
            }
        }
        val prediction = predictSpending(
            activeSpends = history,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.ALL,
        )!!
        assertEquals(1, prediction.explanation.anomaliesDownweighted)
        assertTrue(prediction.variableTotal < BigDecimal("1000"))
    }

    @Test
    fun budgetComplianceHistoryExposesRisk() {
        fun period(start: LocalDate, finish: LocalDate) = BudgetPeriod(
            budget = BigDecimal("100"),
            startDate = start.toDate(),
            finishDate = finish.toDate(),
            actualFinishDate = null,
            currencyCode = "USD",
            totalSpent = BigDecimal.ZERO,
        )
        val today = LocalDate.of(2027, 1, 15)
        val periods = listOf(
            period(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)),
            period(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)),
            period(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)),
        )
        val spends = listOf(
            spend("50", LocalDate.of(2026, 10, 15), category = "FOOD"),
            spend("120", LocalDate.of(2026, 11, 15), category = "FOOD"),
            spend("140", LocalDate.of(2026, 12, 15), category = "FOOD"),
        )
        val atRisk = predictSpending(
            activeSpends = spends,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.ALL,
            budgetPeriods = periods,
        )!!
        assertEquals(3, atRisk.explanation.completedBudgetPeriods)
        assertEquals(2, atRisk.explanation.overspentBudgetPeriods)
        assertEquals(PredictionBudgetRisk.AT_RISK, atRisk.explanation.budgetRisk)

        val onTrack = predictSpending(
            activeSpends = spends.take(1),
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.ALL,
            budgetPeriods = periods.take(1),
        )!!
        assertEquals(1, onTrack.explanation.completedBudgetPeriods)
        assertEquals(0, onTrack.explanation.overspentBudgetPeriods)
        assertEquals(PredictionBudgetRisk.ON_TRACK, onTrack.explanation.budgetRisk)
    }

    @Test
    fun namedPurchasesUseHistoryNamesStartTodayAndReconcileTotals() {
        val today = LocalDate.of(2027, 1, 15)
        val history = listOf(
            spend("120", LocalDate.of(2027, 1, 1), category = "TRANSPORT", comment = "Petrol"),
            spend("80", LocalDate.of(2027, 1, 2), category = "TRANSPORT", comment = "Petrol"),
            spend("20", LocalDate.of(2027, 1, 3), category = "FOOD", comment = "Tea"),
            spend("15", LocalDate.of(2027, 1, 4), category = "FOOD", comment = "Tea"),
            spend("300", LocalDate.of(2027, 1, 5), category = "GROCERIES", comment = "Groceries"),
            // future row must be excluded from history-driven forecast
            spend("9999", LocalDate.of(2027, 1, 20), category = "SHOPPING", comment = "Future"),
        )
        val rent = template(
            id = 9,
            amount = "500",
            anchor = LocalDate.of(2026, 12, 15),
            next = LocalDate.of(2027, 1, 15),
            category = "BILLS",
            comment = "Rent",
        )
        val pending = listOf(
            spend("500", LocalDate.of(2027, 1, 15), category = "BILLS", comment = "Rent", recurringTemplateId = 9),
        )
        val prediction = predictSpending(
            activeSpends = history,
            archivedTransactions = emptyList(),
            recurringTemplates = listOf(rent),
            pendingRecurringCharges = pending,
            today = today,
            period = PredictionPeriod.CUSTOM,
            lookback = PredictionLookback.ALL,
            customStart = today,
            customEnd = today.plusDays(2),
        )!!

        assertEquals(today, prediction.range.from)
        val firstDay = prediction.days.first { it.date == today }
        val names = prediction.days.flatMap { day -> day.purchases.map { it.name } }.toSet()
        assertTrue(names.contains("Petrol") || names.contains("Tea") || names.contains("Groceries"))
        assertTrue(names.contains("Rent"))
        assertTrue(names.none { it == "Future" })
        assertTrue(prediction.days.all { day -> day.purchases.all { it.amount > BigDecimal.ZERO } })

        val recurringRent = firstDay.purchases.filter { it.name == "Rent" }
        assertEquals(1, recurringRent.size)
        assertEquals(BigDecimal("500.00"), recurringRent.first().amount)

        prediction.days.forEach { day ->
            val purchaseSum = day.purchases.fold(BigDecimal.ZERO) { acc, p -> acc + p.amount }
            val categorySum = day.categories.fold(BigDecimal.ZERO) { acc, c -> acc + c.amount }
            assertEquals(0, categorySum.compareTo(day.amount))
            if (day.purchases.isNotEmpty()) {
                assertEquals(0, purchaseSum.compareTo(day.amount))
            }
            assertEquals(0, day.variable.add(day.recurring).compareTo(day.amount))
        }
    }

    @Test
    fun namedForecastNoHistoryHasNoFabricatedPurchases() {
        val today = LocalDate.of(2027, 1, 15)
        val prediction = predictSpending(
            activeSpends = emptyList(),
            archivedTransactions = emptyList(),
            recurringTemplates = listOf(
                template(id = 3, amount = "200", anchor = LocalDate.of(2026, 12, 15), next = LocalDate.of(2027, 1, 15), comment = "Rent"),
            ),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
        )!!
        assertEquals(today, prediction.range.from)
        assertTrue(prediction.days.first().purchases.all { it.name.isNotBlank() })
        assertTrue(prediction.days.first().purchases.any { it.name == "Rent" && it.isRecurring })
    }

    @Test
    fun mergesMerchantTyposForRecurringDetection() {
        val today = LocalDate.of(2027, 1, 15)
        val history = listOf(
            spend("15", LocalDate.of(2026, 8, 20), category = "ENTERTAINMENT", comment = "Netflix"),
            spend("15", LocalDate.of(2026, 9, 20), category = "ENTERTAINMENT", comment = "Netflx"),
            spend("15", LocalDate.of(2026, 10, 20), category = "ENTERTAINMENT", comment = "Netflix"),
            spend("15", LocalDate.of(2026, 11, 20), category = "ENTERTAINMENT", comment = "Netflx"),
            spend("15", LocalDate.of(2026, 12, 20), category = "ENTERTAINMENT", comment = "Netflix"),
            spend("15", LocalDate.of(2027, 1, 5), category = "ENTERTAINMENT", comment = "Netflix!"),
        )
        val prediction = predictSpending(
            activeSpends = history,
            archivedTransactions = emptyList(),
            recurringTemplates = emptyList(),
            pendingRecurringCharges = emptyList(),
            today = today,
            period = PredictionPeriod.NEXT_30_DAYS,
            lookback = PredictionLookback.ALL,
        )!!
        assertEquals(1, prediction.detectedRecurring.size)
        val detected = prediction.detectedRecurring.first()
        assertEquals("Netflix", detected.comment)
        assertEquals(6, detected.occurrences)
        assertEquals(0, prediction.variableTotal.compareTo(BigDecimal.ZERO))
    }
}
