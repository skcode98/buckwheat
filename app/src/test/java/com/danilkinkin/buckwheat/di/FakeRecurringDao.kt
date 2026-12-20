package com.danilkinkin.buckwheat.di

import com.danilkinkin.buckwheat.data.dao.RecurringDao
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate
import com.danilkinkin.buckwheat.data.entities.RecurringTemplateState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class FakeRecurringDao : RecurringDao {
    private val templates = mutableListOf<RecurringTemplate>()

    override fun getAll(): Flow<List<RecurringTemplate>> {
        return flow { emit(templates.toList()) }
    }

    override suspend fun getDueOnDay(day: Int): List<RecurringTemplate> {
        return templates.filter { it.isEffectivelyActive && it.dayOfMonth == day }
    }

    override suspend fun getAllNow(): List<RecurringTemplate> {
        return templates.toList()
    }

    override fun getActive(): Flow<List<RecurringTemplate>> {
        return flow { emit(templates.filter { it.isEffectivelyActive }) }
    }

    override suspend fun getDueOnOrBefore(date: Long): List<RecurringTemplate> {
        return templates.filter {
            it.isEffectivelyActive && it.nextPaymentDate != null && it.nextPaymentDate.time <= date
        }
    }

    override suspend fun findByMandateKey(mandateKey: String): RecurringTemplate? {
        return templates.firstOrNull { it.mandateKey == mandateKey }
    }

    override suspend fun findByMerchant(comment: String): List<RecurringTemplate> {
        return templates.filter { it.comment == comment }
    }

    override suspend fun recordPayment(id: Int, lastPaidDate: Long, nextPaymentDate: Long) {
        val index = templates.indexOfFirst { it.id == id }
        if (index >= 0) {
            templates[index] = templates[index].copy(
                lastPaidDate = java.util.Date(lastPaidDate),
                nextPaymentDate = java.util.Date(nextPaymentDate),
                state = RecurringTemplateState.ACTIVE,
            )
        }
    }

    override suspend fun setState(id: Int, state: String) {
        val index = templates.indexOfFirst { it.id == id }
        if (index >= 0) {
            templates[index] = templates[index].copy(
                state = RecurringTemplateState.valueOf(state),
            )
        }
    }

    override suspend fun advanceNextPayment(id: Int, nextPaymentDate: Long) {
        val index = templates.indexOfFirst { it.id == id }
        if (index >= 0) {
            templates[index] = templates[index].copy(
                nextPaymentDate = java.util.Date(nextPaymentDate),
            )
        }
    }

    override suspend fun insert(template: RecurringTemplate): Long {
        templates.add(template)
        return template.id.toLong()
    }

    override suspend fun insertAll(templates: List<RecurringTemplate>) {
        this.templates.addAll(templates)
    }

    override suspend fun update(template: RecurringTemplate) {
        val index = templates.indexOfFirst { it.id == template.id }
        if (index >= 0) {
            templates[index] = template
        }
    }

    override suspend fun delete(template: RecurringTemplate) {
        templates.removeIf { it.id == template.id }
    }

    override suspend fun deleteById(id: Int) {
        templates.removeIf { it.id == id }
    }

    override suspend fun deleteAll() {
        templates.clear()
    }
}
