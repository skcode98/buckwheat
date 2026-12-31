package com.danilkinkin.buckwheat.wealth

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import java.io.File
import java.time.YearMonth
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rUS-w320dp-h568dp-mdpi")
class WealthVisualTest {
    @get:Rule val compose = createComposeRule()

    private fun capture(name: String) {
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val output = File("build/reports/wealth/$name.png")
        output.parentFile.mkdirs()
        output.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test fun compactHousehold() {
        val month = YearMonth.now()
        val rows = listOf(
            Entry(month, Group.ACCOUNT, 1, "Bank", balance = 3800000, basis = 500000),
            Entry(month, Group.INCOME, 2, "Salary", actual = 5000000),
            Entry(month, Group.HOME, 3, "Rent", day = 10, plan = 1600000),
            Entry(month, Group.SAVING, 4, "Savings", actual = 400000)
        )
        compose.setContent {
            BuckwheatTheme { WealthScreen(Book(rows, busy = false, revision = 1)) {} }
        }
        capture("home")
        compose.onNodeWithContentDescription("8% of income saved or invested").assertIsDisplayed()
        compose.onNodeWithText("How?").performClick()
        compose.onNodeWithText("Recorded balance").assertExists()
        compose.onNodeWithText("Hide").performClick()
        for (label in listOf("Accounts", "Planning", "Insights", "Add entry")) {
            compose.onAllNodesWithText(label)[0].performClick()
            if (label != "Add entry") compose.onAllNodesWithText(label)[0].assertIsSelected()
            if (label != "Add entry") capture(label)
        }
        compose.onNodeWithText("Expense").performClick()
        compose.onNodeWithText("Personal expenses", substring = true).assertExists()
    }

    @Test fun compactQuickActions() {
        var selected: Group? = null
        compose.setContent {
            BuckwheatTheme {
                androidx.compose.material3.Surface {
                    androidx.compose.foundation.layout.Column { QuickActions { selected = it } }
                }
            }
        }
        compose.onNodeWithText("All categories").assertIsDisplayed()
        capture("Add-entry")
        compose.onNodeWithText("Transfer").performClick()
        check(selected == Group.TRANSFER)
    }

    @Test fun maturityEditReturnsToEventMonth() {
        val month = YearMonth.now()
        val source = month.minusMonths(1)
        val entry = Entry(source, Group.INSURANCE, 1, "Policy", balance = 50000, end = month.atDay(7))
        compose.setContent { BuckwheatTheme { WealthScreen(Book(listOf(entry), busy = false, revision = 1)) {} } }
        compose.onNodeWithContentDescription("Calendar").performClick()
        compose.onNodeWithText("7").performClick().assertIsSelected()
        compose.onNodeWithText("Policy").performScrollTo().performClick()
        compose.onNodeWithText("Entry from $source").assertExists()
        compose.onNodeWithText("Edit entry").performClick()
        compose.onNodeWithText("Policy").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Policy").assertExists()
        capture("maturity")
    }

    @Test fun compactReportNavigation() {
        val month = YearMonth.now()
        val rows = listOf(
            Entry(month, Group.ACCOUNT, 1, "Bank", balance = 3500000),
            Entry(month, Group.HOME, 2, "Rent", day = 5, plan = 1200000, actual = 900000),
            Entry(month, Group.INCOME, 3, "Salary", actual = 3000000, day = 1),
            Entry(month, Group.INVEST, 4, "Index SIP", balance = 300000, day = 5),
            Entry(month, Group.INVEST, 5, "Gold", balance = 100000),
            Entry(month, Group.LOAN, 6, "Car", balance = 800000, months = 8, day = 12, plan = 110000),
            Entry(month, Group.GOAL, 7, "House", basis = 500000, balance = 100000)
        )
        compose.setContent { BuckwheatTheme { WealthScreen(Book(rows, busy = false, revision = 1)) {} } }
        fun verifyReport(title: String) {
            compose.onAllNodesWithText(title)[0].assertIsDisplayed()
            if (title == "Monthly review") {
                compose.onNodeWithText("Income received").assertIsDisplayed()
                compose.onNodeWithText("Insurance premiums").assertDoesNotExist()
            }
            capture(title.replace(" ", "-"))
            when (title) {
                "Calendar" -> {
                    compose.onNodeWithText("5").performClick()
                    capture("calendar-selected")
                    compose.onNodeWithText("Salary").assertDoesNotExist()
                    compose.onNodeWithText("Index SIP").assertExists()
                }
                "Portfolio" -> {
                    compose.onNodeWithText("75%").assertExists()
                    compose.onNode(hasText(money(400000)) and
                        hasAnyAncestor(hasAnyDescendant(hasText("Investment mix")) and
                            !hasAnyDescendant(hasText("Net worth")))).assertIsDisplayed()
                }
                "Goal planner" -> compose.onNodeWithText(money(0)).assertDoesNotExist()
                "Monthly story" -> {
                    compose.onNodeWithContentDescription("1 of 4").performTouchInput { swipeLeft() }
                    compose.onNodeWithContentDescription("2 of 4").assertIsDisplayed()
                    capture("story-spending")
                }
            }
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Add entry").assertIsDisplayed()
        }
        for (title in listOf("Calendar", "Search all months")) {
            compose.onNodeWithContentDescription(title).performClick()
            verifyReport(title)
        }
        for ((tab, titles) in listOf(
            "Planning" to listOf("Payments", "Payday and reserves", "Budget", "Goal planner", "Debt tracker", "Calculators"),
            "Insights" to listOf("Monthly review", "Portfolio", "12-month trends", "Year in review", "Undo and backups", "Monthly story")
        )) {
            compose.onNodeWithText(tab).performClick()
            for (title in titles) {
                compose.onNodeWithText(title).performScrollTo().performClick()
                verifyReport(title)
                compose.onNodeWithText(tab).assertIsSelected()
            }
        }
    }

    @Test fun payoffUsesRemainingInstallments() {
        val month = YearMonth.of(2026, 12)
        val loan = Entry(month, Group.LOAN, balance = 20000, plan = 10000, months = 2)
        check(loan.payoffMonth == month.plusMonths(1))
        check(loan.copy(actual = 10000, months = 1).payoffMonth == month.plusMonths(1))
        check(loan.copy(statementDay = 5).payoffMonth == null)
        check(loan.copy(months = 0).payoffMonth == null)
        check(loan.copy(balance = 0).payoffMonth == null)
    }

    @Test fun storyWithoutSnapshotsAndDarkGoals() {
        val month = YearMonth.now()
        compose.setContent {
            BuckwheatTheme(darkTheme = true) {
                androidx.compose.material3.Surface {
                    androidx.compose.foundation.layout.Column {
                        MonthlyStory(listOf(Entry(month, Group.INCOME, actual = 100000)))
                        listOf("Car", "Travel", "Retirement").forEach { GoalArt(it) }
                    }
                }
            }
        }
        repeat(3) { compose.onNodeWithContentDescription("Next highlight").performClick() }
        compose.onNodeWithText("No data").assertIsDisplayed()
        capture("story-dark")
    }

    @Test fun monthlyChartKeepsLossesAndGaps() {
        val month = YearMonth.now()
        val rows = listOf(0L, 1L, 3L, 5L, 6L, 8L, 10L).map {
            Entry(month.minusMonths(it), Group.ACCOUNT, it + 1, "Bank", balance = (4 - it) * 10000)
        }
        compose.setContent { BuckwheatTheme { WealthScreen(Book(rows, busy = false, revision = 1)) {} } }
        compose.onNodeWithText("Insights").performClick()
        compose.onNodeWithText("12-month trends").performScrollTo().performClick()
        compose.onNodeWithText(money(-60000)).assertExists()
        capture("trends")
    }

    @Test fun loadingBlocksEntry() {
        compose.setContent { BuckwheatTheme { WealthScreen(Book()) {} } }
        compose.onNodeWithText("Add entry").assertDoesNotExist()
        capture("loading")
    }

    @Test fun emptyDark() {
        compose.setContent {
            BuckwheatTheme(darkTheme = true) { WealthScreen(Book(busy = false, revision = 1)) {} }
        }
        capture("start")
        compose.onNodeWithText("Set up Wealth").performScrollTo().performClick()
        capture("setup")
        compose.onNodeWithText("Add opening balance").performClick()
        capture("opening")
    }

    @Test @Config(qualifiers = "en-rUS-w600dp-h960dp-mdpi")
    fun largeDarkPlanner() {
        val month = YearMonth.now()
        compose.setContent {
            BuckwheatTheme(darkTheme = true) {
                WealthScreen(Book(listOf(Entry(month, Group.INCOME, 1, "Salary", day = 8, plan = 5000000),
                    Entry(month, Group.HOME, 2, "Rent", day = 2, plan = 1000000)), busy = false, revision = 1)) {}
            }
        }
        compose.onNodeWithText("Planning").performClick()
        capture("planning-dark")
        compose.onNodeWithText("Payday and reserves").performClick()
        capture("payday-dark")
    }

    @Test fun loadFailureCanRetry() {
        var retried = false
        compose.setContent {
            BuckwheatTheme { WealthScreen(Book(busy = false, failed = true)) { retried = it == null } }
        }
        capture("failure")
        compose.onNodeWithText("Retry").performClick()
        org.junit.Assert.assertTrue(retried)
    }
}
