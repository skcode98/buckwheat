package com.danilkinkin.buckwheat.mood

import com.danilkinkin.buckwheat.data.entities.MoodSource
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.data.entities.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Date

class MoodAiRefinementTest {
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
    fun promptIncludesManualAnchorButOnlyAutomaticEntriesAreCandidates() {
        val spends = listOf(
            tx(1, "Lunch with friends", "Food", LocalDateTime.of(2026, 12, 27, 13, 0), 5, MoodSource.MANUAL),
            tx(2, "Lunch with friends", "Food", LocalDateTime.of(2026, 12, 27, 13, 30)),
            tx(3, "Late night snacks", "Food", LocalDateTime.of(2026, 12, 29, 23, 30)),
        )
        val prompt = MoodAiRefinement.buildPrompt(spends)

        assertEquals(setOf(2, 3), prompt.allowedUids)
        assertTrue(prompt.question.contains("1|"))
        assertTrue(prompt.question.contains("MANUAL=5|ANCHOR"))
        assertTrue(prompt.question.contains("2|"))
        assertFalse(prompt.question.lines().firstOrNull { it.startsWith("1|") }.orEmpty().contains("CANDIDATE"))
    }

    @Test
    fun promptIsCappedAndDropsOldEntriesFirst() {
        val spends = (1..100).map { i ->
            tx(
                uid = i,
                comment = "Very long merchant comment number $i ".repeat(4),
                category = "Food",
                time = LocalDateTime.of(2026, 12, 1, 9, 0).plusHours(i.toLong()),
            )
        }
        val prompt = MoodAiRefinement.buildPrompt(spends)

        assertTrue(prompt.question.length <= 3200)
        assertTrue(prompt.allowedUids.isNotEmpty())
        assertTrue(100 in prompt.allowedUids)
        assertFalse(1 in prompt.allowedUids)
    }

    @Test
    fun parseReplyAcceptsOnlyAllowedUidsAndValidScores() {
        val reply = """
            {"updates":[
              {"uid":2,"score":4},
              {"uid":3,"score":"2"},
              {"uid":9,"score":5},
              {"uid":4,"score":0},
              {"uid":5,"score":6},
              {"score":3,"uid":6}
            ]}
        """
        val updates = MoodAiRefinement.parseReply(reply, setOf(2, 3, 4, 5, 6))

        assertEquals(mapOf(2 to 4, 3 to 2, 6 to 3), updates)
    }

    @Test
    fun parseReplyIgnoresMalformedOrManualOnlyResponse() {
        assertTrue(MoodAiRefinement.parseReply("no json here", setOf(1)).isEmpty())
        assertTrue(MoodAiRefinement.parseReply("{broken", setOf(1)).isEmpty())
        assertTrue(MoodAiRefinement.parseReply("""{"updates":[{"uid":1,"score":5}]}""", emptySet()).isEmpty())
    }
}
