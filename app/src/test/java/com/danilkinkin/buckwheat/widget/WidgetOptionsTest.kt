package com.danilkinkin.buckwheat.widget

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetOptionsTest {
    @Test
    fun changingDefaultsOnlyAffectsNewCopies() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val kind = WidgetKind.WEEKLY
        val original = TileOptions(TileStyle.DARK, 65, 12, true, 7L, "FOOD")
        original.save(context, kind, 0)
        assertEquals(original, TileOptions.read(context, kind, 11))
        val updated = TileOptions(style = TileStyle.SOFT)
        updated.save(context, kind, 0)
        assertEquals(updated, TileOptions.read(context, kind, 12))
        assertEquals(original, TileOptions.read(context, kind, 11))
        TileOptions.remove(context, kind, 11)
        assertEquals(updated, TileOptions.read(context, kind, 11))
    }

    @Test
    fun corruptSettingsHideAmountsAndDimensionsAreBounded() {
        assertTrue(TileOptions.parse("{").hidden)
        assertTrue(TileOptions.parse("""{"style":"UNKNOWN"}""").hidden)
        val options = TileOptions.parse("""{"opacity":-1,"radius":999}""")
        assertEquals(40, options.opacity)
        assertEquals(40, options.radius)
    }
}
