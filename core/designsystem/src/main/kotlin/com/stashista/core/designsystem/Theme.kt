// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * The app's theme, Theva. Takes plain values, so it can be shown before settings are read.
 *
 * @param textScale the in-app text size (1.0, 1.18 or 1.36), on top of the phone's font scale, held at 2.0.
 * @param itemsPerRow 2 or 3 cards per row, read by [GridSpec].
 * @param reduceMotion the in-app switch; the phone's "remove animations" setting is also honoured.
 */
@Composable
fun StashistaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    textScale: Float = 1f,
    itemsPerRow: Int = 3,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) ThevaDark else ThevaLight
    val scheme = remember(colors) { colors.toColorScheme() }
    val materialShapes = remember { ThevaShapes.material() }
    // Cards widen with the text, the phone's own size included; past 1.8 a phone would be left with one column.
    val gridScale = (LocalDensity.current.fontScale * textScale).coerceIn(1f, MAX_GRID_SCALE)
    CompositionLocalProvider(
        LocalColors provides colors,
        LocalShapes provides ThevaShapes,
        LocalGrid provides remember(itemsPerRow, gridScale) { GridSpec(itemsPerRow, gridScale) },
        LocalTextScale provides textScale,
        LocalReduceMotion provides (reduceMotion || systemAnimationsOff()),
    ) {
        MaterialTheme(colorScheme = scheme, shapes = materialShapes, typography = StashistaTypography) {
            ScaledText(content)
        }
    }
}

/**
 * Applies the text size setting. A dialog, sheet or popup is a new window that starts again from the phone's own
 * scale, so its content must be wrapped in this once. Never wrap anything else: it would be scaled twice.
 */
@Composable
fun ScaledText(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val textScale = LocalTextScale.current
    val fontScale = (density.fontScale * textScale).coerceAtMost(MAX_FONT_SCALE)
    // Left alone at the normal size: a new Density would lose Android 14's non-linear font scaling.
    val scaled = if (textScale == 1f) density else Density(density.density, fontScale)
    CompositionLocalProvider(LocalDensity provides scaled, content = content)
}

private const val MAX_FONT_SCALE = 2f
private const val MAX_GRID_SCALE = 1.8f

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

private val LocalColors = staticCompositionLocalOf { ThevaLight }
private val LocalShapes = staticCompositionLocalOf { ThevaShapes }
private val LocalGrid = staticCompositionLocalOf { GridSpec(itemsPerRow = 3, textScale = 1f) }
private val LocalTextScale = staticCompositionLocalOf { 1f }

/** Read once per theme: the scale rarely changes while the app runs, and a new activity reads it again. */
@Composable
private fun systemAnimationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
