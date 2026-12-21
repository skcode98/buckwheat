package com.danilkinkin.buckwheat.agent.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.data.entities.AgentArtifact
import com.danilkinkin.buckwheat.data.entities.AgentArtifactKind
import com.danilkinkin.buckwheat.data.entities.AgentConversation
import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import com.danilkinkin.buckwheat.di.DatabaseModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Plan §8 persistence checks that run on the JVM: conversation -> message -> artifact
// cascade deletes, and the pinned-first list ordering the chat sheet relies on.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AgentDaoTest {

    private lateinit var db: DatabaseModule

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseModule::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun undoTargetsOnlyTheConfirmedInsertEvenWhenAnotherSpendIsIdentical() = runBlocking {
        val dao = db.transactionDao()
        val draft = com.danilkinkin.buckwheat.data.entities.Transaction(
            type = com.danilkinkin.buckwheat.data.entities.TransactionType.SPENT,
            value = java.math.BigDecimal.TEN,
            date = java.util.Date(1234000L),
            comment = "Coffee",
        )
        val confirmed = dao.insertConfirmed(draft).toInt()
        val duplicate = dao.insertConfirmed(draft.copy()).toInt()
        assertTrue(confirmed != duplicate)
        assertEquals(1, dao.deleteByIdHard(confirmed))
        assertEquals(duplicate, dao.getAllNow().single().uid)
    }

    @Test
    fun deletingPlannedMessagesCascadesToTheirArtifactsOnly() = runBlocking {
        val conversationId = db.agentConversationDao().insert(
            AgentConversation(title = "edit and resend")
        )
        val editedUserId = db.agentMessageDao().insert(
            AgentMessage(
                conversationId = conversationId,
                role = AgentMessageRole.USER,
                content = "old question",
            )
        )
        val oldAnswerId = db.agentMessageDao().insert(
            AgentMessage(
                conversationId = conversationId,
                role = AgentMessageRole.ASSISTANT,
                content = "old answer",
            )
        )
        db.agentArtifactDao().insert(
            AgentArtifact(
                messageId = oldAnswerId,
                kind = AgentArtifactKind.CHART,
                specJson = """{"kind":"bar","labels":["Food"],"series":[{"name":"Spent","values":[10]}]}""",
            )
        )

        db.agentMessageDao().updateContent(editedUserId, "edited question")
        db.agentMessageDao().deleteByIds(listOf(oldAnswerId))

        val remaining = db.agentMessageDao().getForConversation(conversationId).single()
        assertEquals(editedUserId, remaining.id)
        assertEquals("edited question", remaining.content)
        assertTrue(db.agentArtifactDao().getForMessage(oldAnswerId).isEmpty())
    }

    @Test
    fun deletingConversationCascadesToMessagesAndArtifacts() = runBlocking {
        val conversationId = db.agentConversationDao().insert(
            AgentConversation(title = "Budget questions")
        )
        val messageId = db.agentMessageDao().insert(
            AgentMessage(
                conversationId = conversationId,
                role = AgentMessageRole.ASSISTANT,
                content = "You spent 600.00 so far.",
            )
        )
        db.agentArtifactDao().insert(
            AgentArtifact(
                messageId = messageId,
                kind = AgentArtifactKind.CHART,
                specJson = """{"kind":"bar","labels":["Food"],"series":[{"name":"Spent","values":[10]}]}""",
            )
        )

        assertEquals(1, db.agentMessageDao().getForConversation(conversationId).size)
        assertEquals(1, db.agentArtifactDao().getForMessage(messageId).size)

        db.agentConversationDao().deleteById(conversationId)

        assertTrue(db.agentMessageDao().getForConversation(conversationId).isEmpty())
        assertTrue(db.agentArtifactDao().getForMessage(messageId).isEmpty())
        assertTrue(db.agentArtifactDao().getForConversation(conversationId).isEmpty())
    }

    @Test
    fun activeConversationsArePinnedFirstThenMostRecent() = runBlocking {
        val dao = db.agentConversationDao()
        val olderId = dao.insert(AgentConversation(title = "older"))
        val newerId = dao.insert(AgentConversation(title = "newer"))
        dao.setPinned(olderId, true)

        val active = dao.observeActive().first()

        assertEquals(listOf(olderId, newerId), active.map { it.id })
    }

    @Test
    fun archivedConversationsStayOutOfActiveList() = runBlocking {
        val dao = db.agentConversationDao()
        val id = dao.insert(AgentConversation(title = "done"))
        dao.setArchived(id, true)

        assertTrue(dao.observeActive().first().isEmpty())
        assertEquals(listOf(id), dao.observeArchived().first().map { it.id })
    }
}
