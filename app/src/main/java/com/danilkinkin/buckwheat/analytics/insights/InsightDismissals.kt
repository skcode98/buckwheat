package com.danilkinkin.buckwheat.analytics.insights

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

// Remembers dismissed insights per period: an id carries its period, so old
// dismissals are pruned the moment a new period's insights are read.
@Singleton
class InsightDismissals @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("insights", Context.MODE_PRIVATE)

    fun dismissed(period: String): Set<String> {
        val stored = prefs.getStringSet(KEY_DISMISSED, emptySet()).orEmpty()
        val current = stored.filter { insightPeriodOf(it) == period }.toSet()
        if (current.size != stored.size) prefs.edit().putStringSet(KEY_DISMISSED, current).apply()
        return current
    }

    fun dismiss(id: String) {
        val stored = prefs.getStringSet(KEY_DISMISSED, emptySet()).orEmpty()
        prefs.edit().putStringSet(KEY_DISMISSED, stored + id).apply()
    }

    fun restore(id: String) {
        val stored = prefs.getStringSet(KEY_DISMISSED, emptySet()).orEmpty()
        prefs.edit().putStringSet(KEY_DISMISSED, stored - id).apply()
    }

    fun snapshot(): Set<String> = prefs.getStringSet(KEY_DISMISSED, emptySet()).orEmpty().toSet()

    fun restoreSnapshot(ids: Set<String>, replace: Boolean) {
        prefs.edit().putStringSet(KEY_DISMISSED, if (replace) ids else snapshot() + ids).apply()
    }

    private companion object {
        const val KEY_DISMISSED = "dismissed"
    }
}
