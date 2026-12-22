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
    // Theva's extra roles. The defaults keep the old palettes compiling until they are removed.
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

/** The old palettes. The theme no longer uses them; they stay until the user decides to drop them. */
enum class Palette(val id: String, internal val light: StashistaColors, internal val dark: StashistaColors) {
    Harbour(
        "harbour",
        lightColors(0xE6EEF1, 0xFAFDFE, 0xD8E6EA, 0xC6D8DC, 0x617980, 0x111D20, 0x3E5156, 0x026071, 0xC9E6ED, 0x02343E, 0x80D3E7),
        darkColors(0x0D1416, 0x192225, 0x243033, 0x344346, 0x7C9096, 0xE9F0F2, 0xADBEC3, 0x80D3E7, 0x011F26, 0x084551, 0xCBEFF9, 0x026071),
    ),
    Cobalt(
        "cobalt",
        lightColors(0xEAEDF3, 0xFBFCFE, 0xDDE3EE, 0xCED4E2, 0x6C7587, 0x161B23, 0x464D5B, 0x1C4CC8, 0xD5E0F6, 0x1B2C51, 0x9FBDFC),
        darkColors(0x101318, 0x1D2027, 0x292E37, 0x3A404B, 0x848C9C, 0xECEEF4, 0xB4BBC8, 0x9FBDFC, 0x0E1A32, 0x2D3C5D, 0xDDE8FE, 0x1C4CC8),
    ),
    Moss(
        "moss",
        lightColors(0xE9EEE9, 0xFBFDFB, 0xDDE6DD, 0xCCD8CC, 0x6A796A, 0x151D15, 0x455145, 0x2F5F32, 0xD3E6D3, 0x133716, 0xA0D4A0),
        darkColors(0x0F140F, 0x1C221C, 0x283028, 0x394339, 0x839083, 0xEBF0EB, 0xB3BEB3, 0xA0D4A0, 0x09200B, 0x284529, 0xD8EFD8, 0x2F5F32),
    ),
    Marigold(
        "marigold",
        lightColors(0xF0ECE6, 0xFDFCFA, 0xE9E2D7, 0xDCD3C6, 0x7E7361, 0x1F1A11, 0x554C3E, 0x7C5503, 0xECDEC9, 0x3F2901, 0xF9BF60),
        darkColors(0x16120D, 0x242019, 0x332D24, 0x463F34, 0x958B7C, 0xF1EEE9, 0xC2B9AD, 0xF9BF60, 0x261700, 0x4E3914, 0xF7E5CB, 0x7C5503),
    ),
    Brick(
        "brick",
        lightColors(0xF2EBE8, 0xFEFCFB, 0xEDE0DB, 0xE1D0CA, 0x856F67, 0x221814, 0x594942, 0x973E16, 0xF3D9CF, 0x4A200E, 0xF9AC8E),
        darkColors(0x17110F, 0x261E1B, 0x362B27, 0x493C38, 0x9A8880, 0xF3EDEA, 0xC6B7B1, 0xF9AC8E, 0x2D1106, 0x573223, 0xFEE1D6, 0x973E16),
    ),
    Graphite(
        "graphite",
        lightColors(0xECEDEF, 0xFCFCFD, 0xE1E3E7, 0xD2D4D9, 0x71747B, 0x191B1E, 0x4B4D52, 0x32353C, 0xDCE0E8, 0x2B2E34, 0xD5D7DD),
        darkColors(0x121315, 0x1F2023, 0x2C2E31, 0x3E4044, 0x898C92, 0xEDEEF0, 0xB8BABF, 0xD5D7DD, 0x181B20, 0x3A3D44, 0xE4E8F0, 0x32353C),
    ),
    ;

    fun colors(dark: Boolean): StashistaColors = if (dark) this.dark else light

    companion object {
        val Default = Harbour

        fun fromId(id: String?): Palette = entries.firstOrNull { it.id == id } ?: Default
    }
}

internal fun rgb(hex: Long) = Color(0xFF000000L or hex)

// Status colours are the same in every palette.
private fun lightColors(
    bg: Long, surface: Long, high: Long, line: Long, outline: Long, text: Long, text2: Long,
    primary: Long, container: Long, onContainer: Long, inversePrimary: Long,
) = StashistaColors(
    rgb(bg), rgb(surface), rgb(high), rgb(line), rgb(outline), rgb(text), rgb(text2),
    primary = rgb(primary), onPrimary = rgb(0xFFFFFF), container = rgb(container), onContainer = rgb(onContainer),
    ok = rgb(0x1C6238), error = rgb(0xA8201A), onError = rgb(0xFFFFFF),
    errorContainer = rgb(0xFBE3E0), onErrorContainer = rgb(0x5E0F0B),
    inversePrimary = rgb(inversePrimary), isDark = false,
)

private fun darkColors(
    bg: Long, surface: Long, high: Long, line: Long, outline: Long, text: Long, text2: Long,
    primary: Long, onPrimary: Long, container: Long, onContainer: Long, inversePrimary: Long,
) = StashistaColors(
    rgb(bg), rgb(surface), rgb(high), rgb(line), rgb(outline), rgb(text), rgb(text2),
    primary = rgb(primary), onPrimary = rgb(onPrimary), container = rgb(container), onContainer = rgb(onContainer),
    ok = rgb(0x8FD6A6), error = rgb(0xFFB3AB), onError = rgb(0x5E0F0B),
    errorContainer = rgb(0x5C1A15), onErrorContainer = rgb(0xFFDAD5),
    inversePrimary = rgb(inversePrimary), isDark = true,
)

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
