package com.danilkinkin.buckwheat.data.categories

import android.content.Context
import com.danilkinkin.buckwheat.data.dao.BudgetPeriodDao
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordKind
import com.danilkinkin.buckwheat.data.entities.CategorySource
import com.danilkinkin.buckwheat.data.entities.TransactionType
import com.danilkinkin.buckwheat.data.entities.toTransaction
import com.danilkinkin.buckwheat.di.DatabaseModule
import com.danilkinkin.buckwheat.tools.AssociatedTitle
import com.danilkinkin.buckwheat.tools.ToolsStore
import com.danilkinkin.buckwheat.tools.matchAssociatedTitle
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

// Categorizes every spend in the transactions and archived_transactions tables that has no
// persisted category and saves the assignment to the DB: persisted merchant rules and
// ordered keyword rules first (F10), then the offline seed classifier, then the AI model
// for whatever is left. Persisting means the analytics category breakdown is stable (for
// current and historical periods) and no AI reload is ever required. Runs on an
// application-scoped background coroutine (see CategoryAssignmentScheduler), so it never
// blocks the caller and survives the screen that triggered it.
//
// Lock discipline: a row with category_locked = 1 is the user's explicit choice and is
// never touched here. AI only fills the row; it never locks and never persists a merchant
// rule (a user correction is what teaches the merchant).
@Singleton
class CategoryAssigner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transactionDao: TransactionDao,
    private val budgetPeriodDao: BudgetPeriodDao,
    private val db: DatabaseModule,
) {
    suspend fun assignToUncategorized() {
        val inputs = resolverInputs()
        assignTransactions(inputs)
        assignArchived(inputs)
    }

    internal data class ResolverInputs(
        val merchantRules: List<MerchantRuleCandidate>,
        val keywordRules: List<KeywordRuleCandidate>,
        val seedCategories: List<SeedKeywordCategory>,
    )

    // One persisted assignment: which row, which category, and who produced it (F13).
    private data class AssignedCategory(
        val uid: Int,
        val category: String,
        val source: CategorySource,
    )

    // Shared resolver precedence plus provenance: persisted merchant/keyword rules are
    // LEARNED, seed keywords are OFFLINE and merchant memory is LEARNED.
    private fun resolveAssignment(
        comment: String,
        inputs: ResolverInputs,
        learned: Map<String, String>,
        titles: List<AssociatedTitle>,
    ): Pair<String, CategorySource>? {
        matchAssociatedTitle(titles, comment)?.let { return it.category to CategorySource.RULE }
        MerchantRuleResolver.resolveWithSource(
            comment = comment,
            merchantRules = inputs.merchantRules,
            keywordRules = inputs.keywordRules,
            seedCategories = inputs.seedCategories,
        )?.let { return it.category to it.source }
        return MerchantCategoryMemory.categoryFor(comment, learned)
            ?.let { it to CategorySource.LEARNED }
    }

    internal suspend fun resolverInputs(): ResolverInputs {
        val merchantRules = db.merchantRuleDao().getAllNow().map {
            MerchantRuleCandidate(it.pattern, it.category, it.lockedByUser, it.sourceType)
        }
        val keywordRules = db.categoryKeywordRuleDao().getAllNow().map {
            KeywordRuleCandidate(it.category, it.keyword, CategoryKeywordKind.fromStored(it.kind), it.position)
        }
        val saved = db.savedCategoryDao().getAllNow()
        val seededNames = saved.mapNotNull { it.seedName.takeIf { seed -> seed.isNotBlank() } }.toSet()
        val seedCategories = buildList {
            SpendCategory.entries
                .filter { it.keywords.isNotEmpty() && it.name !in seededNames }
                .forEach { add(SeedKeywordCategory(it.name, it.keywords)) }
            saved.forEach { category ->
                val seed = SpendCategory.fromStored(category.seedName) ?: return@forEach
                add(SeedKeywordCategory(category.name, seed.keywords))
            }
        }
        return ResolverInputs(merchantRules, keywordRules, seedCategories)
    }

    private suspend fun assignTransactions(inputs: ResolverInputs) {
        val all = transactionDao.getAllNow()
        val uncategorized = all
            .filter { it.type == TransactionType.SPENT && it.category.isNullOrBlank() && !it.categoryLocked }
        if (uncategorized.isEmpty()) return

        // Merchant memory last: a merchant the user already categorized keeps that category
        // when no persisted rule/keyword matched.
        val learned = MerchantCategoryMemory.learn(all)
        val titles = ToolsStore.titles(context)
        val resolvedAssigned = uncategorized.mapNotNull { transaction ->
            resolveAssignment(transaction.comment, inputs, learned, titles)
                ?.let { (category, source) ->
                    AssignedCategory(transaction.uid, category, source)
                }
        }
        resolvedAssigned.forEach {
            transactionDao.updateCategoryIfUnlocked(it.uid, it.category, it.source)
        }
        val assignedUids = resolvedAssigned.map { it.uid }.toSet()

        val aiCandidates = uncategorized.filter { it.uid !in assignedUids }
        if (aiCandidates.isEmpty()) return

        // AI output is applied to the row only. It never locks and never becomes a
        // persisted merchant rule without the user confirming a category (grounded-AI
        // draft -> confirm -> execute); a user correction is what teaches the merchant.
        val assigned = categorizeSpendsWithAi(context, aiCandidates)
        assigned.forEach { (uid, category) ->
            // Guarded: the user may have locked this row while the AI call was in flight;
            // the affected-row check makes that a no-op instead of an overwrite.
            transactionDao.updateCategoryIfUnlocked(uid, category.name, CategorySource.AI)
        }
    }

    // Historical spends live in archived_transactions (a separate table with its own uid space),
    // so they are batched separately and persisted via BudgetPeriodDao.
    private suspend fun assignArchived(inputs: ResolverInputs) {
        val all = budgetPeriodDao.getAllArchivedNow()
        val uncategorized = all
            .filter { it.type == TransactionType.SPENT && it.category.isNullOrBlank() && !it.categoryLocked }
        if (uncategorized.isEmpty()) return

        val learned = MerchantCategoryMemory.learn(
            all.map { it.toTransaction() } + transactionDao.getAllNow()
        )
        val titles = ToolsStore.titles(context)
        val resolvedAssigned = uncategorized.mapNotNull { transaction ->
            resolveAssignment(transaction.comment, inputs, learned, titles)
                ?.let { (category, source) ->
                    AssignedCategory(transaction.uid, category, source)
                }
        }
        resolvedAssigned.forEach {
            budgetPeriodDao.updateCategoryIfUnlocked(it.uid, it.category, it.source)
        }
        val assignedUids = resolvedAssigned.map { it.uid }.toSet()

        val aiCandidates = uncategorized.filter { it.uid !in assignedUids }
        if (aiCandidates.isEmpty()) return

        // Same rule for archived spends: the AI fills the row, the user teaches the merchant.
        val assigned = categorizeSpendsWithAi(context, aiCandidates.map { it.toTransaction() })
        assigned.forEach { (uid, category) ->
            budgetPeriodDao.updateCategoryIfUnlocked(uid, category.name, CategorySource.AI)
        }
    }
}
