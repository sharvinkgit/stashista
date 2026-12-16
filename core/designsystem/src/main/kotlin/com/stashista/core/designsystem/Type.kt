package com.stashista.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * Figtree, variable weight 300 to 900, version 2.002.
 * Source: github.com/google/fonts, ofl/figtree/Figtree[wght].ttf, commit 7888febb355d9e2c2c4aa357d20734e383f2198f
 * (upstream github.com/erikdkennedy/figtree). SHA-256 26ad3db9b31ff7dde67a91ff515d022d2f495cd506590699cf264f0bfe6fb714.
 * Licence: SIL Open Font License 1.1, text in assets/licences/figtree-OFL.txt.
 * Draws ₹, € and £. It has tabular figures (`tnum`); its figures are lining already.
 */
private fun figtree(weight: Int) = Font(
    R.font.figtree,
    FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Figtree = FontFamily(figtree(400), figtree(500), figtree(600))

private fun style(size: Float, line: Int, weight: Int) = TextStyle(
    fontFamily = Figtree,
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = 0.sp,
)

private fun TextStyle.inFigtree() = copy(fontFamily = Figtree, letterSpacing = 0.sp)

/**
 * The type scale of look B (DESIGN.md section 3). Screens use these slots and never set sizes.
 * `titleLarge` is the screen title one step smaller, for titles that do not fit.
 */
internal val StashistaTypography: Typography = Typography().let { m3 ->
    Typography(
        displayLarge = m3.displayLarge.inFigtree(),
        displayMedium = m3.displayMedium.inFigtree(),
        displaySmall = m3.displaySmall.inFigtree(),
        headlineLarge = m3.headlineLarge.inFigtree(),
        headlineMedium = m3.headlineMedium.inFigtree(),
        headlineSmall = style(26f, 32, 600), // Screen title
        titleLarge = style(23f, 28, 600), // Screen title that does not fit
        titleMedium = style(18f, 24, 600), // Section, card title, price
        titleSmall = style(14f, 17, 600), // Tile title
        bodyLarge = style(16f, 23, 400), // Body
        bodyMedium = m3.bodyMedium.inFigtree(),
        bodySmall = style(14f, 19, 400), // Secondary
        labelLarge = style(15f, 21, 600), // Button, control
        labelMedium = style(12.5f, 16, 500), // Bottom bar label
        labelSmall = m3.labelSmall.inFigtree(),
    )
}

/** Prices and counts: figures of equal width, so columns and changing numbers do not jump. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")
