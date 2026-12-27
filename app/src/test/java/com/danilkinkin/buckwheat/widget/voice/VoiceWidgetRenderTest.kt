package com.danilkinkin.buckwheat.widget.voice

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.R
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Guards the voice widget's foreground-service tap path. Glance composition itself is
// verified on-device (emulator E2E): Robolectric's widget.update() does not run
// provideGlance, so a render test here would be a false-green (it silently passed while
// the on-device widget threw "Error: No set" from LocalContentColor).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VoiceWidgetRenderTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun startupViewInflatesWithTwoIndependentActions() {
        val view: View = voiceFallbackViews(context, 42).apply(context, FrameLayout(context))
        assertTrue(view.findViewById<View>(R.id.voice_open).hasOnClickListeners())
        assertTrue(view.findViewById<View>(R.id.voice_record).hasOnClickListeners())
    }

    @Test
    fun foregroundServicePendingIntentBuilds() {
        val pendingIntent = PendingIntent.getForegroundService(
            context,
            0,
            Intent(context, VoiceWidgetCommitService::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        assertNotNull(pendingIntent)
    }
}
