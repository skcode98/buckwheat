package com.danilkinkin.buckwheat.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.util.NormalizationGroup
import com.danilkinkin.buckwheat.util.NameNormalizer
import com.danilkinkin.buckwheat.util.buildNormalizationGroups
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NormalizationUiState(
    val tagGroups: List<NormalizationGroup> = emptyList(),
    val categoryGroups: List<NormalizationGroup> = emptyList(),
    val busy: Boolean = false,
    val updatedGroups: Int? = null,
    val failed: Boolean = false,
)

@HiltViewModel
class NormalizationViewModel @Inject constructor(
    private val spendsRepository: SpendsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(NormalizationUiState())
    val state: StateFlow<NormalizationUiState> = _state.asStateFlow()

    init { refresh() }

    fun refresh() = runOperation { null }

    private fun runOperation(operation: suspend () -> Int?) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, failed = false, updatedGroups = null)
        viewModelScope.launch {
            try {
                val updated = operation()
                val snapshot = spendsRepository.loadNormalizationSnapshot()
                val groups = withContext(Dispatchers.Default) {
                    buildNormalizationGroups(snapshot.tags) to
                        buildNormalizationGroups(snapshot.categories, categories = true)
                }
                _state.value = NormalizationUiState(
                    tagGroups = groups.first,
                    categoryGroups = groups.second,
                    updatedGroups = updated,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.value = _state.value.copy(busy = false, failed = true)
            }
        }
    }

    fun applyTagGroup(group: NormalizationGroup, targetName: String) =
        applyGroups(listOf(group to targetName), isTag = true)

    fun applyCategoryGroup(group: NormalizationGroup, targetName: String) =
        applyGroups(listOf(group to targetName), isTag = false)

    fun applyAllExactTags() = applyGroups(
        _state.value.tagGroups.filter { it.exactCaseOnly }.map { it to it.suggested },
        isTag = true,
    )

    fun applyAllExactCategories() = applyGroups(
        _state.value.categoryGroups.filter { it.exactCaseOnly }.map { it to it.suggested },
        isTag = false,
    )

    private fun applyGroups(groups: List<Pair<NormalizationGroup, String>>, isTag: Boolean) {
        if (groups.isEmpty() || _state.value.failed) return
        val replacements = groups.flatMap { (group, target) ->
            group.variants.map { it.name to NameNormalizer.normalizeWhitespace(target) }
        }.filter { it.first != it.second }.toMap()
        if (replacements.isEmpty() || replacements.values.any { it.isBlank() }) return
        runOperation {
            if (isTag) spendsRepository.normalizeTags(replacements)
            else spendsRepository.normalizeCategories(replacements)
            groups.size
        }
    }
}
