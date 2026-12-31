package com.danilkinkin.buckwheat.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.data.categories.MerchantCategoryMemory
import com.danilkinkin.buckwheat.data.categories.MerchantRuleCandidate
import com.danilkinkin.buckwheat.data.categories.SpendCategory
import com.danilkinkin.buckwheat.data.dao.CategoryKeywordRuleDao
import com.danilkinkin.buckwheat.data.dao.MerchantRuleDao
import com.danilkinkin.buckwheat.data.dao.SavedCategoryDao
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordKind
import com.danilkinkin.buckwheat.data.entities.CategoryKeywordRule
import com.danilkinkin.buckwheat.data.entities.MerchantRule
import com.danilkinkin.buckwheat.data.entities.SavedCategory
import com.danilkinkin.buckwheat.di.CategoryMaintenanceResult
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.util.NameNormalizer
import kotlinx.coroutines.flow.first
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// A category as shown in the Categories Management sheet and the editor picker.
// `id == null` means it is a built-in predefined category (read-only) or a category
// that only exists on transactions and can be saved as a custom one. `emoji` is the
// user-picked emoji for saved custom categories; built-ins resolve their own emoji.
data class CategoryItem(
    val name: String,
    val id: Int? = null,
    val emoji: String = "",
)

// Rename confirmation payload: the affected-row counts are loaded before the dialog so
// the user sees exactly what the rename-all will touch.
data class CategoryRenameRequest(
    val categoryId: Int,
    val oldName: String,
    val newName: String,
    val emoji: String,
    val usage: CategoryMaintenanceResult,
)

// Delete confirmation payload, same idea: counts are loaded before the dialog.
data class CategoryDeleteRequest(
    val item: CategoryItem,
    val usage: CategoryMaintenanceResult,
)

@HiltViewModel
class CategoriesManagementViewModel @Inject constructor(
    private val savedCategoryDao: SavedCategoryDao,
    private val spendsRepository: SpendsRepository,
    private val merchantRuleDao: MerchantRuleDao,
    private val categoryKeywordRuleDao: CategoryKeywordRuleDao,
) : ViewModel() {
    // Built-in categories always first, then saved custom ones, then transaction-only
    // categories that were deleted from the saved list.
    val allCategories: StateFlow<List<CategoryItem>> = combine(
        spendsRepository.getAllCategories(),
        savedCategoryDao.getAll(),
    ) { transactionCategories, savedCategories ->
        mergeCategories(transactionCategories, savedCategories)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val merchantRules: StateFlow<List<MerchantRule>> = merchantRuleDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val keywordRules: StateFlow<List<CategoryKeywordRule>> = categoryKeywordRuleDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _pendingRename = MutableStateFlow<CategoryRenameRequest?>(null)
    val pendingRename: StateFlow<CategoryRenameRequest?> = _pendingRename.asStateFlow()

    private val _pendingDelete = MutableStateFlow<CategoryDeleteRequest?>(null)
    val pendingDelete: StateFlow<CategoryDeleteRequest?> = _pendingDelete.asStateFlow()

    fun addCategory(name: String, emoji: String = "") {
        val clean = NameNormalizer.normalizeWhitespace(name)
        if (clean.isBlank() || SpendCategory.fromStored(clean) != null) return
        viewModelScope.launch {
            spendsRepository.saveCategory(clean, emoji)
        }
    }

    // Rename is a rename-all: it previews the affected transactions/archived rows/rules
    // and only runs after the user confirms.
    fun requestRename(id: Int, name: String, emoji: String = "") {
        val clean = NameNormalizer.normalizeWhitespace(name)
        if (clean.isBlank() || SpendCategory.fromStored(clean) != null) return
        viewModelScope.launch {
            val saved = savedCategoryDao.getById(id) ?: return@launch
            val savedAll = savedCategoryDao.getAllNow()
            val existing = savedAll.filter { it.id != id }.map { it.name } +
                spendsRepository.getAllCategories().first().filter {
                    NameNormalizer.normalizeKey(it) != NameNormalizer.normalizeKey(saved.name)
                }
            val trimmed = NameNormalizer.canonicalizeName(clean, existing)
            if (trimmed.isBlank() || SpendCategory.fromStored(trimmed) != null) return@launch
            if (saved.name == trimmed && saved.emoji == emoji) return@launch
            val other = savedAll.firstOrNull {
                it.id != id && NameNormalizer.normalizeKey(it.name) == NameNormalizer.normalizeKey(trimmed)
            }
            if (other != null) return@launch
            _pendingRename.value = CategoryRenameRequest(
                categoryId = id,
                oldName = saved.name,
                newName = trimmed,
                emoji = emoji,
                usage = spendsRepository.categoryUsage(saved.name),
            )
        }
    }

    fun confirmRename() {
        val request = _pendingRename.value ?: return
        _pendingRename.value = null
        viewModelScope.launch {
            spendsRepository.renameCategoryEverywhere(
                request.categoryId,
                request.newName,
                request.emoji,
            )
        }
    }

    fun cancelRename() {
        _pendingRename.value = null
    }

    fun requestDelete(item: CategoryItem) {
        if (item.id == null) return
        viewModelScope.launch {
            _pendingDelete.value = CategoryDeleteRequest(
                item = item,
                usage = spendsRepository.categoryUsage(item.name),
            )
        }
    }

    fun cancelDelete() {
        _pendingDelete.value = null
    }

    // History is kept: rows move to Other (or the picked target) and the category's
    // merchant/keyword rules and cap are removed.
    fun confirmDelete(rehomeTo: String = SpendCategory.OTHER.name) {
        val request = _pendingDelete.value ?: return
        _pendingDelete.value = null
        val id = request.item.id ?: return
        viewModelScope.launch {
            spendsRepository.deleteCategoryEverywhere(id, rehomeTo)
        }
    }

    // ---- keyword rules ----

    fun addKeyword(
        category: String,
        keyword: String,
        kind: CategoryKeywordKind = CategoryKeywordKind.INCLUDE,
    ) {
        val trimmed = keyword.trim().lowercase()
        if (category.isBlank() || trimmed.isBlank()) return
        viewModelScope.launch {
            val existing = categoryKeywordRuleDao.getForCategory(category)
            if (existing.any { it.keyword == trimmed && it.kind == kind.name }) return@launch
            categoryKeywordRuleDao.insert(
                CategoryKeywordRule(
                    category = category,
                    keyword = trimmed,
                    kind = kind.name,
                    position = (existing.maxOfOrNull { it.position } ?: -1) + 1,
                    createdAt = System.currentTimeMillis(),
                )
            )
        }
    }

    fun deleteKeyword(id: Long) {
        viewModelScope.launch { categoryKeywordRuleDao.deleteById(id) }
    }

    fun toggleKeywordKind(rule: CategoryKeywordRule) {
        val next = if (rule.kindType == CategoryKeywordKind.INCLUDE) {
            CategoryKeywordKind.EXCLUDE
        } else {
            CategoryKeywordKind.INCLUDE
        }
        viewModelScope.launch { categoryKeywordRuleDao.updateKind(rule.id, next.name) }
    }

    // Moves one keyword rule one slot up/down and reindexes the whole category so equal
    // legacy positions can never make the order ambiguous again.
    fun moveKeyword(rule: CategoryKeywordRule, up: Boolean) {
        viewModelScope.launch {
            val rows = categoryKeywordRuleDao.getForCategory(rule.category).toMutableList()
            val index = rows.indexOfFirst { it.id == rule.id }
            val target = if (up) index - 1 else index + 1
            if (index < 0 || target !in rows.indices) return@launch
            val moved = rows.removeAt(index)
            rows.add(target, moved)
            rows.forEachIndexed { position, row ->
                categoryKeywordRuleDao.updatePosition(row.id, position)
            }
        }
    }

    // ---- merchant rules ----

    fun deleteMerchantRule(id: Long) {
        viewModelScope.launch { merchantRuleDao.deleteById(id) }
    }

    // One-time learn from history is draft -> confirm -> execute: the preview is pure
    // planning, nothing is written until the user confirms.
    private val _learnPreview =
        MutableStateFlow<List<MerchantCategoryMemory.MerchantLearningDraft>?>(null)
    val learnPreview: StateFlow<List<MerchantCategoryMemory.MerchantLearningDraft>?> =
        _learnPreview.asStateFlow()

    private val _learnResult = MutableStateFlow<Int?>(null)
    val learnResult: StateFlow<Int?> = _learnResult.asStateFlow()

    fun requestLearnFromHistory() {
        viewModelScope.launch {
            val history = spendsRepository.getHistoryForLearning()
            val rules = merchantRuleDao.getAllNow().map {
                MerchantRuleCandidate(it.pattern, it.category, it.lockedByUser, it.sourceType)
            }
            _learnPreview.value = MerchantCategoryMemory.learningDrafts(history, rules)
        }
    }

    fun confirmLearnFromHistory() {
        val drafts = _learnPreview.value ?: return
        _learnPreview.value = null
        viewModelScope.launch {
            _learnResult.value = spendsRepository.learnMerchantsFromHistory(drafts)
        }
    }

    fun cancelLearnFromHistory() {
        _learnPreview.value = null
    }

    fun clearLearnResult() {
        _learnResult.value = null
    }

    private fun mergeCategories(
        transactionCategories: List<String>,
        savedCategories: List<SavedCategory>,
    ): List<CategoryItem> {
        // Dedup by case-insensitive name so a saved custom category (e.g. "Food") does not
        // appear alongside its predefined counterpart (e.g. "FOOD"). categoryDisplayName
        // resolves both to the same localized label, creating a visible duplicate.
        val savedNamesLower = savedCategories.map { it.name.lowercase() }.toSet()
        val predefined = SpendCategory.entries
            .filter { !savedNamesLower.contains(it.name.lowercase()) }
            .map { CategoryItem(name = it.name) }
        val savedKeys = savedCategories.map { NameNormalizer.normalizeKey(it.name) }.toSet()
        val fromSaved = savedCategories.map {
            CategoryItem(name = it.name, id = it.id, emoji = it.emoji)
        }
        val fromTransactions = transactionCategories
            .filter {
                SpendCategory.fromStored(it) == null && NameNormalizer.normalizeKey(it) !in savedKeys
            }
            .map { CategoryItem(name = it) }
        return predefined + fromSaved + fromTransactions
    }
}
