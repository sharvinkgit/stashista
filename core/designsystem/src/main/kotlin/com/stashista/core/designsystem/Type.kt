package com.stashista.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

/*
 * Baloo 2 (headings, variable weight) and Mukta (text), unchanged files from github.com/google/fonts,
 * commit ba5b6e57f9ba58c967fbe54dafb5eaa12fcc77c9:
 *   ofl/baloo2/Baloo2[wght].ttf   SHA-256 d47a6852548059b1db49a1319d06d499d546c3fa2237cf9eee9c43c8abb025c2
 *   ofl/mukta/Mukta-Regular.ttf   SHA-256 2958e4af564507df2a856164df6f9978dacb03f999a4f34a0c269dc8a4de9688
 *   ofl/mukta/Mukta-SemiBold.ttf  SHA-256 f437fb098f8f29acb8628617cb2682f0780ef22fa8b0443de1f66090c36e510a
 * Licence: SIL Open Font License 1.1, texts in assets/licences/. Both draw ₹, € and Devanagari.
 */
private val Baloo = FontFamily(
    Font(R.font.baloo2, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

private val Mukta = FontFamily(
    Font(R.font.mukta_regular, FontWeight.Normal),
    Font(R.font.mukta_semibold, FontWeight.SemiBold),
)

/** Mukta has tall lines, so the font's own padding is off and the given line height is the whole line. */
private fun style(family: FontFamily, weight: FontWeight, size: Int, line: Float) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = 0.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

private fun heading(size: Int, line: Int) = style(Baloo, FontWeight.Bold, size, line.toFloat())
private fun body(size: Int, line: Float) = style(Mukta, FontWeight.Normal, size, line)
private fun label(size: Int, line: Float) = style(Mukta, FontWeight.SemiBold, size, line)

/**
 * The type scale (docs/REDESIGN.md section 2.2). Screens use these slots and never set sizes. The slots the
 * table does not name keep Material's sizes in the app's fonts.
 */
internal val StashistaTypography: Typography = Typography().let { m3 ->
    Typography(
        displayLarge = m3.displayLarge.copy(fontFamily = Baloo),
        displayMedium = m3.displayMedium.copy(fontFamily = Baloo),
        displaySmall = heading(32, 32), // Initials of a creator
        headlineLarge = m3.headlineLarge.copy(fontFamily = Baloo),
        headlineMedium = m3.headlineMedium.copy(fontFamily = Baloo),
        headlineSmall = heading(20, 25), // Empty and saved titles
        titleLarge = heading(18, 22), // Page title
        titleMedium = heading(17, 21), // Name, share card
        titleSmall = heading(16, 20), // App name, list heading, sheet title
        bodyLarge = body(15, 21f), // Add box, big fields
        bodyMedium = body(14, 20f), // Rows, body
        bodySmall = body(13, 18f), // Second line
        labelLarge = label(15, 20f), // Big buttons
        labelMedium = label(12, 15.5f), // Card title, chips, switch
        labelSmall = label(11, 15f), // Card source; bottom bar (normal weight when not chosen)
    )
}

/** Styles Material's scale has no slot for. */
object StashistaType {
    /** Tags, badge on a picture. */
    val tag = label(10, 15f)
}

/** Prices and counts: figures of equal width, so columns and changing numbers do not jump. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")
