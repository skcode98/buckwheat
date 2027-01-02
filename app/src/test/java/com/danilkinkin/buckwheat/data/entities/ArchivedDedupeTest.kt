package com.danilkinkin.buckwheat.data.entities

import java.math.BigDecimal
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Test

class ArchivedDedupeTest {

    private fun tx(
        value: Long = 10,
        comment: String = "lunch",
        day: Long = 1_000L,
        type: TransactionType = TransactionType.SPENT,
    ) = Transaction(
        type = type,
        value = BigDecimal.valueOf(value),
        date = Date(day),
        comment = comment,
    )

    @Test
    fun dropsArchivedCopyOfActiveRow() {
        val active = listOf(tx())
        val archived = listOf(tx())

        assertEquals(emptyList<Transaction>(), archivedWithoutActiveCopies(active, archived))
    }

    @Test
    fun dropsArchivedCopyWhenActiveRowGainedNoteOrMoodAfterArchive() {
        val active = listOf(
            tx().copy(
                note = "added later",
                moodScore = 4,
                moodSource = MoodSource.AUTO,
            )
        )
        val archived = listOf(tx())

        assertEquals(emptyList<Transaction>(), archivedWithoutActiveCopies(active, archived))
    }

    @Test
    fun keepsArchivedRowWithoutActiveMatch() {
        val active = listOf(tx(value = 99))
        val archived = listOf(tx())

        assertEquals(archived, archivedWithoutActiveCopies(active, archived))
    }

    @Test
    fun multisetKeepsSurplusArchivedCopies() {
        val active = listOf(tx(), tx())
        val archived = listOf(tx(), tx(), tx())

        assertEquals(1, archivedWithoutActiveCopies(active, archived).size)
    }

    @Test
    fun differentValueCommentTypeOrDayIsKept() {
        val active = listOf(tx())
        val archived = listOf(
            tx(value = 11),
            tx(comment = "dinner"),
            tx(type = TransactionType.INCOME),
            tx(day = 2_000L),
        )

        assertEquals(archived, archivedWithoutActiveCopies(active, archived))
    }

    @Test
    fun emptyActiveKeepsAllArchived() {
        val archived = listOf(tx(), tx(day = 2_000L))

        assertEquals(archived, archivedWithoutActiveCopies(emptyList(), archived))
    }
}
