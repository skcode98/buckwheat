package com.danilkinkin.buckwheat.notifications

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.danilkinkin.buckwheat.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotificationRouteTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private val payload = NotificationRoute.payload(
        kind = NotificationRoute.Kind.OVERSPENDING,
        title = "Budget exceeded",
        text = "You have spent 12 more than your daily budget",
        details = listOf("Over budget" to "12", "Daily budget" to "500"),
        actionSheet = "analytics",
    )

    @Test
    fun `payload survives an intent round trip`() {
        val intent = NotificationRoute.openIntent(context, payload)

        assertEquals(payload, NotificationRoute.fromIntent(intent))
    }

    @Test
    fun `plain intents are ignored`() {
        val intent = Intent(context, MainActivity::class.java)

        assertNull(NotificationRoute.fromIntent(intent))
    }

    @Test
    fun `clear removes every routing extra`() {
        val intent = NotificationRoute.openIntent(context, payload)

        NotificationRoute.clear(intent)

        assertNull(NotificationRoute.fromIntent(intent))
        assertTrue(intent.extras?.isEmpty() != false)
    }
}
