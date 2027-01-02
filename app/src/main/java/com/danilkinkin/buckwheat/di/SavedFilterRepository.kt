package com.danilkinkin.buckwheat.di

import com.danilkinkin.buckwheat.data.dao.SavedTransactionFilterDao
import com.danilkinkin.buckwheat.data.entities.SavedTransactionFilter
import com.danilkinkin.buckwheat.history.SavedFilterSpec
import kotlinx.coroutines.flow.Flow
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SavedFilterRepository @Inject constructor(
    private val dao: SavedTransactionFilterDao,
) {
    fun getAll(): Flow<List<SavedTransactionFilter>> = dao.getAll()

    suspend fun save(name: String, spec: SavedFilterSpec, existingId: Long? = null) {
        val now = Date()
        val normalized = name.trim()
        if (normalized.isBlank()) return
        val existing = existingId?.let { id -> dao.getAllNow().firstOrNull { it.id == id } }
            ?: dao.getAllNow().firstOrNull { it.name.equals(normalized, ignoreCase = true) }
        if (existing == null) {
            dao.insert(
                SavedTransactionFilter(
                    name = normalized,
                    specJson = spec.toJsonString(),
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        } else {
            dao.update(
                existing.copy(
                    name = normalized,
                    specJson = spec.toJsonString(),
                    updatedAt = now,
                ),
            )
        }
    }

    suspend fun delete(id: Long) {
        dao.deleteById(id)
    }
}
