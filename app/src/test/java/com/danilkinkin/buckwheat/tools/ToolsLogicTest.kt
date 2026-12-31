package com.danilkinkin.buckwheat.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class ToolsLogicTest {
    private val today = LocalDate.of(2026, 3, 15)

    @Test fun periodCycleKindsResolveInclusiveWindows() {
        assertEquals(null to null, PeriodCycleConfig(kind = CycleKind.ALL_TIME).resolve(today))
        assertEquals(LocalDate.of(2026, 2, 14) to today,
            PeriodCycleConfig(kind = CycleKind.PAST_DAYS, pastDays = 30).resolve(today))
        assertEquals(LocalDate.of(2026, 3, 1) to LocalDate.of(2026, 3, 31),
            PeriodCycleConfig(kind = CycleKind.CYCLE, every = 1, unit = CycleUnit.MONTH,
                start = LocalDate.of(2026, 1, 1)).resolve(today))
        assertEquals(LocalDate.of(2026, 3, 11) to LocalDate.of(2026, 3, 20),
            PeriodCycleConfig(kind = CycleKind.CYCLE, every = 10, unit = CycleUnit.DAY,
                start = LocalDate.of(2026, 3, 1)).resolve(LocalDate.of(2026, 3, 15)))
        assertEquals(LocalDate.of(2026, 2, 1) to LocalDate.of(2026, 3, 31),
            PeriodCycleConfig(kind = CycleKind.DATE_RANGE, rangeFrom = LocalDate.of(2026, 2, 1),
                rangeTo = LocalDate.of(2026, 3, 31)).resolve(today))
    }

    @Test fun periodCycleRoundTrips() {
        val config = PeriodCycleConfig(CycleKind.DATE_RANGE, 2, CycleUnit.WEEK,
            LocalDate.of(2026, 1, 5), LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28), 14)
        assertEquals(config, PeriodCycleConfig.decode(config.encode()))
        assertEquals(PeriodCycleConfig(), PeriodCycleConfig.decode("garbage"))
    }

    @Test fun dashboardConfigPersistsOrderVisibilityPinsAndCycles() {
        val c = DashboardConfig(enabled = true)
            .withVisibility("week", false)
            .move("budget", 2)
            .withFullScreen("trends", true)
            .withPinnedGoal(7, true)
            .withPinnedAccount(3, true)
            .withCycle("trends", PeriodCycleConfig(kind = CycleKind.PAST_DAYS, pastDays = 7))
        assertEquals(c, DashboardConfig.decode(c.encode()))
        assertEquals(listOf("highlights", "week", "budget"), c.orderedKeys().take(3))
        assertFalse(c.isVisible("week"))
        assertTrue(c.fullScreen.contains("trends"))
    }

    @Test fun naturalQueryParsesAmountsDatesTagsAndCategory() {
        val p = parseNaturalQuery("coffee >100 <=250 #work category:Food date:2026-02", today)
        assertEquals("coffee", p.freeText)
        assertEquals(BigDecimal("100"), p.minAmount)
        assertEquals(BigDecimal("250"), p.maxAmount)
        assertEquals(listOf("work"), p.tags)
        assertEquals("Food", p.category)
        assertEquals(LocalDate.of(2026, 2, 1), p.from)
        assertEquals(LocalDate.of(2026, 2, 28), p.to)
        assertEquals(BigDecimal("10"), parseNaturalQuery("10..50").minAmount)
        assertEquals("12.5", parseNaturalQuery("amount>=12,5").minAmount?.toPlainString())
    }

    @Test fun searchRowMatchingHonoursTextRangesAndFilters() {
        val row = SearchableRow("Lunch", "cafe lunch", "Food", BigDecimal("12.50"),
            LocalDate.of(2026, 2, 10), "work friends")
        assertTrue(row.matchesQuery("lunch >10 #work from:2026-02-01 to:2026-02-28", SearchFilters(), today))
        assertFalse(row.matchesQuery("lunch >20", SearchFilters(), today))
        assertFalse(row.matchesQuery("category:Travel", SearchFilters(), today))
        assertFalse(row.matchesQuery("", SearchFilters(category = "Travel"), today))
        assertTrue(row.matchesQuery("", SearchFilters(minAmount = "10", maxAmount = "13"), today))
    }

    @Test fun associatedTitlesPromoteExactAndSuggest() {
        var list = emptyList<AssociatedTitle>()
        list = upsertAssociatedTitle(list, "Starbucks", "Food", exactMatch = true)
        list = upsertAssociatedTitle(list, "Starbucks Reserve", "Food")
        list = upsertAssociatedTitle(list, "Uber", "Travel")
        assertEquals(3, list.size)
        assertEquals("Uber", list.first().title)
        assertEquals("Food", matchAssociatedTitle(list, "Starbucks")?.category)
        assertNull(matchAssociatedTitle(list, "Star"))
        val promoted = upsertAssociatedTitle(list, "Starbucks", "Food", exactMatch = true)
        assertEquals(3, promoted.size)
        assertEquals("Starbucks", promoted.first().title)
        assertEquals(listOf("Starbucks Reserve"), associatedTitleSuggestions(list, "star").map { it.title })
        assertEquals(2, removeAssociatedTitle(promoted, "Starbucks", "Food").size)
    }

    @Test fun anchorTemplateExtractsValidatesAndPreviews() {
        val template = AnchorTemplate(
            name = "Bank alert", contains = "Bank",
            titleBefore = "at ", titleAfter = " on ",
            amountBefore = "INR ", amountAfter = " spent",
            defaultCategory = "Food",
        )
        assertTrue(template.validationErrors().isEmpty())
        val message = "Bank: card used at Cafe Blue on 12-02. INR 1,234.50 spent."
        val preview = previewAnchorTemplate(template, message)
        assertTrue(preview.matches)
        assertEquals("Cafe Blue", preview.title)
        assertEquals(BigDecimal("1234.50"), preview.amount)
        assertFalse(previewAnchorTemplate(template, "Other message").matches)
        assertFalse(AnchorTemplate("x").validationErrors().isEmpty())
        assertEquals(BigDecimal("12.50"), parseFirstMoney("rs 12,50 only"))
    }

    @Test fun budgetFiltersAndCategoryLimitsCalculate() {
        val filters = BudgetTransactionFilters()
        val spend = FilterableTransaction(BigDecimal("10"), "Food")
        assertTrue(filters.accepts(spend))
        assertFalse(filters.accepts(spend.copy(isIncome = true)))
        assertTrue(filters.copy(includeIncome = true).accepts(spend.copy(isIncome = true)))
        assertFalse(filters.accepts(spend.copy(isDebtOrCredit = true)))
        assertTrue(filters.copy(includeDebtCredit = true).accepts(spend.copy(isDebtOrCredit = true)))
        assertFalse(filters.copy(addedOnly = true).accepts(spend.copy(addedToBudget = false)))
        assertFalse(filters.copy(excludedCategories = setOf("Food")).accepts(spend))
        val toggled = filters.copy(includeIncome = true)
        assertEquals(toggled, BudgetTransactionFilters.decode(toggled.encode()))

        val limits = listOf(
            BudgetCategoryLimit("Food", BigDecimal("500"), LimitMode.ABSOLUTE),
            BudgetCategoryLimit("Travel", BigDecimal("10"), LimitMode.PERCENT),
        )
        val rows = resolveBudgetCategoryRows(limits, BigDecimal("2000"),
            mapOf("Food" to BigDecimal("450"), "Travel" to BigDecimal("220")))
        assertEquals(LimitStatus.NEAR, rows[0].status)
        assertEquals(LimitStatus.OVER, rows[1].status)
        assertEquals(BigDecimal("20.00"), rows[1].over)
        assertEquals(BigDecimal("700.00"), budgetCategoryTotals(rows).first)
        assertEquals(limits, decodeBudgetCategoryLimits(encodeBudgetCategoryLimits(limits)))
    }

    @Test fun selectionHelpersHandleRangesAndDrag() {
        val ids = listOf("a", "b", "c", "d")
        assertEquals(setOf("b", "c", "d"), selectionRange(ids, "b", "d"))
        assertEquals(setOf("b", "c"), selectionRange(ids, "c", "b"))
        assertEquals(setOf("d"), selectionRange(ids, "x", "d"))
        val bounds = listOf(0f to 50f, 50f to 100f)
        assertEquals(1, rowIndexAt(bounds, 75f))
        assertNull(rowIndexAt(bounds, 120f))
        val (visited, added) = nextDragSelection(setOf("a"), "b")
        assertEquals(setOf("a", "b"), visited)
        assertTrue(added)
        assertFalse(nextDragSelection(visited, "b").second)
    }

    @Test fun csvParserPadsRaggedRowsAndDetectsMappingAndDates() {
        val csv = "\uFEFFDate;Amount;Note\n15/03/2026;\"1.234,56\";\"Cafe; lunch\"\n16/03/2026;-20\n"
        val table = parseCsvTable(csv)
        assertEquals(listOf("Date", "Amount", "Note"), table.headers)
        assertEquals(2, table.rows.size)
        assertEquals(listOf("16/03/2026", "-20", ""), table.rows[1])
        val mapping = autoDetectCsvMapping(table)
        assertEquals(0, mapping.dateColumn)
        assertEquals(1, mapping.amountColumn)
        assertEquals(2, mapping.commentColumn)
        assertEquals(CsvDateFormat.DMY_SLASH, detectCsvDateFormat(table.rows.map { it[0] }))
        assertEquals(LocalDate.of(2026, 3, 15), parseCsvDate("15/03/2026", CsvDateFormat.DMY_SLASH))
        assertEquals(LocalDate.of(2026, 3, 15), parseCsvDate("03/15/2026", CsvDateFormat.MDY_SLASH))
        val result = buildCsvImportRows(table, mapping.copy(decimalComma = true))
        assertEquals(2, result.rows.size)
        assertFalse(result.hasErrors)
        assertEquals("Cafe; lunch", result.rows[0].comment)
        assertTrue(result.rows[1].isIncome)
        val withBlank = buildCsvImportRows(parseCsvTable("date,amount\n,10\n2026-01-01,\n"), autoDetectCsvMapping(CsvTable(listOf("date", "amount"), emptyList())))
        assertEquals(0, withBlank.rows.size)
        assertTrue(sampleCsvTemplate().startsWith("date,amount"))
        assertFalse(CsvColumnMapping().errors().isEmpty())
        assertEquals(mapping, CsvColumnMapping.decode(mapping.encode()))
    }

    @Test fun billSplitterHandlesPercentMultiplierCustomAndSettlement() {
        val people = listOf(
            SplitPerson("a", "A"),
            SplitPerson("b", "B"),
            SplitPerson("c", "C", percent = BigDecimal("50")),
        )
        val result = computeBillSplit(people, listOf(
            BillItem("i1", "Pizza", BigDecimal("100")),
            BillItem("i2", "Custom", BigDecimal("30"), evenSplit = false,
                customShares = mapOf("a" to BigDecimal("10"))),
        ))
        // Even split: c gets 50 of percent pool, a/b share remaining 50 => 25 each. Custom adds 10 to a.
        assertEquals(0, result.personTotals["a"]!!.compareTo(BigDecimal("35")))
        assertEquals(0, result.personTotals["b"]!!.compareTo(BigDecimal("25")))
        assertEquals(0, result.personTotals["c"]!!.compareTo(BigDecimal("50")))
        assertEquals(0, result.unassigned.compareTo(BigDecimal("20")))
        val plan = settleBill(mapOf("a" to BigDecimal("35"), "b" to BigDecimal("25"), "c" to BigDecimal("50")))
        assertTrue(plan.isNotEmpty())
        assertTrue(plan.any { it.first == "b" && it.second == "c" })
    }

    @Test fun automationParsesJsonQueryAndMessage() {
        val json = parseAutomationInput("{\"amount\":\"250.50\",\"title\":\"Dinner\",\"category\":\"Food\",\"date\":\"2026-02-10\"}")
        assertTrue(json.isValid)
        assertEquals(BigDecimal("250.50"), json.amount)
        assertEquals("Dinner", json.title)
        assertEquals(LocalDate.of(2026, 2, 10), json.date)
        val query = parseAutomationInput("amount=40&name=Taxi&wallet=Cash")
        assertEquals(BigDecimal("40"), query.amount)
        assertEquals("Taxi", query.title)
        assertEquals("Cash", query.account)
        val msg = parseAutomationInput("Paid 99.50 at Cafe")
        assertEquals(BigDecimal("99.50"), msg.amount)
        assertNotNull(msg.messageToParse)
        assertEquals(json, AutomationDraft.decode(json.encode())?.copy(date = LocalDate.of(2026, 2, 10)))
        assertFalse(AutomationDraft().isValid)
    }

    @Test fun goalsLoansAndExtras() {
        val p = goalProgress(BigDecimal("1000"), BigDecimal("200"), BigDecimal("300"))
        assertEquals(0, p.remaining.compareTo(BigDecimal("500")))
        assertFalse(p.completed)
        assertEquals(0.5f, p.fraction, 0.001f)
        assertTrue(goalProgress(BigDecimal("100"), BigDecimal("100"), BigDecimal.ZERO).completed)
        assertEquals(LoanPolarity.LENT, loanPolarityFor(income = true, isLoan = true))
        assertEquals(LoanPolarity.BORROWED, loanPolarityFor(income = false, isLoan = true))
        assertEquals(LoanPolarity.NONE, loanPolarityFor(income = true, isLoan = false))
        assertEquals(0, loanOutstanding(BigDecimal("100"), BigDecimal("30")).compareTo(BigDecimal("70")))
        assertEquals(0, loanPaidBackAmount(listOf(BigDecimal("10"), BigDecimal("-5")), LoanPolarity.LENT)
            .compareTo(BigDecimal("15")))

        val extras = ToolsExtras(
            customNumberFormat = "#,##0.00", keypadLayout = KeypadLayout.LAYOUT_789,
            extraZeroButton = false, percentPrecision = 2, firstDayOfWeek = 7, use24Hour = false,
            haptics = false, animationMode = AnimationMode.MINIMAL, batterySaverSkipAnimations = false,
            textContrast = TextContrast.HIGH,
        )
        assertEquals(extras, ToolsExtras.decode(extras.encode()))
        assertEquals("1,234.50", extras.fastNumberFormat(BigDecimal("1234.5")))
        assertEquals("1234.5", ToolsExtras().fastNumberFormat(BigDecimal("1234.5")))
        assertEquals(KeypadLayout.LAYOUT_789, ToolsExtras().keypadLayout)
        assertEquals(false, ToolsExtras().extraZeroButton)
    }

    @Test fun goalLoansCodecKeepsOnlyActivePolarities() {
        val encoded = encodeGoalLoans(mapOf(1L to LoanPolarity.LENT, 2L to LoanPolarity.BORROWED, 3L to LoanPolarity.NONE))
        assertEquals(mapOf(1L to LoanPolarity.LENT, 2L to LoanPolarity.BORROWED), decodeGoalLoans(encoded))
        assertEquals(emptyMap<Long, LoanPolarity>(), decodeGoalLoans(null))
        assertEquals(emptyMap<Long, LoanPolarity>(), decodeGoalLoans("bad:entry\u001e:xx"))
    }

    @Test fun linkedGoalContributionsSumsOnlyMatchingAllocationRows() {
        val marker = goalAllocationComment(" Trip ")
        assertEquals("\u2192 Trip", marker)
        val rows = listOf(
            marker to BigDecimal("120.50"),
            "\u2192 Trip" to BigDecimal("79.50"),
            "\u2192 Other" to BigDecimal("500"),
            "Trip" to BigDecimal("10"),
            "" to BigDecimal("25"),
        )
        assertEquals(0, linkedGoalContributions("Trip", rows).compareTo(BigDecimal("200.00")))
        assertEquals(0, linkedGoalContributions("Missing", rows).compareTo(BigDecimal.ZERO))
    }

    @Test fun goalLoanTotalsUseOppositeDirectionMarkerRows() {
        val marker = goalAllocationComment("Car loan")
        val rows = listOf(
            GoalLoanRow(marker, BigDecimal("1000"), false),
            GoalLoanRow(marker, BigDecimal("200"), true),
            GoalLoanRow(marker, BigDecimal("300"), true),
            GoalLoanRow(goalAllocationComment("Other"), BigDecimal("999"), true),
            GoalLoanRow("Car loan", BigDecimal("50"), true),
        )

        val lent = goalLoanTotals(BigDecimal("1000"), "Car loan", rows, LoanPolarity.LENT)
        assertEquals(0, lent.principal.compareTo(BigDecimal("1000")))
        assertEquals(0, lent.paidBack.compareTo(BigDecimal("500")))
        assertEquals(0, lent.outstanding.compareTo(BigDecimal("500")))
        assertEquals(0.5f, lent.fraction, 0.001f)

        val borrowedRows = listOf(
            GoalLoanRow(marker, BigDecimal("1000"), true),
            GoalLoanRow(marker, BigDecimal("400"), false),
            GoalLoanRow(marker, BigDecimal("100"), false),
        )
        val borrowed = goalLoanTotals(BigDecimal("1000"), "Car loan", borrowedRows, LoanPolarity.BORROWED)
        assertEquals(0, borrowed.paidBack.compareTo(BigDecimal("500")))
        assertEquals(0, borrowed.outstanding.compareTo(BigDecimal("500")))

        val none = goalLoanTotals(BigDecimal("1000"), "Car loan", rows, LoanPolarity.NONE)
        assertEquals(0, none.paidBack.compareTo(BigDecimal.ZERO))
        assertEquals(0, none.outstanding.compareTo(BigDecimal("1000")))
    }

    @Test fun priorityBudgetLimitRowsSortsSeverityAndCapsCount() {
        val rows = listOf(
            BudgetCategoryLimitRow("Home", BigDecimal("1000"), BigDecimal("10")),
            BudgetCategoryLimitRow("Transport", BigDecimal("200"), BigDecimal("170")),
            BudgetCategoryLimitRow("Fun", BigDecimal("50"), BigDecimal("60")),
            BudgetCategoryLimitRow("Food", BigDecimal("100"), BigDecimal("120")),
        )

        val top = priorityBudgetLimitRows(rows, 3)
        assertEquals(listOf("Food", "Fun", "Transport"), top.map { it.category })
        assertEquals(emptyList<String>(), priorityBudgetLimitRows(rows, 0).map { it.category })
    }

    @Test fun budgetFilterPreviewCountsAndSumsAcceptedRows() {
        val rows = listOf(
            FilterableTransaction(BigDecimal("100"), "Food"),
            FilterableTransaction(BigDecimal("250"), "Salary", isIncome = true),
            FilterableTransaction(BigDecimal("40"), "Food", isTransfer = true),
            FilterableTransaction(BigDecimal("60"), "Travel"),
        )
        val defaults = budgetFilterPreview(rows, BudgetTransactionFilters())
        assertEquals(2, defaults.includedCount)
        assertEquals(4, defaults.totalCount)
        assertEquals(0, defaults.total.compareTo(BigDecimal("160")))

        val inclusive = budgetFilterPreview(
            rows,
            BudgetTransactionFilters(includeIncome = true, includeTransfers = true, excludedCategories = setOf("Travel")),
        )
        assertEquals(3, inclusive.includedCount)
        assertEquals(0, inclusive.total.compareTo(BigDecimal("390")))
    }

    @Test fun formatPercentUsesConfiguredPrecision() {
        assertEquals("12%", formatPercent(12.0, 0, java.util.Locale.US))
        assertEquals("12.5%", formatPercent(12.5, 1, java.util.Locale.US))
        assertEquals("12.50%", formatPercent(12.5, 2, java.util.Locale.US))
    }
}
