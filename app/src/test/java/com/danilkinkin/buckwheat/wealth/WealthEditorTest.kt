package com.danilkinkin.buckwheat.wealth

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class WealthEditorTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp")
    fun compactScreenCanReachRecoveryAndConfirmBackup() {
        val month = YearMonth.now()
        val loan = Entry(month, Group.LOAN, id = 1, name = "Mortgage", day = 10, plan = 500, balance = 5000)
        compose.setContent {
            BuckwheatTheme {
                WealthScreen(Book(listOf(loan), busy = false, revision = 1)) {}
            }
        }
        compose.onNodeWithText("Shortfall after plans").assertExists()
        compose.onNodeWithText("Insights").performClick()
        compose.onNodeWithText("Undo and backups").performScrollTo().performClick()
        compose.onNodeWithText("Save monthly backup").performScrollTo().performClick()
        compose.onNodeWithText("This replaces the previous manual backup", substring = true).assertExists()
    }

    @Test
    fun transferRequiresDestinationAndPreviewsBothBalances() {
        val month = YearMonth.of(2026, 12)
        val source = Entry(month, Group.ACCOUNT, 1, "Payroll", balance = 50000)
        val target = Entry(month, Group.ACCOUNT, 2, "Wallet", balance = 1000)
        val draft = Entry(month, Group.TRANSFER, name = "Withdrawal", actual = 20000)
        var saved: Entry? = null
        compose.setContent {
            BuckwheatTheme {
                Column {
                    EntryEditor(draft, listOf(source, target), false, { saved = it }, {})
                }
            }
        }
        compose.onNodeWithText("Payroll").performScrollTo().performClick()
        compose.onNodeWithText("Save entry").assertIsNotEnabled()
        compose.onAllNodesWithText("Wallet")[1].performScrollTo().performClick()
        compose.onNodeWithText("Payroll: ${money(50000)} → ${money(30000)}").assertExists()
        compose.onNodeWithText("Wallet: ${money(1000)} → ${money(21000)}").assertExists()
        compose.onNodeWithText("Save entry").performClick()
        compose.runOnIdle { assertEquals(draft.copy(account = 1, destination = 2), saved) }
    }
}
