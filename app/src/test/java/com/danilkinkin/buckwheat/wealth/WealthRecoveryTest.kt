package com.danilkinkin.buckwheat.wealth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WealthRecoveryTest {
    private val month = YearMonth.of(2026, 12)
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val password = "test-only-long-passphrase"

    @Test fun householdReconcilesAndDamagedBackupsNeverPartiallyRestore() {
        val bank = Entry(month.minusMonths(1), Group.ACCOUNT, 1, "Checking", balance = 2_500_000)
        val rows = listOf(bank, bank.next().copy(id = 2, balance = 6_000_000),
            Entry(month, Group.INCOME, 3, "Salary", actual = 8_000_000, account = 1),
            Entry(month, Group.HOME, 4, "Rent", actual = 2_000_000, account = 1),
            Entry(month, Group.LOAN, 5, "Car", plan = 1_500_000, actual = 1_500_000, balance = 25_000_000, account = 1),
            Entry(month, Group.INVEST, 6, "SIP", actual = 1_000_000, balance = 10_000_000, account = 1),
            Entry(month, Group.PERSONAL, 7, "Cash", actual = 50_000))
        val book = Book(rows, setOf(bank.month))
        val bytes = encodeWealth(book, password)
        WealthStore(app).use { store ->
            fun rejects(input: ByteArray, key: String = password) {
                assertTrue(runCatching { store.importEmpty(decodeWealth(input, key)) }.isFailure)
                assertTrue(store.transact(null).rows.isEmpty())
            }
            rejects(bytes.copyOf(bytes.size - 1))
            rejects(bytes.clone().apply { this[lastIndex] = (last().toInt() xor 1).toByte() })
            rejects(bytes, "another-test-password")
            val restored = store.importEmpty(decodeWealth(bytes, password))
            assertEquals(rows, restored.rows)
            assertEquals(book.closed, restored.closed)
            val review = MonthlyReview(restored.rows, month)
            assertEquals(0L, review.difference)
            assertEquals(-9_000_000L, review.totals.worth)
            assertEquals(3_450_000L, review.totals.left)
        }
    }
}
