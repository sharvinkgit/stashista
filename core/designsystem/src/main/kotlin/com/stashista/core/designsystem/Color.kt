package com.stashista.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Every colour a screen may use (docs/REDESIGN.md section 2.1). Read it with `StashistaTheme.colors`.
 * Material components get the same values through [toColorScheme].
 */
@Immutable
data class StashistaColors(
    /** Screen background. */
    val background: Color,
    /** Cards, fields, menus, sheets. */
    val surface: Color,
    /** Behind pictures, price strip, progress track, quiet buttons, loading blocks. */
    val surfaceHigh: Color,
    /** Dividers only; never the only edge of a control. */
    val line: Color,
    /** Edges of fields, switches and outlined buttons. */
    val outline: Color,
    val text: Color,
    val text2: Color,
    /** Links and icons, never a big button. */
    val primary: Color,
    val onPrimary: Color,
    /** Selection and tonal buttons. */
    val container: Color,
    val onContainer: Color,
    /** "In stock", "Working". */
    val ok: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    /** Accent on [text] as a background, for snackbars. */
    val inversePrimary: Color,
    val isDark: Boolean,
    // Theva's extra roles. The defaults are the base colours above.
    /** Chip, tag and source text. */
    val textSoft: Color = text2,
    /** The one yellow button, Add. Never the only sign of a state. */
    val action: Color = primary,
    val onAction: Color = onPrimary,
    /** Segmented switch. */
    val track: Color = surfaceHigh,
    val trackSelected: Color = surface,
    /** Fill of a chosen heart; its line stays [primary]. */
    val heart: Color = primary,
    /** Card while pressed. */
    val pressed: Color = surfaceHigh,
    /** Tick circle, with a white tick. */
    val okFill: Color = ok,
)

/** The one Theva look. */
val ThevaLight = StashistaColors(
    background = rgb(0xFFFAF0), surface = rgb(0xFFFFFF), surfaceHigh = rgb(0xF1E3C9), line = rgb(0xF0E2C8),
    outline = rgb(0xA5885F), text = rgb(0x3A2118), text2 = rgb(0x7A5C4B),
    primary = rgb(0x8A4B14), onPrimary = rgb(0xFFFFFF), container = rgb(0xFFEDB5), onContainer = rgb(0x3A2118),
    ok = rgb(0x2E7D4F), error = rgb(0xB3261E), onError = rgb(0xFFFFFF),
    errorContainer = rgb(0xFBE3E0), onErrorContainer = rgb(0x5E0F0B), inversePrimary = rgb(0xFFBF4D), isDark = false,
    textSoft = rgb(0x5C4133), action = rgb(0xFFBF4D), onAction = rgb(0x3A2118),
    track = rgb(0xF3E4C6), trackSelected = rgb(0xFFFFFF), heart = rgb(0xE08A00), pressed = rgb(0xFFF6E2),
    okFill = rgb(0x2E7D4F),
)

val ThevaDark = StashistaColors(
    background = rgb(0x1E1410), surface = rgb(0x2B1E18), surfaceHigh = rgb(0x3A2A21), line = rgb(0x45332A),
    outline = rgb(0x9A8064), text = rgb(0xFFF3E0), text2 = rgb(0xCDB5A3),
    primary = rgb(0xF0B868), onPrimary = rgb(0x1E1410), container = rgb(0x4A3620), onContainer = rgb(0xFFF3E0),
    ok = rgb(0x8FD6A6), error = rgb(0xFF9A8F), onError = rgb(0x1E1410),
    errorContainer = rgb(0x5C1A15), onErrorContainer = rgb(0xFFDAD5), inversePrimary = rgb(0x8A4B14), isDark = true,
    textSoft = rgb(0xE4CFBD), action = rgb(0xFFBF4D), onAction = rgb(0x3A2118),
    track = rgb(0x32231C), trackSelected = rgb(0x5A4227), heart = rgb(0xFFBF4D), pressed = rgb(0x4A3620),
    okFill = rgb(0x2E7D4F),
)

/** Parts that look the same in light and dark: things drawn on pictures, and behind sheets. */
object ThevaFixed {
    /** Length or price on a picture. */
    val badge = Color(0xD624120A)
    val onBadge = Color.White
    /** The three-dot circle. */
    val dots = Color(0xF0FFFAF0)
    val onDots = Color(0xFF3A2118)
    val scrim = Color(0x802C160C)
}

internal fun rgb(hex: Long) = Color(0xFF000000L or hex)

/** Material roles from our tokens. No tonal tint: surfaces come from the palette only. */
fun StashistaColors.toColorScheme(): ColorScheme {
    val scheme = if (isDark) darkColorScheme() else lightColorScheme()
    return scheme.copy(
        primary = primary, onPrimary = onPrimary,
        primaryContainer = container, onPrimaryContainer = onContainer,
        inversePrimary = inversePrimary,
        secondary = primary, onSecondary = onPrimary,
        secondaryContainer = container, onSecondaryContainer = onContainer,
        tertiary = primary, onTertiary = onPrimary,
        tertiaryContainer = container, onTertiaryContainer = onContainer,
        background = background, onBackground = text,
        surface = background, onSurface = text,
        surfaceVariant = surfaceHigh, onSurfaceVariant = text2,
        surfaceTint = Color.Transparent,
        inverseSurface = text, inverseOnSurface = background,
        error = error, onError = onError,
        errorContainer = errorContainer, onErrorContainer = onErrorContainer,
        outline = outline, outlineVariant = line,
        scrim = ThevaFixed.scrim.copy(alpha = 1f), // Material sets its own alpha.
        surfaceBright = surface, surfaceDim = background,
        // Sheets and dialogs take the page colour; fields and menus are cards.
        surfaceContainerLowest = surface, surfaceContainerLow = background, surfaceContainer = surface,
        surfaceContainerHigh = background, surfaceContainerHighest = surfaceHigh,
    )
}
