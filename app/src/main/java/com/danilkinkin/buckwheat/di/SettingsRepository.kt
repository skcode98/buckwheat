package com.danilkinkin.buckwheat.di

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.danilkinkin.buckwheat.capture.CaptureSalt
import com.danilkinkin.buckwheat.backup.BackupMode
import com.danilkinkin.buckwheat.notifications.DAILY_REMINDER_DEFAULT_HOUR
import com.danilkinkin.buckwheat.notifications.DAILY_REMINDER_DEFAULT_MINUTE
import com.danilkinkin.buckwheat.notifications.SpendDigestFrequency
import com.danilkinkin.buckwheat.data.ProfileSettings
import com.danilkinkin.buckwheat.data.RecurringAutoApplyMode
import com.danilkinkin.buckwheat.data.budget.BUDGET_ALERT_NEAR_ID
import com.danilkinkin.buckwheat.data.budget.BUDGET_ALERT_REACHED_ID
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.settings.ANALYTICS_CARD_DEFAULT_ORDER
import com.danilkinkin.buckwheat.settings.AnalyticsCard
import com.danilkinkin.buckwheat.settings.CardLayout
import com.danilkinkin.buckwheat.settings.FeedbackPreferences
import com.danilkinkin.buckwheat.settings.HOME_CARD_DEFAULT_ORDER
import com.danilkinkin.buckwheat.settings.HomeCard
import com.danilkinkin.buckwheat.settings.KeyboardStartMode
import com.danilkinkin.buckwheat.settings.LandingScreen
import com.danilkinkin.buckwheat.util.MoneyAmountStyle
import com.danilkinkin.buckwheat.util.MoneyFormatConfig
import com.danilkinkin.buckwheat.util.SecurePreferences
import com.danilkinkin.buckwheat.util.parseMoneyFormatConfig
import com.danilkinkin.buckwheat.widget.category.CategoryWidgetDesign
import com.danilkinkin.buckwheat.widget.voice.VoiceWidgetDesign
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import javax.inject.Inject

val debugStoreKey = booleanPreferencesKey("debug")
val showSpentCardByDefaultStoreKey = booleanPreferencesKey("showSpentCardByDefault")
val voiceAiApiKeyStoreKey = stringPreferencesKey("voiceAiApiKey")
val voiceAiProviderUrlStoreKey = stringPreferencesKey("voiceAiProviderUrl")
val voiceAiModelStoreKey = stringPreferencesKey("voiceAiModel")
val geminiApiKeyStoreKey = stringPreferencesKey("geminiApiKey")
val aiIntelligenceEnabledStoreKey = booleanPreferencesKey("aiIntelligenceEnabled")
// On-device local AI agent (plan §11). Everything defaults off/empty: the feature is
// opt-in, no model is downloaded and the engine is never loaded until the user enables it.
val localAiEnabledStoreKey = booleanPreferencesKey("localAiEnabled")
val localAiModelIdStoreKey = stringPreferencesKey("localAiModelId")
val localAiBackendStoreKey = stringPreferencesKey("localAiBackend")
val localAiWifiOnlyStoreKey = booleanPreferencesKey("localAiWifiOnly")
val localAiLicenseAcceptedStoreKey = stringPreferencesKey("localAiLicenseAccepted")
val localAiBigContextStoreKey = booleanPreferencesKey("localAiBigContext")
val localAiInsightsEnabledStoreKey = booleanPreferencesKey("localAiInsightsEnabled")
val voiceWidgetDesignStoreKey = stringPreferencesKey("voiceWidgetDesign")
val categoryWidgetDesignStoreKey = stringPreferencesKey("categoryWidgetDesign")
val roundValuesStoreKey = booleanPreferencesKey("roundValues")
// Privacy: masks money amounts in passive recent-transaction lists. Off by default, and a
// plain boolean, so a backup keeps it automatically (see BackupSanitizer.maskPreferences).
val blurRecentsAmountsStoreKey = booleanPreferencesKey("blurRecentsAmounts")
// Feedback toggles: haptics default on (the app always requested them before), sounds
// default off (the app never played a sound), keyboard switches default on so a global
// switch alone is enough. Precedence is global AND keyboard, see FeedbackPreferences.
val hapticsEnabledStoreKey = booleanPreferencesKey("hapticsEnabled")
val soundsEnabledStoreKey = booleanPreferencesKey("soundsEnabled")
val keyboardHapticsEnabledStoreKey = booleanPreferencesKey("keyboardHapticsEnabled")
val keyboardSoundEnabledStoreKey = booleanPreferencesKey("keyboardSoundEnabled")
// Which keypad the custom keyboard starts in. Plain functional enum string, so a
// backup keeps it: see BackupSanitizer.FUNCTIONAL_STRING_PREFERENCE_KEYS.
val keyboardStartModeStoreKey = stringPreferencesKey("keyboardStartMode")
// Central money display format. Plain functional strings (never user content),
// so a backup keeps them: see BackupSanitizer.FUNCTIONAL_STRING_PREFERENCE_KEYS.
val moneyFormatStyleStoreKey = stringPreferencesKey("moneyFormatStyle")
val moneyFormatDecimalsStoreKey = stringPreferencesKey("moneyFormatDecimals")
val moneyFormatGroupingStoreKey = stringPreferencesKey("moneyFormatGrouping")
val moneyFormatSymbolPositionStoreKey = stringPreferencesKey("moneyFormatSymbolPosition")
// Home/Analytics card visibility + order. Plain functional layout strings (no user
// content), so a backup keeps them: see BackupSanitizer.FUNCTIONAL_STRING_PREFERENCE_KEYS.
val homeCardsStoreKey = stringPreferencesKey("homeCards")
val analyticsCardsStoreKey = stringPreferencesKey("analyticsCards")
// Which top-level screen opens on a cold start. Plain functional string (a
// LandingScreen enum name), so a backup keeps it: see
// BackupSanitizer.FUNCTIONAL_STRING_PREFERENCE_KEYS.
val landingScreenStoreKey = stringPreferencesKey("landingScreen")
// Privacy mode preselected in the export dialog. Plain functional enum name
// (BackupMode), so a backup keeps it: see BackupSanitizer.FUNCTIONAL_STRING_PREFERENCE_KEYS.
val backupPrivacyModeStoreKey = stringPreferencesKey("backupPrivacyMode")
val reminderEnabledStoreKey = booleanPreferencesKey("reminderEnabled")
val reminderHourStoreKey = intPreferencesKey("reminderHour")
val reminderMinuteStoreKey = intPreferencesKey("reminderMinute")
val overspendNotifyEnabledStoreKey = booleanPreferencesKey("overspendNotifyEnabled")
val onTrackAlertEnabledStoreKey = booleanPreferencesKey("onTrackAlertEnabled")
val onTrackAlertHourStoreKey = intPreferencesKey("onTrackAlertHour")
val onTrackAlertMinuteStoreKey = intPreferencesKey("onTrackAlertMinute")
val recurringAlertEnabledStoreKey = booleanPreferencesKey("recurringAlertEnabled")
val recurringAlertHourStoreKey = intPreferencesKey("recurringAlertHour")
val recurringAlertMinuteStoreKey = intPreferencesKey("recurringAlertMinute")
val spendDigestEnabledStoreKey = booleanPreferencesKey("spendDigestEnabled")
val spendDigestFrequencyStoreKey = stringPreferencesKey("spendDigestFrequency")
val spendDigestHourStoreKey = intPreferencesKey("spendDigestHour")
val spendDigestMinuteStoreKey = intPreferencesKey("spendDigestMinute")
val goalMilestonesNotifiedStoreKey = stringPreferencesKey("goalMilestonesNotified")
val categoryCapsStoreKey = stringPreferencesKey("categoryCaps")
val categoryCapNotifiedStoreKey = stringPreferencesKey("categoryCapNotified")
val budgetAlertNotifiedStoreKey = stringPreferencesKey("budgetAlertNotified")
val budgetAlertsEnabledStoreKey = booleanPreferencesKey("budgetAlertsEnabled")
val periodFinishEnabledStoreKey = booleanPreferencesKey("periodFinishEnabled")
val profileNameStoreKey = stringPreferencesKey("profileName")
val profileAvatarStoreKey = intPreferencesKey("profileAvatar")
val profileColorStoreKey = intPreferencesKey("profileColor")
// Multi-account is opt-in (default off = single-account mode). Turning it off only
// hides account UI — account rows and transaction account ids are preserved.
val multiAccountEnabledStoreKey = booleanPreferencesKey("multiAccountEnabled")
val lastUsedAccountIdStoreKey = longPreferencesKey("lastUsedAccountId")
// Hugging Face access token for gated model downloads (e.g. Gemma). Stored only in
// this app's private DataStore on-device; sent as Authorization: Bearer to HF only.
val hfTokenStoreKey = stringPreferencesKey("hfToken")
val autoExportEnabledStoreKey = booleanPreferencesKey("autoExportEnabled")
val recurringAutoApplyModeStoreKey = stringPreferencesKey("recurringAutoApplyMode")
// Notification auto-capture (Item 1). Off by default: the listener service ignores every
// notification until the user enables this AND grants notification-listener access in
// system settings. Parsed captures stay pending until the user confirms them.
val notificationAutoCaptureEnabledStoreKey = booleanPreferencesKey("notificationAutoCaptureEnabled")
// How long capture rows are kept before pruning (F17). One int key, no Room change.
val captureRetentionDaysStoreKey = intPreferencesKey("captureRetentionDays")
// Per-install HMAC salt for capture body fingerprints (F2). Key material, not content:
// generated once with SecureRandom, never logged, shown or exported.
val captureFingerprintSaltStoreKey = stringPreferencesKey("captureFingerprintSalt")
// App lock keys moved to AppLockRepository (com.danilkinkin.buckwheat.data)

const val RECURRING_ALERT_DEFAULT_HOUR = 9
const val RECURRING_ALERT_DEFAULT_MINUTE = 0

const val SPEND_DIGEST_DEFAULT_HOUR = 20
const val SPEND_DIGEST_DEFAULT_MINUTE = 0

// Capture retention options offered in Settings (F17). The default matches the old
// hardcoded 30-day window, so behavior is unchanged until the user picks another value.
const val CAPTURE_RETENTION_DEFAULT_DAYS = 30
val CAPTURE_RETENTION_OPTIONS_DAYS = listOf(7, 30, 90)

// Unknown or out-of-range stored values fall back to the default window instead of
// silently pruning everything (0 days) or keeping rows forever.
fun normalizeCaptureRetentionDays(days: Int?): Int =
    days?.takeIf { it in CAPTURE_RETENTION_OPTIONS_DAYS } ?: CAPTURE_RETENTION_DEFAULT_DAYS

// Master gate for every AI-powered feature. Defaults to enabled; a saved `false` turns AI off
// app-wide (voice parsing and spend categorization then use their offline fallbacks).
fun aiIntelligenceEnabled(prefs: Preferences): Boolean = prefs[aiIntelligenceEnabledStoreKey] ?: true

// Amount masking is opt-in: a missing value (fresh install, old backup) reads as off, so the
// UI is exactly the pre-setting one until the user enables it.
fun blurRecentsAmounts(prefs: Preferences): Boolean = prefs[blurRecentsAmountsStoreKey] ?: false

// Category spend caps, serialized as "name:amount;name:amount". Caps are period-scoped:
// progress is measured against the current budget period's spend totals (the same numbers
// the analytics categories card shows). Zero/negative amounts mean "no cap".
fun serializeCategoryCaps(caps: Map<String, BigDecimal>): String =
    caps.entries
        .filter { it.value > BigDecimal.ZERO }
        .sortedBy { it.key }
        .joinToString(";") { "${Uri.encode(it.key)}:${it.value.toPlainString()}" }

fun parseCategoryCaps(raw: String?): Map<String, BigDecimal> {
    if (raw.isNullOrBlank()) return emptyMap()
    return raw.split(';').mapNotNull { entry ->
        val parts = entry.split(':', limit = 2)
        if (parts.size != 2) return@mapNotNull null
        val name = Uri.decode(parts[0].trim())
        val amount = parts[1].toBigDecimalOrNull() ?: return@mapNotNull null
        if (name.isBlank() || amount <= BigDecimal.ZERO) return@mapNotNull null
        name to amount
    }.toMap()
}

// Per-category already-announced cap level, serialized as "name:bucket;name:bucket".
// Bucket 0 = nothing announced, 1 = 80% crossing announced, 2 = 100% crossing announced.
fun serializeCategoryCapNotified(notified: Map<String, Int>): String =
    notified.entries
        .filter { it.value > 0 }
        .sortedBy { it.key }
        .joinToString(";") { "${Uri.encode(it.key)}:${it.value}" }

// Parses the plain "name:bucket" form and tolerates legacy entries that carry an interleaved
// window suffix ("name:bucket@windowStartEpochDay" — the "@..." part is ignored).
fun parseCategoryCapNotified(raw: String?): Map<String, Int> {
    if (raw.isNullOrBlank()) return emptyMap()
    return raw.split(';').mapNotNull { entry ->
        val parts = entry.split(':', limit = 2)
        if (parts.size != 2) return@mapNotNull null
        val name = Uri.decode(parts[0].trim())
        val bucket = parts[1].trim().substringBefore('@').toIntOrNull() ?: return@mapNotNull null
        if (name.isBlank() || bucket <= 0) return@mapNotNull null
        name to bucket
    }.toMap()
}

// Overall-budget alert ledger, serialized as "80@periodStartEpochDay;100@periodStartEpochDay".
// The period key makes the alerts once-per-period: entries from an older period are pruned
// when the current one is checked, which re-arms both thresholds for the new period.
fun serializeBudgetAlertNotified(notified: Map<Int, Long>): String =
    notified.entries
        .filter { it.value >= 0 }
        .sortedBy { it.key }
        .joinToString(";") { "${it.key}@${it.value}" }

fun parseBudgetAlertNotified(raw: String?): Map<Int, Long> {
    if (raw.isNullOrBlank()) return emptyMap()
    return raw.split(';').mapNotNull { entry ->
        val parts = entry.split('@', limit = 2)
        if (parts.size != 2) return@mapNotNull null
        val alertId = parts[0].trim().toIntOrNull() ?: return@mapNotNull null
        val periodKey = parts[1].trim().toLongOrNull() ?: return@mapNotNull null
        if (alertId != BUDGET_ALERT_NEAR_ID && alertId != BUDGET_ALERT_REACHED_ID) return@mapNotNull null
        if (periodKey < 0) return@mapNotNull null
        alertId to periodKey
    }.toMap()
}

enum class TUTORIAL_STAGE {
    NONE,
    READY_TO_SHOW,
    PASSED
}

enum class TUTORS(val key: Preferences.Key<String>) {
    SWIPE_EDIT_SPENT(stringPreferencesKey("tutorialSwipePassed")),
    OPEN_WALLET(stringPreferencesKey("tutorialOpenWalletPassed")),
    OPEN_HISTORY(stringPreferencesKey("tutorialOpenHistoryPassed")),
}

class SettingsRepository @Inject constructor(
    @ApplicationContext val context: Context,
){
    fun isDebug() = context.settingsDataStore.data.map { it[debugStoreKey] ?: false }
    fun isShowSpentCardByDefault() = context.settingsDataStore.data.map {
        it[showSpentCardByDefaultStoreKey] ?: false
    }
    fun getVoiceAiApiKey() = context.settingsDataStore.data.map {
        it[voiceAiApiKeyStoreKey]?.let { stored -> SecurePreferences.decrypt(stored) } ?: ""
    }
    fun getVoiceAiProviderUrl() = context.settingsDataStore.data.map {
        it[voiceAiProviderUrlStoreKey] ?: ""
    }
    fun getVoiceAiModel() = context.settingsDataStore.data.map {
        it[voiceAiModelStoreKey] ?: ""
    }
    fun getGeminiApiKey() = context.settingsDataStore.data.map {
        SecurePreferences.decrypt(it[geminiApiKeyStoreKey])
    }

    // ── On-device local AI agent ─────────────────────────────────────────────────────
    fun isLocalAiEnabled() = context.settingsDataStore.data.map {
        it[localAiEnabledStoreKey] ?: false
    }

    fun getLocalAiModelId() = context.settingsDataStore.data.map {
        it[localAiModelIdStoreKey] ?: ""
    }

    fun getLocalAiBackend() = context.settingsDataStore.data.map {
        it[localAiBackendStoreKey] ?: ""
    }

    fun isLocalAiWifiOnly() = context.settingsDataStore.data.map {
        it[localAiWifiOnlyStoreKey] ?: true
    }

    fun isLocalAiBigContext() = context.settingsDataStore.data.map {
        it[localAiBigContextStoreKey] ?: false
    }

    fun isLocalAiInsightsEnabled() = context.settingsDataStore.data.map {
        it[localAiInsightsEnabledStoreKey] ?: false
    }

    // Ids of catalog models whose license the user has accepted, comma-separated.
    fun getLocalAiLicenseAccepted() = context.settingsDataStore.data.map {
        it[localAiLicenseAcceptedStoreKey]
            ?.split(',')
            ?.mapNotNull { id -> id.trim().takeIf { it.isNotEmpty() } }
            ?.toSet()
            ?: emptySet()
    }

    suspend fun switchLocalAiEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[localAiEnabledStoreKey] = enabled }
    }

    suspend fun setLocalAiModelId(modelId: String) {
        context.settingsDataStore.edit { it[localAiModelIdStoreKey] = modelId }
    }

    suspend fun setLocalAiBackend(backend: String) {
        context.settingsDataStore.edit { it[localAiBackendStoreKey] = backend }
    }

    suspend fun switchLocalAiWifiOnly(wifiOnly: Boolean) {
        context.settingsDataStore.edit { it[localAiWifiOnlyStoreKey] = wifiOnly }
    }

    suspend fun switchLocalAiBigContext(bigContext: Boolean) {
        context.settingsDataStore.edit { it[localAiBigContextStoreKey] = bigContext }
    }

    suspend fun switchLocalAiInsightsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[localAiInsightsEnabledStoreKey] = enabled }
    }

    suspend fun acceptLocalAiLicense(modelId: String) {
        context.settingsDataStore.edit {
            val accepted = (it[localAiLicenseAcceptedStoreKey] ?: "")
                .split(',')
                .map { id -> id.trim() }
                .filter { id -> id.isNotEmpty() }
                .toMutableSet()
            accepted += modelId
            it[localAiLicenseAcceptedStoreKey] = accepted.joinToString(",")
        }
    }
    fun getVoiceWidgetDesign() = context.settingsDataStore.data.map {
        runCatching {
            VoiceWidgetDesign.valueOf(it[voiceWidgetDesignStoreKey] ?: "")
        }.getOrDefault(VoiceWidgetDesign.PERCENT)
    }
    fun getCategoryWidgetDesign() = context.settingsDataStore.data.map {
        runCatching {
            CategoryWidgetDesign.valueOf(it[categoryWidgetDesignStoreKey] ?: "")
        }.getOrDefault(CategoryWidgetDesign.BATTERY)
    }
    fun getTutorialStage(name: TUTORS) = context.settingsDataStore.data.map {
        it[name.key]?.let { value ->
            runCatching { TUTORIAL_STAGE.valueOf(value) }.getOrNull()
        } ?: TUTORIAL_STAGE.NONE
    }

    fun isReminderEnabled() = context.settingsDataStore.data.map {
        it[reminderEnabledStoreKey] ?: false
    }

    fun getReminderHour() = context.settingsDataStore.data.map {
        it[reminderHourStoreKey] ?: DAILY_REMINDER_DEFAULT_HOUR
    }

    fun isRoundValuesEnabled() = context.settingsDataStore.data.map {
        it[roundValuesStoreKey] ?: false
    }

    fun isBlurRecentsAmountsEnabled() = context.settingsDataStore.data.map {
        blurRecentsAmounts(it)
    }

    // The money display format is display-only: nothing here changes stored
    // amounts, budget math or comparisons.
    fun getMoneyFormat(): Flow<MoneyFormatConfig> = context.settingsDataStore.data.map {
        parseMoneyFormatConfig(
            style = it[moneyFormatStyleStoreKey],
            decimals = it[moneyFormatDecimalsStoreKey],
            grouping = it[moneyFormatGroupingStoreKey],
            symbolPosition = it[moneyFormatSymbolPositionStoreKey],
        )
    }

    suspend fun setMoneyFormat(config: MoneyFormatConfig) {
        context.settingsDataStore.edit {
            if (config.style == MoneyAmountStyle.FULL) it.remove(moneyFormatStyleStoreKey)
            else it[moneyFormatStyleStoreKey] = config.style.name
            if (config.decimals == null) it.remove(moneyFormatDecimalsStoreKey)
            else it[moneyFormatDecimalsStoreKey] = config.decimals.name
            if (config.grouping == null) it.remove(moneyFormatGroupingStoreKey)
            else it[moneyFormatGroupingStoreKey] = config.grouping.name
            if (config.symbolPosition == null) it.remove(moneyFormatSymbolPositionStoreKey)
            else it[moneyFormatSymbolPositionStoreKey] = config.symbolPosition.name
        }
    }

    // Card layout: absent value = defaults (every card visible, today's order).
    fun getHomeCardsLayout(): Flow<CardLayout<HomeCard>> =
        context.settingsDataStore.data.map {
            CardLayout.parse(it[homeCardsStoreKey], HOME_CARD_DEFAULT_ORDER)
        }

    suspend fun setHomeCardsLayout(layout: CardLayout<HomeCard>) {
        context.settingsDataStore.edit {
            if (layout == CardLayout.defaultLayout(HOME_CARD_DEFAULT_ORDER)) {
                it.remove(homeCardsStoreKey)
            } else {
                it[homeCardsStoreKey] = layout.encode()
            }
        }
    }

    fun getAnalyticsCardsLayout(): Flow<CardLayout<AnalyticsCard>> =
        context.settingsDataStore.data.map {
            CardLayout.parse(it[analyticsCardsStoreKey], ANALYTICS_CARD_DEFAULT_ORDER)
        }

    // Screen opened on a cold start. Absent/unknown values read as the Home default.
    fun getLandingScreen(): Flow<LandingScreen> =
        context.settingsDataStore.data.map {
            LandingScreen.parse(it[landingScreenStoreKey])
        }

    suspend fun setLandingScreen(screen: LandingScreen) {
        context.settingsDataStore.edit {
            if (screen == LandingScreen.DEFAULT) {
                it.remove(landingScreenStoreKey)
            } else {
                it[landingScreenStoreKey] = screen.name
            }
        }
    }

    // Privacy mode preselected when exporting a backup. Absent/unknown values read as
    // FULL, which is what the export dialog used before this setting existed.
    fun getBackupPrivacyMode(): Flow<BackupMode> =
        context.settingsDataStore.data.map {
            BackupMode.parse(it[backupPrivacyModeStoreKey])
        }

    suspend fun setBackupPrivacyMode(mode: BackupMode) {
        context.settingsDataStore.edit {
            if (mode == BackupMode.DEFAULT) {
                it.remove(backupPrivacyModeStoreKey)
            } else {
                it[backupPrivacyModeStoreKey] = mode.name
            }
        }
    }

    // Feedback settings (haptics, sounds, keyboard behaviour). Missing keys read as the
    // pre-setting defaults, so an old install or an older backup keeps today's behaviour.
    fun getFeedbackPreferences(): Flow<FeedbackPreferences> =
        context.settingsDataStore.data.map { prefs ->
            FeedbackPreferences.fromRaw(
                hapticsEnabled = prefs[hapticsEnabledStoreKey],
                soundsEnabled = prefs[soundsEnabledStoreKey],
                keyboardHapticsEnabled = prefs[keyboardHapticsEnabledStoreKey],
                keyboardSoundEnabled = prefs[keyboardSoundEnabledStoreKey],
                keyboardStartMode = prefs[keyboardStartModeStoreKey],
            )
        }

    suspend fun switchHapticsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[hapticsEnabledStoreKey] = enabled }
    }

    suspend fun switchSoundsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[soundsEnabledStoreKey] = enabled }
    }

    suspend fun switchKeyboardHapticsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyboardHapticsEnabledStoreKey] = enabled }
    }

    suspend fun switchKeyboardSoundEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyboardSoundEnabledStoreKey] = enabled }
    }

    suspend fun setKeyboardStartMode(mode: KeyboardStartMode) {
        context.settingsDataStore.edit { it[keyboardStartModeStoreKey] = mode.name }
    }

    suspend fun setAnalyticsCardsLayout(layout: CardLayout<AnalyticsCard>) {
        context.settingsDataStore.edit {
            if (layout == CardLayout.defaultLayout(ANALYTICS_CARD_DEFAULT_ORDER)) {
                it.remove(analyticsCardsStoreKey)
            } else {
                it[analyticsCardsStoreKey] = layout.encode()
            }
        }
    }

    fun getReminderMinute() = context.settingsDataStore.data.map {
        it[reminderMinuteStoreKey] ?: DAILY_REMINDER_DEFAULT_MINUTE
    }

    fun isOnTrackAlertEnabled() = context.settingsDataStore.data.map {
        it[onTrackAlertEnabledStoreKey] ?: false
    }

    fun isRecurringAlertEnabled() = context.settingsDataStore.data.map {
        it[recurringAlertEnabledStoreKey] ?: false
    }

    fun isSpendDigestEnabled() = context.settingsDataStore.data.map {
        it[spendDigestEnabledStoreKey] ?: false
    }

    fun isPeriodFinishEnabled() = context.settingsDataStore.data.map {
        it[periodFinishEnabledStoreKey] ?: false
    }

    fun isNotificationAutoCaptureEnabled() = context.settingsDataStore.data.map {
        it[notificationAutoCaptureEnabledStoreKey] ?: false
    }

    fun getCaptureRetentionDays(): Flow<Int> = context.settingsDataStore.data.map {
        normalizeCaptureRetentionDays(it[captureRetentionDaysStoreKey])
    }

    fun isMultiAccountEnabled() = context.settingsDataStore.data.map {
        it[multiAccountEnabledStoreKey] ?: false
    }

    fun getLastUsedAccountId() = context.settingsDataStore.data.map {
        it[lastUsedAccountIdStoreKey]
    }

    fun getProfileName() = context.settingsDataStore.data.map {
        it[profileNameStoreKey].orEmpty()
    }

    suspend fun setProfileName(name: String) {
        context.settingsDataStore.edit {
            val trimmed = name.trim()
            if (trimmed.isBlank()) it.remove(profileNameStoreKey) else it[profileNameStoreKey] = trimmed
        }
    }

    fun getProfile(): Flow<ProfileSettings> = context.settingsDataStore.data.map {
        ProfileSettings(
            name = it[profileNameStoreKey].orEmpty(),
            avatarId = it[profileAvatarStoreKey] ?: 0,
            backgroundColor = it[profileColorStoreKey] ?: 0,
        )
    }

    suspend fun setProfile(profile: ProfileSettings) {
        context.settingsDataStore.edit {
            val trimmed = profile.name.trim()
            if (trimmed.isBlank()) it.remove(profileNameStoreKey) else it[profileNameStoreKey] = trimmed
            if (profile.avatarId == 0) it.remove(profileAvatarStoreKey) else it[profileAvatarStoreKey] = profile.avatarId
            if (profile.backgroundColor == 0) it.remove(profileColorStoreKey) else it[profileColorStoreKey] = profile.backgroundColor
        }
    }

    fun getHfToken() = context.settingsDataStore.data.map {
        it[hfTokenStoreKey]?.let { stored -> SecurePreferences.decrypt(stored) } ?: ""
    }

    // How due recurring payments are recorded. Defaults to SILENT to preserve the historical
    // auto-apply behavior until the user opts into Ask/Off from the Recurring Payments sheet.
    fun getRecurringAutoApplyMode() = context.settingsDataStore.data.map {
        runCatching {
            RecurringAutoApplyMode.valueOf(it[recurringAutoApplyModeStoreKey] ?: "")
        }.getOrDefault(RecurringAutoApplyMode.SILENT)
    }

    suspend fun setRecurringAutoApplyMode(mode: RecurringAutoApplyMode) {
        context.settingsDataStore.edit {
            it[recurringAutoApplyModeStoreKey] = mode.name
        }
    }

    fun getSpendDigestFrequency() = context.settingsDataStore.data.map {
        runCatching {
            SpendDigestFrequency.valueOf(it[spendDigestFrequencyStoreKey] ?: "")
        }.getOrDefault(SpendDigestFrequency.WEEKLY)
    }

    fun getSpendDigestHour() = context.settingsDataStore.data.map {
        it[spendDigestHourStoreKey] ?: SPEND_DIGEST_DEFAULT_HOUR
    }

    fun getSpendDigestMinute() = context.settingsDataStore.data.map {
        it[spendDigestMinuteStoreKey] ?: SPEND_DIGEST_DEFAULT_MINUTE
    }

    fun getRecurringAlertHour() = context.settingsDataStore.data.map {
        it[recurringAlertHourStoreKey] ?: RECURRING_ALERT_DEFAULT_HOUR
    }

    fun getRecurringAlertMinute() = context.settingsDataStore.data.map {
        it[recurringAlertMinuteStoreKey] ?: RECURRING_ALERT_DEFAULT_MINUTE
    }

    fun getOnTrackAlertHour() = context.settingsDataStore.data.map {
        it[onTrackAlertHourStoreKey] ?: DAILY_REMINDER_DEFAULT_HOUR
    }

    fun getOnTrackAlertMinute() = context.settingsDataStore.data.map {
        it[onTrackAlertMinuteStoreKey] ?: DAILY_REMINDER_DEFAULT_MINUTE
    }

    suspend fun switchDebug(isDebug: Boolean) {
        context.settingsDataStore.edit {
            it[debugStoreKey] = isDebug
        }
    }

    suspend fun switchShowSpentCardByDefault(isShow: Boolean) {
        context.settingsDataStore.edit {
            it[showSpentCardByDefaultStoreKey] = isShow
        }
    }

    suspend fun switchReminderEnabled(enabled: Boolean) {
        context.settingsDataStore.edit {
            it[reminderEnabledStoreKey] = enabled
        }
    }

    suspend fun switchRoundValues(enabled: Boolean) {
        context.settingsDataStore.edit {
            it[roundValuesStoreKey] = enabled
        }
    }

    suspend fun switchBlurRecentsAmounts(enabled: Boolean) {
        context.settingsDataStore.edit {
            it[blurRecentsAmountsStoreKey] = enabled
        }
    }

    suspend fun setReminderTime(hour: Int, minute: Int) {
        context.settingsDataStore.edit {
            it[reminderHourStoreKey] = hour
            it[reminderMinuteStoreKey] = minute
        }
    }

    suspend fun switchOnTrackAlertEnabled(enabled: Boolean) {
        context.settingsDataStore.edit {
            it[onTrackAlertEnabledStoreKey] = enabled
        }
    }

    suspend fun switchRecurringAlertEnabled(enabled: Boolean) {
        context.settingsDataStore.edit {
            it[recurringAlertEnabledStoreKey] = enabled
        }
    }

    suspend fun switchSpendDigestEnabled(enabled: Boolean) {
        context.settingsDataStore.edit {
            it[spendDigestEnabledStoreKey] = enabled
        }
    }

    suspend fun switchPeriodFinishEnabled(enabled: Boolean) {
        context.settingsDataStore.edit {
            it[periodFinishEnabledStoreKey] = enabled
        }
    }

    suspend fun switchNotificationAutoCaptureEnabled(enabled: Boolean) {
        context.settingsDataStore.edit {
            it[notificationAutoCaptureEnabledStoreKey] = enabled
        }
    }

    /**
     * Per-install HMAC salt for capture fingerprints, created once with SecureRandom
     * (32 bytes). Read and create happen inside one DataStore edit, so two concurrent
     * ingests can never race two different salts. The value is never logged or exported.
     *
     * @return the salt, or an empty array if the stored value is unreadable (callers then
     * fall back to the parser's timestamp-bucketed key).
     */
    suspend fun getOrCreateCaptureFingerprintSalt(): ByteArray {
        val prefs = context.settingsDataStore.edit { prefs ->
            if (CaptureSalt.decode(prefs[captureFingerprintSaltStoreKey]) == null) {
                prefs[captureFingerprintSaltStoreKey] = CaptureSalt.encode(CaptureSalt.generate())
            }
        }
        return CaptureSalt.decode(prefs[captureFingerprintSaltStoreKey]) ?: ByteArray(0)
    }

    suspend fun setCaptureRetentionDays(days: Int) {
        context.settingsDataStore.edit {
            it[captureRetentionDaysStoreKey] = normalizeCaptureRetentionDays(days)
        }
    }

    suspend fun switchMultiAccountEnabled(enabled: Boolean) {
        context.settingsDataStore.edit {
            it[multiAccountEnabledStoreKey] = enabled
        }
    }

    suspend fun setLastUsedAccountId(accountId: Long) {
        context.settingsDataStore.edit {
            it[lastUsedAccountIdStoreKey] = accountId
        }
    }

    suspend fun setHfToken(token: String) {
        val trimmed = token.trim()
        context.settingsDataStore.edit {
            if (trimmed.isEmpty()) it.remove(hfTokenStoreKey) else it[hfTokenStoreKey] = SecurePreferences.encrypt(trimmed)
        }
    }

    suspend fun setSpendDigestFrequency(frequency: SpendDigestFrequency) {
        context.settingsDataStore.edit {
            it[spendDigestFrequencyStoreKey] = frequency.name
        }
    }

    suspend fun setSpendDigestTime(hour: Int, minute: Int) {
        context.settingsDataStore.edit {
            it[spendDigestHourStoreKey] = hour
            it[spendDigestMinuteStoreKey] = minute
        }
    }

    suspend fun setRecurringAlertTime(hour: Int, minute: Int) {
        context.settingsDataStore.edit {
            it[recurringAlertHourStoreKey] = hour
            it[recurringAlertMinuteStoreKey] = minute
        }
    }

    suspend fun setOnTrackAlertTime(hour: Int, minute: Int) {
        context.settingsDataStore.edit {
            it[onTrackAlertHourStoreKey] = hour
            it[onTrackAlertMinuteStoreKey] = minute
        }
    }

    // The per-goal last-notified milestone bucket, serialized as "goalId:bucket;goalId:bucket",
    // so a milestone nudge is posted only once per goal.
    suspend fun getGoalNotifiedMilestones(): Map<Long, Int> {
        val raw = context.settingsDataStore.data.first()[goalMilestonesNotifiedStoreKey]
            ?: return emptyMap()
        return raw.split(';').mapNotNull { entry ->
            val parts = entry.split(':')
            if (parts.size != 2) return@mapNotNull null
            val id = parts[0].toLongOrNull() ?: return@mapNotNull null
            val bucket = parts[1].toIntOrNull() ?: return@mapNotNull null
            id to bucket
        }.toMap()
    }

    suspend fun setGoalNotifiedMilestones(milestones: Map<Long, Int>) {
        val serialized = milestones.entries
            .sortedBy { it.key }
            .joinToString(";") { "${it.key}:${it.value}" }
        context.settingsDataStore.edit {
            if (serialized.isEmpty()) {
                it.remove(goalMilestonesNotifiedStoreKey)
            } else {
                it[goalMilestonesNotifiedStoreKey] = serialized
            }
        }
    }

    // Observe the configured per-category caps (empty map when none are set).
    fun getCategoryCaps(): Flow<Map<String, BigDecimal>> =
        context.settingsDataStore.data.map { parseCategoryCaps(it[categoryCapsStoreKey]) }

    // Persist the full caps map. Any change re-arms the 80%/100% crossing notifications
    // from the new baseline (the previous announced levels no longer apply).
    suspend fun setCategoryCaps(caps: Map<String, BigDecimal>) {
        val serialized = serializeCategoryCaps(caps)
        context.settingsDataStore.edit {
            if (serialized.isEmpty()) {
                it.remove(categoryCapsStoreKey)
            } else {
                it[categoryCapsStoreKey] = serialized
            }
            it.remove(categoryCapNotifiedStoreKey)
        }
    }

    // Forget every announced cap level, so the alerts can fire again (used on a new period).
    suspend fun clearCategoryCapNotified() {
        context.settingsDataStore.edit {
            it.remove(categoryCapNotifiedStoreKey)
        }
    }

    suspend fun getCategoryCapNotified(): Map<String, Int> {
        val raw = context.settingsDataStore.data.first()[categoryCapNotifiedStoreKey]
        return parseCategoryCapNotified(raw)
    }

    suspend fun setCategoryCapNotified(notified: Map<String, Int>) {
        val serialized = serializeCategoryCapNotified(notified)
        context.settingsDataStore.edit {
            if (serialized.isEmpty()) {
                it.remove(categoryCapNotifiedStoreKey)
            } else {
                it[categoryCapNotifiedStoreKey] = serialized
            }
        }
    }

    fun isBudgetAlertsEnabled(): Flow<Boolean> =
        context.settingsDataStore.data.map { it[budgetAlertsEnabledStoreKey] ?: false }

    suspend fun getBudgetAlertNotified(): Map<Int, Long> {
        val raw = context.settingsDataStore.data.first()[budgetAlertNotifiedStoreKey]
        return parseBudgetAlertNotified(raw)
    }

    suspend fun setBudgetAlertNotified(notified: Map<Int, Long>) {
        val serialized = serializeBudgetAlertNotified(notified)
        context.settingsDataStore.edit {
            if (serialized.isEmpty()) {
                it.remove(budgetAlertNotifiedStoreKey)
            } else {
                it[budgetAlertNotifiedStoreKey] = serialized
            }
        }
    }

    suspend fun clearBudgetAlertNotified() {
        context.settingsDataStore.edit {
            it.remove(budgetAlertNotifiedStoreKey)
        }
    }

    suspend fun setVoiceAiApiKey(apiKey: String) {
        context.settingsDataStore.edit {
            if (apiKey.isBlank()) {
                it.remove(voiceAiApiKeyStoreKey)
            } else {
                it[voiceAiApiKeyStoreKey] = SecurePreferences.encrypt(apiKey.trim())
            }
        }
    }

    suspend fun setGeminiApiKey(apiKey: String) {
        context.settingsDataStore.edit {
            if (apiKey.isBlank()) {
                it.remove(geminiApiKeyStoreKey)
            } else {
                it[geminiApiKeyStoreKey] = SecurePreferences.encrypt(apiKey.trim())
            }
        }
    }

    suspend fun setVoiceAiProvider(url: String, model: String) {
        context.settingsDataStore.edit {
            if (url.isBlank()) {
                it.remove(voiceAiProviderUrlStoreKey)
            } else {
                it[voiceAiProviderUrlStoreKey] = url.trim()
            }
            if (model.isBlank()) {
                it.remove(voiceAiModelStoreKey)
            } else {
                it[voiceAiModelStoreKey] = model.trim()
            }
        }
    }

    suspend fun activateTutorial(name: TUTORS) {
        context.settingsDataStore.edit {
            if (it[name.key] == TUTORIAL_STAGE.PASSED.name) return@edit

            it[name.key] = TUTORIAL_STAGE.READY_TO_SHOW.name
        }
    }

    suspend fun passTutorial(name: TUTORS) {
        context.settingsDataStore.edit {
            it[name.key] = TUTORIAL_STAGE.PASSED.name
        }
    }
}