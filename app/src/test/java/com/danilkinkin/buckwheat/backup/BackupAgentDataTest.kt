package com.danilkinkin.buckwheat.backup

import com.danilkinkin.buckwheat.data.entities.Account
import com.danilkinkin.buckwheat.data.entities.AccountType
import com.danilkinkin.buckwheat.data.entities.AgentArtifact
import com.danilkinkin.buckwheat.data.entities.AgentArtifactKind
import com.danilkinkin.buckwheat.data.entities.AgentConversation
import com.danilkinkin.buckwheat.data.entities.AgentMessage
import com.danilkinkin.buckwheat.data.entities.AgentMessageRole
import com.danilkinkin.buckwheat.data.entities.AgentMessageStatus
import com.danilkinkin.buckwheat.data.entities.BalanceSnapshot
import com.danilkinkin.buckwheat.data.entities.RuleApplication
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class BackupAgentDataTest {

    private val schema = 26
    private val t0 = 1_700_000_000_000L

    private fun emptyData() = BackupData(
        version = BACKUP_VERSION,
        exportedAt = 0L,
        transactions = emptyList(),
        budgetPeriods = emptyList(),
        archivedTransactions = emptyList(),
        savedTags = emptyList(),
        savedCategories = emptyList(),
        recurringTemplates = emptyList(),
        savingsGoals = emptyList(),
        budgetPreferences = emptyMap(),
        settingsPreferences = emptyMap(),
    )

    private fun sample(): BackupData {
        val snapshot = BalanceSnapshot(
            accountId = 1,
            balance = BigDecimal("1234.50"),
            date = Date(t0),
            note = "month end",
            createdAt = Date(t0 + 10),
        ).also { it.id = 9 }
        val conversation = AgentConversation(
            id = 3,
            title = "Where did money go?",
            createdAt = Date(t0),
            updatedAt = Date(t0 + 100),
            pinned = true,
            archived = false,
            modelId = "qwen3.5-0.8b",
        )
        val message = AgentMessage(
            id = 5,
            conversationId = 3,
            role = AgentMessageRole.ASSISTANT,
            content = "Tea shops took most.",
            createdAt = Date(t0 + 50),
            status = AgentMessageStatus.DONE,
            toolTrace = """[{"tool":"spendSummary"}]""",
            tokenCount = 42,
        )
        val artifact = AgentArtifact(
            id = 7,
            messageId = 5,
            kind = AgentArtifactKind.CHART,
            specJson = """{"type":"bar"}""",
            createdAt = Date(t0 + 60),
        )
        return emptyData().copy(
            accounts = listOf(Account(name = "Cash", type = AccountType.CASH).also { it.id = 1 }),
            balanceSnapshots = listOf(snapshot),
            ruleApplications = listOf(
                RuleApplication(8L, "Deleted rule", null, "old signature", "[]", appliedAt = Date(t0))
                    .also { it.id = 42L }
            ),
            agentConversations = listOf(conversation),
            agentMessages = listOf(message),
            agentArtifacts = listOf(artifact),
            billImages = mapOf("bills/receipt-1.jpg" to "aGVsbG8="),
            widgetLayouts = mapOf("CASH:1" to """{"style":"tile"}"""),
        )
    }

    private fun success(json: String): BackupParseResult.Success =
        parseBackupData(json, schema) as BackupParseResult.Success

    @Test
    fun roundTripPreservesAgentAndSnapshotData() {
        val original = sample()
        val parsed = success(original.toJsonString(schemaVersion = schema)).data

        assertEquals(original.balanceSnapshots, parsed.balanceSnapshots)
        assertEquals(9L, parsed.balanceSnapshots.single().id)
        assertEquals(0, BigDecimal("1234.50").compareTo(parsed.balanceSnapshots.single().balance))
        assertEquals(original.agentConversations, parsed.agentConversations)
        assertEquals(original.agentMessages, parsed.agentMessages)
        assertEquals(42, parsed.agentMessages.single().tokenCount)
        assertEquals(original.agentArtifacts, parsed.agentArtifacts)
        assertEquals(original.billImages, parsed.billImages)
        assertEquals(original.widgetLayouts, parsed.widgetLayouts)
        assertEquals(original.ruleApplications, parsed.ruleApplications)
        assertEquals(42L, parsed.ruleApplications.single().id)
    }

    @Test
    fun legacyBackupWithoutNewSectionsParsesWithDefaults() {
        val root = JSONObject(sample().toJsonString(schemaVersion = schema))
        listOf(
            BackupTable.BALANCE_SNAPSHOTS.jsonKey,
            BackupTable.AGENT_CONVERSATIONS.jsonKey,
            BackupTable.AGENT_MESSAGES.jsonKey,
            BackupTable.AGENT_ARTIFACTS.jsonKey,
            BackupTable.BILL_IMAGES.jsonKey,
            BackupTable.WIDGET_LAYOUTS.jsonKey,
            BackupTable.RULE_APPLICATIONS.jsonKey,
        ).forEach { root.remove(it) }
        root.remove("checksum")

        val parsed = success(root.toString()).data

        assertTrue(parsed.balanceSnapshots.isEmpty())
        assertTrue(parsed.agentConversations.isEmpty())
        assertTrue(parsed.agentMessages.isEmpty())
        assertTrue(parsed.agentArtifacts.isEmpty())
        assertTrue(parsed.billImages.isEmpty())
        assertTrue(parsed.widgetLayouts.isEmpty())
        assertTrue(parsed.ruleApplications.isEmpty())
    }

    @Test
    fun mergeRemapsAgentIdsAndDedupesOnSecondPass() {
        val backup = sample()
        val first = buildMergePlan(backup, ExistingBackupRows())

        val newConversationId = first.agentConversations.single().id
        assertTrue(newConversationId != 3L)
        val newMessage = first.agentMessages.single()
        assertTrue(newMessage.id != 5L)
        assertEquals(newConversationId, newMessage.conversationId)
        val newArtifact = first.agentArtifacts.single()
        assertEquals(newMessage.id, newArtifact.messageId)
        assertEquals(1, first.balanceSnapshots.size)

        val existing = ExistingBackupRows(
            accounts = backup.accounts,
            balanceSnapshots = first.balanceSnapshots,
            agentConversations = first.agentConversations,
            agentMessages = first.agentMessages,
            agentArtifacts = first.agentArtifacts,
            ruleApplications = first.ruleApplications,
        )
        val second = buildMergePlan(backup, existing)

        assertTrue(second.balanceSnapshots.isEmpty())
        assertTrue(second.agentConversations.isEmpty())
        assertTrue(second.agentMessages.isEmpty())
        assertTrue(second.agentArtifacts.isEmpty())
        assertEquals(1, first.ruleApplications.size)
        assertTrue(second.ruleApplications.isEmpty())
    }

    @Test
    fun sanitizerDropsAgentChatsAndImagesKeepsMaskedSnapshots() {
        val masked = BackupSanitizer.sanitize(sample(), BackupMode.MASKED)
        val anonymous = BackupSanitizer.sanitize(sample(), BackupMode.ANONYMOUS)

        assertTrue(masked.agentConversations.isEmpty())
        assertTrue(masked.agentMessages.isEmpty())
        assertTrue(masked.agentArtifacts.isEmpty())
        assertTrue(masked.billImages.isEmpty())
        assertEquals(BackupSanitizer.MASK, masked.balanceSnapshots.single().note)
        assertEquals("", anonymous.balanceSnapshots.single().note)
        assertTrue(anonymous.widgetLayouts.isEmpty())
        assertTrue(masked.ruleApplications.isEmpty())
        assertTrue(anonymous.ruleApplications.isEmpty())
    }

    @Test
    fun sanitizerKeepsUiPreferencesInMaskedModes() {
        val data = sample().copy(
            settingsPreferences = mapOf(
                "appearance_buttons" to BackupValue.Str("DARK"),
                "appearance_icons" to BackupValue.Str("TONAL"),
                "button_corners" to BackupValue.Str("ROUNDED"),
                "appearance_keyboard_height_locked" to BackupValue.Bool(true),
                "appearance_keyboard_height_fraction" to BackupValue.FloatValue(0.42f),
                "appearance_show_home_greeting" to BackupValue.Bool(false),
                "homeCards" to BackupValue.Str("VOICE,ASSISTANT"),
                "locale" to BackupValue.Str("hi"),
                "profileName" to BackupValue.Str("Secret Name"),
            )
        )
        val masked = BackupSanitizer.sanitize(data, BackupMode.MASKED).settingsPreferences

        assertEquals(BackupValue.Str("DARK"), masked["appearance_buttons"])
        assertEquals(BackupValue.Str("TONAL"), masked["appearance_icons"])
        assertEquals(BackupValue.Str("ROUNDED"), masked["button_corners"])
        assertEquals(BackupValue.Bool(true), masked["appearance_keyboard_height_locked"])
        assertEquals(BackupValue.FloatValue(0.42f), masked["appearance_keyboard_height_fraction"])
        assertEquals(BackupValue.Bool(false), masked["appearance_show_home_greeting"])
        assertEquals(BackupValue.Str("VOICE,ASSISTANT"), masked["homeCards"])
        assertEquals(BackupValue.Str("hi"), masked["locale"])
        // User content still dropped in privacy modes.
        assertTrue("profileName" !in masked)
    }
}
