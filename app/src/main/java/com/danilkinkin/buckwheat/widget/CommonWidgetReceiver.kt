package com.danilkinkin.buckwheat.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.*
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.unit.ColorProvider
import com.danilkinkin.buckwheat.data.budget.isAccountInBudgetScope
import com.danilkinkin.buckwheat.data.budget.parseAccountIds
import com.danilkinkin.buckwheat.budgetDataStore
import com.danilkinkin.buckwheat.data.budget.budgetCurrencyStoreKey
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.entities.*
import com.danilkinkin.buckwheat.di.DatabaseModule
import com.danilkinkin.buckwheat.di.blurRecentsAmounts
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.danilkinkin.buckwheat.data.categories.CategoryKey
import com.danilkinkin.buckwheat.di.SettingsRepository
import com.danilkinkin.buckwheat.di.SpendsRepository
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.ui.CategoryOverrides
import com.danilkinkin.buckwheat.ui.categoryOverridesStoreKey
import com.danilkinkin.buckwheat.util.*
import com.danilkinkin.buckwheat.widget.category.categoryWidgetPills
import com.danilkinkin.buckwheat.widget.category.categoryWidgetRows
import com.danilkinkin.buckwheat.widget.category.effectiveCategoryWidgetDesign
import com.danilkinkin.buckwheat.widget.category.serializeCategoryWidgetPills
import com.danilkinkin.buckwheat.widget.voice.effectiveVoiceWidgetDesign
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Date
import javax.inject.Inject


fun Color.toColorProvider(): ColorProvider = ColorProvider(color = this)

val LocalContentColor = compositionLocalOf<ColorProvider> { throw Error("No set") }
val LocalAccentColor = compositionLocalOf<ColorProvider> { throw Error("No set") }

abstract class WidgetReceiver : GlanceAppWidgetReceiver() {

    enum class StateBudget {
        NOT_SET,
        END_PERIOD,
        NORMAL,
        NEW_DAILY,
        IS_OVER,
    }

    companion object {
        internal val snapshotKey = stringPreferencesKey("tile-snapshot")
        private val locks = WidgetKind.entries.associateWith { Mutex() }
        const val UPDATE_ACTION = "updateAction"

        val todayBudgetPreferenceKey = stringPreferencesKey("today-budget-key")
        val currencyPreferenceKey = stringPreferencesKey("currency-key")
        val stateBudgetPreferenceKey = stringPreferencesKey("state-budget-key")
        val spentPercentPreferenceKey = floatPreferencesKey("spent-percent-key")

        // Voice widget: comma-separated daily spends for the last 7 days (oldest first),
        // the daily budget used as the chart's goal-guard line, and transient input feedback.
        val voiceChartSeriesPreferenceKey = stringPreferencesKey("voice-chart-series-key")
        val voiceDailyBudgetPreferenceKey = stringPreferencesKey("voice-daily-budget-key")
        val voiceFeedbackStatePreferenceKey = stringPreferencesKey("voice-feedback-state-key")
        val voiceFeedbackTextPreferenceKey = stringPreferencesKey("voice-feedback-text-key")
        val voiceDesignPreferenceKey = stringPreferencesKey("voice-design-key")
        val voiceDesignOverridePreferenceKey = stringPreferencesKey("voice-design-override-key")

        // Category widget: JSON-serialized category pills (name|emoji|used|cap|color|special),
        // a "total;percent-of-budget" header, and the effective (resolved override + global)
        // design.
        val categoryRowsPreferenceKey = stringPreferencesKey("category-rows-key")
        val categoryHeaderPreferenceKey = stringPreferencesKey("category-header-key")
        val categoryDesignPreferenceKey = stringPreferencesKey("category-design-key")
        val categoryDesignOverridePreferenceKey = stringPreferencesKey("category-design-override-key")

        // Longest pill list ever serialized into state: the huge size renders every capped
        // category plus top-N uncapped, and anything beyond this cap would only bloat state.
        const val CATEGORY_WIDGET_MAX_PILLS = 12

        fun requestUpdateData(context: Context, receiverClass: Class<*>) {
            val intent = Intent(context, receiverClass)
            intent.action = UPDATE_ACTION
            context.sendBroadcast(intent)
        }
    }

    private val job = SupervisorJob()
    val coroutineScope = CoroutineScope(Dispatchers.IO + job)
    private var refreshJob: Job? = null

    @Inject
    lateinit var databaseRepository: SpendsRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)

        requestUpdateData(context, javaClass)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == UPDATE_ACTION) {
            val pending = goAsync()
            observeData(context.applicationContext) { pending?.finish() }
        } else {
            super.onReceive(context, intent)
        }
    }

    @Inject lateinit var db: DatabaseModule

    private val kind get() = WidgetKind.entries.first { it.provider == javaClass }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { TileOptions.remove(context, kind, it) }
        super.onDeleted(context, appWidgetIds)
    }

    private fun observeData(context: Context, finish: () -> Unit) {
        refreshJob?.cancel()
        refreshJob = coroutineScope.launch {
            try {
                locks.getValue(kind).withLock { refresh(context) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("CommonWidgetReceiver", "Widget refresh failed", e)
            }
        }.also { it.invokeOnCompletion { finish() } }
    }

    private suspend fun refresh(context: Context) {
        val manager = GlanceAppWidgetManager(context)
        // Android has already bound these IDs when onUpdate runs. Glance's receiver
        // registry can still be empty on first installation or after an upgrade.
        val ids = kind.ids(context).map { manager.getGlanceIdBy(it) }
        if (ids.isEmpty()) return
        val prefs = context.settingsDataStore.data.first()
        val today = java.time.LocalDate.now()
        val now = Date()
        val start = databaseRepository.getStartPeriodDate().first()
        val finish = databaseRepository.getFinishPeriodDate().first()
        val actual = databaseRepository.getFinishPeriodActualDate().first()
        val end = listOfNotNull(finish, actual, now).minOrNull() ?: now
        val active = finish != null && finish.after(now) && actual?.after(now) != false && !start.after(now)
        val code = context.budgetDataStore.data.first()[budgetCurrencyStoreKey]
        val currency = if (code.isNullOrBlank()) databaseRepository.getCurrency().first()
            else ExtendCurrency.getInstance(code)
        val budget = databaseRepository.getBudget().first()
        val daily = databaseRepository.getDailyBudget().first()
        val defaultId = databaseRepository.getDefaultAccountId()
        val scope = parseAccountIds(databaseRepository.getBudgetAccountIds().first())
        val from = if (kind == WidgetKind.WEEKLY) today.minusDays(13).toDate() else start
        val until = if (kind == WidgetKind.WEEKLY) now else end
        val current = if (kind in listOf(WidgetKind.QUICK, WidgetKind.MINIMAL, WidgetKind.UPCOMING,
                WidgetKind.SAVINGS) || from.after(until) || (finish == null && kind != WidgetKind.WEEKLY))
            emptyList() else databaseRepository.getSpendsInRange(from, until).first()
        val rows = if (kind == WidgetKind.WEEKLY) {
            val past = databaseRepository.getAllArchivedTransactions().first()
                .filter { !it.date.before(from) && !it.date.after(until) }.map { it.toTransaction() }
            current + archivedWithoutActiveCopies(current, past)
        } else current
        val scoped = rows.filter { !it.isDeleted && !it.isBudgetMarker && it.type == TransactionType.SPENT &&
            isAccountInBudgetScope(it.accountId, scope, defaultId) }
        val caps = settingsRepository.getCategoryCaps().first()
        val voice = settingsRepository.getVoiceWidgetDesign().first()
        val categories = settingsRepository.getCategoryWidgetDesign().first()
        ids.forEach { id ->
            val saved = TileOptions.read(context, kind, manager.getAppWidgetId(id))
            val options = saved.copy(hidden = saved.hidden || blurRecentsAmounts(prefs))
            val selected = scoped.filter { options.matches(it, defaultId) }
            val snapshot = snapshot(context, kind, options, db, selected, currency, daily, budget,
                start, finish, actual, active, today)
            val visible = active && !options.hidden
            val series = if (visible && kind == WidgetKind.VOICE) {
                val byDate = selected.groupBy { it.date.toLocalDate() }
                (6 downTo 0).map { byDate[today.minusDays(it.toLong())].orEmpty().sumOf { it.value } }
            } else emptyList()
            val pills = if (visible && kind == WidgetKind.CATEGORY) categoryWidgetPills(
                rows = categoryWidgetRows(selected, caps, CATEGORY_WIDGET_MAX_PILLS),
                displayName = { it.label(context) },
                overrides = CategoryOverrides.parse(prefs[categoryOverridesStoreKey]),
            ) else emptyList()
            val total = if (visible) selected.sumOf { it.value } else BigDecimal.ZERO
            val percent = if (budget.signum() > 0) (total * 100.toBigDecimal())
                .divide(budget, 0, RoundingMode.FLOOR).toInt() else 0
            updateAppWidgetState(context, PreferencesGlanceStateDefinition, id) { old ->
                old.toMutablePreferences().apply {
                    this[snapshotKey] = snapshot
                    this[stateBudgetPreferenceKey] = when {
                        active -> StateBudget.NORMAL
                        finish == null -> StateBudget.NOT_SET
                        else -> StateBudget.END_PERIOD
                    }.name
                    this[currencyPreferenceKey] = currency.value.orEmpty()
                    remove(todayBudgetPreferenceKey)
                    remove(spentPercentPreferenceKey)
                    if (options.hidden) remove(voiceFeedbackTextPreferenceKey)
                    this[voiceChartSeriesPreferenceKey] = series.joinToString(",") { it.toPlainString() }
                    this[voiceDailyBudgetPreferenceKey] = if (visible) daily.toPlainString() else "0"
                    this[voiceDesignPreferenceKey] = effectiveVoiceWidgetDesign(this[voiceDesignOverridePreferenceKey], voice.name)
                    this[categoryRowsPreferenceKey] = serializeCategoryWidgetPills(pills)
                    this[categoryHeaderPreferenceKey] = "${total.toPlainString()};$percent"
                    this[categoryDesignPreferenceKey] = effectiveCategoryWidgetDesign(this[categoryDesignOverridePreferenceKey], categories.name)
                }
            }
            glanceAppWidget.update(context, id)
        }
    }
}
