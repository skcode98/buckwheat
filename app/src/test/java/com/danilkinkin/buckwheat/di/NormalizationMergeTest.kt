package com.danilkinkin.buckwheat.di

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.data.budget.BudgetAlertTracker
import com.danilkinkin.buckwheat.data.categories.CategoryAssigner
import com.danilkinkin.buckwheat.data.categories.CategoryAssignmentScheduler
import com.danilkinkin.buckwheat.data.entities.*
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NormalizationMergeTest {
    private lateinit var db: DatabaseModule
    private lateinit var repository: SpendsRepository
    private lateinit var context: Context

    @Before fun setup() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        context.settingsDataStore.edit { it.clear() }
        db = inMemoryDatabase(context)
        val clock = FakeGetCurrentDateUseCase()
        val assigner = CategoryAssigner(context, db.transactionDao(), db.budgetPeriodDao(), db)
        repository = SpendsRepository(
            context, db.transactionDao(), db.savedTagDao(), db.savedCategoryDao(),
            db.budgetPeriodDao(), clock, CategoryAssignmentScheduler(assigner), assigner,
            CategoryCapTracker(context, SettingsRepository(context), db.transactionDao()),
            BudgetCalculator(context, clock), db.accountDao(), db, db.billDetailDao(),
            BudgetAlertTracker(context, SettingsRepository(context)),
        )
    }

    @After fun close() { db.close() }

    private fun transaction(comment: String, note: String? = null, category: String? = null) =
        Transaction(TransactionType.SPENT, 10.toBigDecimal(), Date(1000), comment, category = category, note = note)

    @Test fun mergesLegacyTagsWithoutChangingNotesOrLiteralTags() = runBlocking {
        db.transactionDao().insert(transaction("milk - keep  CASE "))
        db.transactionDao().insert(transaction("milk - literal", note = "Keep This"))
        db.transactionDao().insert(transaction("milk", note = ""))
        db.savedTagDao().insert(SavedTag("Milk"))
        db.savedTagDao().insert(SavedTag("milk"))
        db.recurringDao().insert(RecurringTemplate(10.toBigDecimal(), "milk - recurring NOTE", 1))
        repository.normalizeTags(mapOf("milk" to "Milk"))
        val rows = db.transactionDao().getAllNow()
        assertTrue(rows.any { it.comment == "Milk - keep  CASE " && it.note == null })
        assertTrue(rows.any { it.comment == "milk - literal" && it.note == "Keep This" })
        assertTrue(rows.any { it.comment == "Milk" && it.note == "" })
        assertEquals(listOf("Milk"), db.savedTagDao().getAllNow().map { it.name })
        assertEquals("Milk - recurring NOTE", db.recurringDao().getAllNow().single().comment)
        assertFalse(repository.loadNormalizationSnapshot().tags.any { it.name.contains("recurring NOTE") })
    }

    @Test fun disabledSplittingKeepsWholeTagIdentity() = runBlocking {
        context.settingsDataStore.edit { it[booleanPreferencesKey("splitSpendNotes")] = false }
        db.transactionDao().insert(transaction("milk - literal"))
        repository.normalizeTags(mapOf("milk" to "Milk"))
        assertEquals("milk - literal", db.transactionDao().getAllNow().single().comment)
        repository.normalizeTags(mapOf("milk - literal" to "Milk - Literal"))
        assertEquals("Milk - Literal", db.transactionDao().getAllNow().single().comment)
    }

    @Test fun categoryMergeKeepsTargetCapAndResumesJournalIdempotently() = runBlocking {
        db.transactionDao().insert(transaction("Milk", category = "grocery"))
        db.savedCategoryDao().insert(SavedCategory(name = "grocery"))
        db.savedCategoryDao().insert(SavedCategory(name = "Groceries"))
        db.recurringDao().insert(RecurringTemplate(10.toBigDecimal(), "Milk", 1, category = "grocery"))
        context.settingsDataStore.edit {
            it[categoryCapsStoreKey] = serializeCategoryCaps(mapOf("grocery" to 100.toBigDecimal(), "Groceries" to 250.toBigDecimal()))
            // Simulate interruption after confirmed intent was saved, before Room commit.
            it[pendingCategoryNormalizationKey] = """{"grocery":"Groceries"}"""
        }
        repository.recoverCategoryNormalization()
        repository.recoverCategoryNormalization()
        assertEquals("Groceries", db.transactionDao().getAllNow().single().category)
        assertEquals("Groceries", db.recurringDao().getAllNow().single().category)
        assertEquals(listOf("Groceries"), db.savedCategoryDao().getAllNow().map { it.name })
        val prefs = context.settingsDataStore.data.first()
        assertNull(prefs[pendingCategoryNormalizationKey])
        assertEquals(mapOf("Groceries" to 250.toBigDecimal()), parseCategoryCaps(prefs[categoryCapsStoreKey]))
        // Simulate interruption after Room committed but before preferences committed.
        context.settingsDataStore.edit {
            it[pendingCategoryNormalizationKey] = """{"grocery":"Groceries"}"""
        }
        repository.recoverCategoryNormalization()
        assertEquals(mapOf("Groceries" to 250.toBigDecimal()), parseCategoryCaps(context.settingsDataStore.data.first()[categoryCapsStoreKey]))
    }

    @Test fun concurrentManagementAddsReuseOneCanonicalName() = runBlocking {
        coroutineScope {
            listOf("milk", "MILK", "Milk").forEach { launch { repository.saveTag(it) } }
            listOf("pet care", "PET CARE", "Pet Care").forEach { launch { repository.saveCategory(it, "") } }
        }
        assertEquals(listOf("Milk"), db.savedTagDao().getAllNow().map { it.name })
        assertEquals(listOf("Pet Care"), db.savedCategoryDao().getAllNow().map { it.name })
    }

    @Test fun managementRenameMovesReferencesAndCapAndPreservesMetadata() = runBlocking {
        val id = db.savedCategoryDao().insert(SavedCategory("pet care", seedName = "OTHER")).toInt()
        db.transactionDao().insert(transaction("Vet", category = "pet care"))
        db.recurringDao().insert(RecurringTemplate(10.toBigDecimal(), "Vet", 1, category = "pet care"))
        context.settingsDataStore.edit {
            it[categoryCapsStoreKey] = serializeCategoryCaps(mapOf("pet care" to 100.toBigDecimal()))
        }
        assertNotNull(repository.renameCategoryEverywhere(id, "animal care", "🐾"))
        val saved = db.savedCategoryDao().getById(id)!!
        assertEquals("Animal Care", saved.name)
        assertEquals("🐾", saved.emoji)
        assertEquals("OTHER", saved.seedName)
        assertEquals("Animal Care", db.transactionDao().getAllNow().single().category)
        assertEquals("Animal Care", db.recurringDao().getAllNow().single().category)
        assertEquals(mapOf("Animal Care" to 100.toBigDecimal()), parseCategoryCaps(context.settingsDataStore.data.first()[categoryCapsStoreKey]))
    }

    @Test fun failedTagBatchRollsBackAllRowsAndSuccessfulRetryPreservesRuleFields() = runBlocking {
        db.transactionDao().insert(transaction("milk"))
        db.transactionDao().insert(transaction("bread"))
        val rule = TransactionRule(name = "Tag", conditionsJson = "[]", actionsJson = "invalid")
        rule.id = db.ruleDao().insert(rule)
        val result = runCatching { repository.normalizeTags(mapOf("milk" to "Milk", "bread" to "Bread")) }
        assertTrue(result.isFailure)
        assertEquals(setOf("milk", "bread"), db.transactionDao().getAllNow().map { it.comment }.toSet())
        db.ruleDao().update(rule.copy(actionsJson = """[{"type":"APPEND_TAG","value":"milk","future":"keep"}]""").also { it.id = rule.id })
        repository.normalizeTags(mapOf("milk" to "Milk", "bread" to "Bread"))
        assertEquals(setOf("Milk", "Bread"), db.transactionDao().getAllNow().map { it.comment }.toSet())
        val actions = org.json.JSONArray(db.ruleDao().getAllNow().single().actionsJson).getJSONObject(0)
        assertEquals("Milk", actions.getString("value"))
        assertEquals("keep", actions.getString("future"))
    }
}
