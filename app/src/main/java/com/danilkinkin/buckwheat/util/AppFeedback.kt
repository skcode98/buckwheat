package com.danilkinkin.buckwheat.util

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RawRes
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.di.hapticsEnabledStoreKey
import com.danilkinkin.buckwheat.di.keyboardHapticsEnabledStoreKey
import com.danilkinkin.buckwheat.di.keyboardSoundEnabledStoreKey
import com.danilkinkin.buckwheat.di.keyboardStartModeStoreKey
import com.danilkinkin.buckwheat.di.soundsEnabledStoreKey
import com.danilkinkin.buckwheat.settings.FeedbackPreferences
import com.danilkinkin.buckwheat.settingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * One in-app feedback moment: a short sound plus an optional vibration pattern.
 *
 * Both channels are gated by the Settings > Feedback switches ([FeedbackPreferences]):
 * the sound only plays while the global sound switch is on, the vibration only while
 * the global haptics switch is on (and the device actually has a vibrator).
 */
enum class FeedbackEvent(
    @RawRes val soundRes: Int,
    val vibrationPattern: LongArray?,
) {
    /** A transaction was saved (keyboard apply, voice commit, AI-confirmed card). */
    SAVE_SUCCESS(R.raw.feedback_save, longArrayOf(0, 40, 80, 60)),

    /** A rule with a BLOCK action refused the save; the caller shows the reason. */
    SAVE_BLOCKED(R.raw.feedback_error, longArrayOf(0, 120)),

    /** A new budget period was set up. */
    BUDGET_START(R.raw.feedback_budget_start, longArrayOf(0, 30, 60, 40, 110, 60)),

    /** The active budget was adjusted. */
    BUDGET_CHANGE(R.raw.feedback_budget_change, longArrayOf(0, 40)),

    /** The budget period finished (manually or automatically). */
    BUDGET_COMPLETE(R.raw.feedback_budget_complete, longArrayOf(0, 60, 100, 60, 180, 80, 280, 120)),

    /** An AI answer (possibly a chart) landed in the open chat. */
    MESSAGE(R.raw.feedback_message, longArrayOf(0, 25)),
    ;
}

/**
 * Process-wide sound + vibration feedback engine.
 *
 * [init] is called once from `Application.onCreate`; it builds the SoundPool and the
 * vibrator handle and keeps a live [FeedbackPreferences] snapshot in sync with the
 * settings DataStore, so [play] stays synchronous and safe to call from any thread
 * (view models, coroutines, composables). Keyboard key clicks deliberately reuse the
 * Compose haptics already wired in `Keyboard.keyFeedback` and only add the sound here.
 */
object AppFeedback {

    /** Collapses accidental bursts (voice batches, fast double taps) into one feedback. */
    private const val DEBOUNCE_MS = 400L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val soundIds = ConcurrentHashMap<Int, Int>()
    private val lastPlayedAt = ConcurrentHashMap<FeedbackEvent, Long>()

    private var appContext: Context? = null
    private var soundPool: SoundPool? = null
    private var vibrator: Vibrator? = null

    @Volatile
    private var prefs: FeedbackPreferences = FeedbackPreferences.DEFAULT

    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        appContext = app

        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(attributes)
            .build()

        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

        // Mirror the feedback switches so play() never has to suspend. Same keys the
        // Settings screen writes through SettingsRepository.
        scope.launch {
            app.settingsDataStore.data
                .map { p ->
                    FeedbackPreferences.fromRaw(
                        hapticsEnabled = p[hapticsEnabledStoreKey],
                        soundsEnabled = p[soundsEnabledStoreKey],
                        keyboardHapticsEnabled = p[keyboardHapticsEnabledStoreKey],
                        keyboardSoundEnabled = p[keyboardSoundEnabledStoreKey],
                        keyboardStartMode = p[keyboardStartModeStoreKey],
                    )
                }
                .distinctUntilChanged()
                .collect { prefs = it }
        }
    }

    /**
     * Plays [event]'s sound (when the sound switch is on) and vibrates (when the
     * haptics switch is on). Repeated calls of the same event within [DEBOUNCE_MS]
     * are collapsed so batch saves do not machine-gun.
     */
    fun play(event: FeedbackEvent) {
        if (!shouldPlay(event)) return
        if (prefs.soundsEnabled) {
            playSound(event.soundRes, volume = 0.9f)
        }
        event.vibrationPattern?.let { vibrate(it) }
    }

    /**
     * Keyboard key click sound. Gated by the effective keyboard sound switch
     * (global AND keyboard-specific); the matching vibration is already produced by
     * the Compose haptics in `Keyboard.keyFeedback`, so nothing vibrates here.
     */
    fun playKeyClick() {
        if (!prefs.isKeyboardSoundActive) return
        playSound(R.raw.feedback_key_click, volume = 0.55f)
    }

    private fun shouldPlay(event: FeedbackEvent): Boolean {
        val now = System.currentTimeMillis()
        val last = lastPlayedAt.put(event, now)
        return last == null || now - last >= DEBOUNCE_MS
    }

    private fun playSound(@RawRes res: Int, volume: Float) {
        val pool = soundPool ?: return
        val ctx = appContext ?: return
        val id = soundIds.getOrPut(res) { pool.load(ctx, res, 1) }
        if (id != 0) {
            pool.play(id, volume, volume, 1, 0, 1f)
        }
    }

    private fun vibrate(pattern: LongArray) {
        if (!prefs.hapticsEnabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        v.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }
}