package com.danilkinkin.buckwheat.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.edit
import com.danilkinkin.buckwheat.appAppearance
import com.danilkinkin.buckwheat.appCategoryOverrides
import com.danilkinkin.buckwheat.appTheme
import com.danilkinkin.buckwheat.settingsDataStore
import com.danilkinkin.buckwheat.tools.TextContrast
import com.danilkinkin.buckwheat.tools.rememberToolsExtras
import com.danilkinkin.buckwheat.ui.harmonize.palettes.CorePalette
import com.danilkinkin.buckwheat.util.combineColors
import kotlinx.coroutines.flow.first


enum class ThemeMode { LIGHT, NIGHT, SYSTEM }

fun darkColorScheme(seed: Color = colorSeed): ColorScheme {
    val palette = CorePalette.contentOf(seed.toArgb())
    
    return darkColorScheme(
        primary = Color(palette.a1.tone(80)),
        onPrimary = Color(palette.a1.tone(20)),
        primaryContainer = Color(palette.a1.tone(30)),
        onPrimaryContainer = Color(palette.a1.tone(90)),
        inversePrimary = Color(palette.a1.tone(40)),
        secondary = Color(palette.a2.tone(80)),
        onSecondary = Color(palette.a2.tone(20)),
        secondaryContainer = Color(palette.a2.tone(30)),
        onSecondaryContainer = Color(palette.a2.tone(90)),
        tertiary = Color(palette.a3.tone(80)),
        onTertiary = Color(palette.a3.tone(20)),
        tertiaryContainer = Color(palette.a3.tone(30)),
        onTertiaryContainer = Color(palette.a3.tone(90)),
        background = Color(palette.n1.tone(10)),
        onBackground = Color(palette.n1.tone(90)),
        surface = Color(palette.n1.tone(10)),
        surfaceDim = Color(palette.n1.tone(6)),
        surfaceBright = Color(palette.n1.tone(24)),
        surfaceContainerLowest = Color(palette.n1.tone(4)),
        surfaceContainerLow = tinted(palette, 12, 0.12f),
        surfaceContainer = tinted(palette, 16, 0.16f),
        surfaceContainerHigh = tinted(palette, 22, 0.16f),
        surfaceContainerHighest = tinted(palette, 28, 0.18f),
        onSurface = Color(palette.n1.tone(90)),
        surfaceVariant = tinted(palette, 30, 0.20f),
        onSurfaceVariant = Color(palette.n1.tone(80)),
        surfaceTint = Color(palette.a1.tone(80)),
        inverseSurface = Color(palette.n1.tone(90)),
        inverseOnSurface = Color(palette.n1.tone(20)),
        error = Color(palette.error.tone(80)),
        onError = Color(palette.error.tone(20)),
        errorContainer = Color(palette.error.tone(30)),
        onErrorContainer = Color(palette.error.tone(80)),
        outline = Color(palette.n2.tone(60)),
        outlineVariant = Color(palette.n2.tone(30)),
        scrim = Color(palette.n1.tone(30)), //
    )
}

fun lightColorScheme(seed: Color = colorSeed): ColorScheme {
    val palette = CorePalette.contentOf(seed.toArgb())

    return lightColorScheme(
        primary = Color(palette.a1.tone(40)),
        onPrimary = Color(palette.a1.tone(100)),
        primaryContainer = Color(palette.a1.tone(90)),
        onPrimaryContainer = Color(palette.a1.tone(10)),
        inversePrimary = Color(palette.a1.tone(80)),
        secondary = Color(palette.a2.tone(40)),
        onSecondary = Color(palette.a2.tone(100)),
        secondaryContainer = Color(palette.a2.tone(90)),
        onSecondaryContainer = Color(palette.a2.tone(10)),
        tertiary = Color(palette.a3.tone(40)),
        onTertiary = Color(palette.a3.tone(100)),
        tertiaryContainer = Color(palette.a3.tone(90)),
        onTertiaryContainer = Color(palette.a3.tone(10)),
        background = Color(palette.n1.tone(99)),
        onBackground = Color(palette.n1.tone(10)),
        surface = Color(palette.n1.tone(99)),
        surfaceDim = Color(palette.n1.tone(87)),
        surfaceBright = Color(palette.n1.tone(99)),
        surfaceContainerLowest = Color(palette.n1.tone(100)),
        surfaceContainerLow = tinted(palette, 96, 0.14f),
        surfaceContainer = tinted(palette, 94, 0.18f),
        surfaceContainerHigh = tinted(palette, 92, 0.20f),
        surfaceContainerHighest = tinted(palette, 90, 0.22f),
        onSurface = Color(palette.n1.tone(10)),
        surfaceVariant = tinted(palette, 90, 0.24f),
        onSurfaceVariant = Color(palette.n1.tone(30)),
        surfaceTint = Color(palette.a1.tone(40)),
        inverseSurface = Color(palette.n1.tone(20)),
        inverseOnSurface = Color(palette.n1.tone(95)),
        error = Color(palette.error.tone(40)),
        onError = Color(palette.error.tone(100)),
        errorContainer = Color(palette.error.tone(90)),
        onErrorContainer = Color(palette.error.tone(10)),
        outline = Color(palette.n2.tone(50)),
        outlineVariant = Color(palette.n2.tone(80)),
        scrim = Color(palette.n1.tone(90)), //
    )
}

/**
 * Subtle accent cast on neutral surface roles: cards, sheets and chips pick up a whisper
 * of the seed hue instead of flat grey, so the whole app reads fresh and branded. The
 * blend is same-tone, which keeps luminance — and therefore text contrast — intact.
 */
private fun tinted(palette: CorePalette, tone: Int, amount: Float): Color =
    combineColors(Color(palette.n1.tone(tone)), Color(palette.a1.tone(tone)), amount)


@Composable
fun isNightMode(): Boolean = when (LocalContext.current.appTheme) {
    ThemeMode.LIGHT -> false
    ThemeMode.NIGHT -> true
    else -> isSystemInDarkTheme()
}

/**
 * Pure-black surface variant for AMOLED panels. Only background/surface roles change; text,
 * accent and error roles keep the tones chosen by the seed so contrast is preserved.
 */
internal fun ColorScheme.withAmoled(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF101010),
    surfaceContainerHigh = Color(0xFF171717),
    surfaceContainerHighest = Color(0xFF1F1F1F),
    surfaceBright = Color(0xFF262626),
    surfaceVariant = Color(0xFF161616),
    scrim = Color.Black,
)

/**
 * Stronger secondary text and outlines for low-vision users. Accent hues are untouched so the
 * brand colors and the validated [CategoryPalette] stay accurate; only neutral contrast grows.
 */
internal fun ColorScheme.withHighContrast(dark: Boolean): ColorScheme = copy(
    onSurfaceVariant = if (dark) Color(0xFFEDEDED) else Color(0xFF151515),
    outline = if (dark) Color(0xFFE8E8E8) else Color(0xFF202020),
    outlineVariant = if (dark) Color(0xFFA8A8A8) else Color(0xFF606060),
    surfaceVariant = if (dark) Color(0xFF2C2C2C) else Color(0xFFDCDCDC),
)

@Composable
fun BuckwheatTheme(
    darkTheme: Boolean = isNightMode(),
    dynamicColor: Boolean = false,
    appearance: Appearance = LocalContext.current.appAppearance,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val (toolsExtras, _) = rememberToolsExtras()
    val seed = appearance.accent.seed
    val baseScheme = when {
        seed == null && dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> darkColorScheme(seed ?: colorSeed)
        else -> lightColorScheme(seed ?: colorSeed)
    }
    val scheme = baseScheme
        .let { if (darkTheme && appearance.amoled) it.withAmoled() else it }
        .let {
            if (appearance.highContrast || toolsExtras.textContrast == TextContrast.HIGH) {
                it.withHighContrast(darkTheme)
            } else {
                it
            }
        }
    val type = remember(context, appearance.font, appearance.size) {
        typography(context, appearance.font, appearance.size)
    }
    val shapeSet = remember(appearance.roundness) { materialShapes(appearance.roundness) }
    CompositionLocalProvider(
        LocalAppearance provides appearance,
        LocalCategoryOverrides provides context.appCategoryOverrides,
        LocalReduceMotion provides appearance.reduceMotion,
        LocalUiDensity provides appearance.density,
    ) {
        MaterialTheme(colorScheme = scheme, shapes = shapeSet, typography = type, content = content)
    }
}

suspend fun saveAppearance(context: Context, appearance: Appearance) {
    context.settingsDataStore.edit { appearance.write(it) }
    context.appAppearance = appearance
}

// Category color/icon overrides live outside [Appearance] so the appearance sheet's draft,
// reset and apply can never clobber them. Saved immediately from the category picker.
suspend fun saveCategoryOverrides(context: Context, overrides: CategoryOverrides) {
    context.settingsDataStore.edit { prefs ->
        val serialized = overrides.serialize()
        if (serialized.isEmpty()) {
            prefs.remove(categoryOverridesStoreKey)
        } else {
            prefs[categoryOverridesStoreKey] = serialized
        }
    }
    context.appCategoryOverrides = overrides
}

suspend fun switchTheme(context: Context, mode: ThemeMode) {
    saveAppearance(context, context.appAppearance.copy(mode = mode))
}

suspend fun syncTheme(context: Context) {
    val prefs = context.settingsDataStore.data.first()
    context.appAppearance = Appearance.read(prefs)
    context.appCategoryOverrides = CategoryOverrides.parse(prefs[categoryOverridesStoreKey])
}