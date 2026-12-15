package com.stashista.core.designsystem

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * One look, its shapes and colours. Regular is the only style now; Girly (P5-04) becomes a second instance and a
 * `style` parameter with a default, so callers do not change.
 */
private class Style(val shapes: StashistaShapes, val colors: (paletteId: String, dark: Boolean) -> StashistaColors)

private val Regular = Style(RegularShapes) { id, dark -> Palette.fromId(id).colors(dark) }

/**
 * The app's theme, look B "Shelf". Takes plain values, so it can be shown before settings are read.
 *
 * @param paletteId a [Palette.id]; unknown ids, such as the stored "default", use [Palette.Default].
 * @param accent a colour the user picked, as ARGB. When set it replaces the palette's accent, adjusted for contrast.
 * @param reduceMotion the in-app switch; the phone's "remove animations" setting is also honoured.
 * @param compactGrid makes grid tiles 20 dp smaller.
 */
@Composable
fun StashistaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    paletteId: String = Palette.Default.id,
    accent: Int? = null,
    reduceMotion: Boolean = false,
    compactGrid: Boolean = false,
    content: @Composable () -> Unit,
) {
    val style = Regular
    val colors = remember(darkTheme, paletteId, accent) {
        if (accent != null) customAccentColors(accent, darkTheme) else style.colors(paletteId, darkTheme)
    }
    val scheme = remember(colors) { colors.toColorScheme() }
    val materialShapes = remember(style) { style.shapes.material() }
    CompositionLocalProvider(
        LocalColors provides colors,
        LocalShapes provides style.shapes,
        LocalGrid provides remember(compactGrid) { GridSpec(compactGrid) },
        LocalReduceMotion provides (reduceMotion || systemAnimationsOff()),
    ) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = materialShapes,
            typography = StashistaTypography,
            content = content,
        )
    }
}

/** Tokens of the current theme, for what Material's own theme does not carry. */
object StashistaTheme {
    val colors: StashistaColors
        @Composable @ReadOnlyComposable get() = LocalColors.current

    val shapes: StashistaShapes
        @Composable @ReadOnlyComposable get() = LocalShapes.current

    val grid: GridSpec
        @Composable @ReadOnlyComposable get() = LocalGrid.current

    val reduceMotion: Boolean
        @Composable @ReadOnlyComposable get() = LocalReduceMotion.current
}

private val LocalColors = staticCompositionLocalOf { Palette.Default.light }
private val LocalShapes = staticCompositionLocalOf { RegularShapes }
private val LocalGrid = staticCompositionLocalOf { GridSpec(compact = false) }

/** Read once per theme: the scale rarely changes while the app runs, and a new activity reads it again. */
@Composable
private fun systemAnimationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
