package com.danilkinkin.buckwheat.wealth

import kotlin.math.abs

/**
 * Detects potential duplicates among entries.
 *
 * Rules:
 * - Exclude same non-zero id.
 * - Same group required.
 * - Owner equal case-insensitive after trimming whitespace.
 * - Normalized name equal (lowercase, trimmed, collapsed internal whitespace).
 * - Date match:
 *   * If both day > 0: due dates within 1 day inclusive of month boundary.
 *   * Otherwise (one or both day == 0): same month.
 * - Amount overlap: when both have positive plan/actual values and amounts differ by at most 1L.
 */
internal fun duplicates(candidate: Entry, existing: List<Entry>): List<Entry> {
    val normalizedCandidateName = candidate.name.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    val normalizedCandidateOwner = candidate.owner.trim().lowercase()
    return existing.filter { other ->
        if (candidate.id != 0L && other.id == candidate.id) return@filter false
        if (other.group != candidate.group) return@filter false
        if (other.owner.trim().lowercase() != normalizedCandidateOwner) return@filter false
        val normalizedOtherName = other.name.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        if (normalizedOtherName != normalizedCandidateName) return@filter false

        val dateMatch = if (candidate.day > 0 && other.day > 0) {
            val candDue = candidate.due
            val otherDue = other.due
            candDue != null && otherDue != null && abs(candDue.toEpochDay() - otherDue.toEpochDay()) <= 1L
        } else {
            candidate.month == other.month
        }
        if (!dateMatch) return@filter false

        val amountOverlap = (candidate.plan > 0L && other.plan > 0L && abs(candidate.plan - other.plan) <= 1L) ||
            (candidate.actual > 0L && other.actual > 0L && abs(candidate.actual - other.actual) <= 1L) ||
            (candidate.balance > 0L && other.balance > 0L && abs(candidate.balance - other.balance) <= 1L)
        amountOverlap
    }
}
