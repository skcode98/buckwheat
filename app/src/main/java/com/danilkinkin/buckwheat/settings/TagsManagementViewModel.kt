package com.danilkinkin.buckwheat.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.data.dao.SavedTagDao
import com.danilkinkin.buckwheat.data.entities.SavedTag
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.util.NameNormalizer
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TagItem(
    val name: String,
    val id: Int? = null,
)

@HiltViewModel
class TagsManagementViewModel @Inject constructor(
    private val savedTagDao: SavedTagDao,
    private val spendsRepository: SpendsRepository,
) : ViewModel() {
    val allTags: StateFlow<List<TagItem>> = combine(
        spendsRepository.getAllTags(),
        savedTagDao.getAll(),
    ) { transactionTags, savedTags ->
        mergeTags(transactionTags, savedTags)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun addTag(name: String) {
        val clean = NameNormalizer.normalizeWhitespace(name)
        if (clean.isBlank()) return
        viewModelScope.launch {
            spendsRepository.saveTag(clean)
        }
    }

    fun updateTag(id: Int, name: String) {
        val clean = NameNormalizer.normalizeWhitespace(name)
        if (clean.isBlank()) return
        viewModelScope.launch {
            val old = savedTagDao.getById(id) ?: return@launch
            val existingSaved = savedTagDao.getAllNow()
            val other = existingSaved.firstOrNull {
                it.id != id && NameNormalizer.normalizeKey(it.name) == NameNormalizer.normalizeKey(clean)
            }
            if (other != null) return@launch
            val canonical = NameNormalizer.canonicalizeTagName(
                clean,
                spendsRepository.getAllTags().first().filter {
                    NameNormalizer.normalizeKey(it) != NameNormalizer.normalizeKey(old.name)
                },
            )
            // One rename updates saved_tags, active/archived transactions and recurring
            // templates, instead of leaving old spellings behind.
            spendsRepository.renameTagEverywhere(old.name, canonical)
        }
    }

    fun deleteTag(id: Int) {
        viewModelScope.launch {
            savedTagDao.deleteById(id)
        }
    }

    private fun mergeTags(
        transactionTags: List<String>,
        savedTags: List<SavedTag>,
    ): List<TagItem> {
        val savedKeys = savedTags.map { NameNormalizer.normalizeKey(it.name) }.toSet()
        val fromTransactions = transactionTags
            .filter { NameNormalizer.normalizeKey(it) !in savedKeys }
            .map { TagItem(name = it) }
        val fromSaved = savedTags.map { TagItem(name = it.name, id = it.id) }
        return fromSaved + fromTransactions
    }
}
