package com.stashista.core.designsystem

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Colours for an accent the user picked (DESIGN.md section 1, "Custom accent"). The hue is kept; lightness and chroma
 * move until every text pair passes 4.5:1. Surfaces come from the built-in palette with the nearest hue, or
 * Graphite for a nearly grey pick, so they are always ones the contrast test has checked.
 *
 * The picker shows `primary` of the result next to "Adjusted so text stays readable" when it differs from the pick.
 */
fun customAccentColors(argb: Int, dark: Boolean): StashistaColors {
    val pick = Oklch.fromArgb(argb)
    val palette = surfacePaletteFor(pick)
    val base = palette.colors(dark)
    val lightPrimary = lightPrimary(pick, palette.light)
    val darkPrimary = darkPrimary(pick, palette.dark)
    val h = pick.h
    return if (dark) {
        base.copy(
            primary = darkPrimary,
            onPrimary = Oklch(0.22, 0.05, h).toColor(),
            container = Oklch(0.36, 0.06, h).toColor(),
            onContainer = Oklch(0.93, 0.04, h).toColor(),
            inversePrimary = lightPrimary,
        )
    } else {
        base.copy(
            primary = lightPrimary,
            onPrimary = Color.White,
            container = Oklch(0.905, 0.032, h).toColor(),
            onContainer = Oklch(0.30, 0.07, h).toColor(),
            inversePrimary = darkPrimary,
        )
    }
}

private const val TEXT = 4.5

private fun lightPrimary(pick: Oklch, s: StashistaColors): Color {
    var l = minOf(pick.l, 0.48)
    while (true) {
        val c = Oklch(l, pick.c, pick.h).toColor()
        val ok = listOf(s.background, s.surface, s.surfaceHigh).all { contrastRatio(c, it) >= TEXT } &&
            contrastRatio(Color.White, c) >= TEXT
        if (ok || l <= 0.0) return c
        l -= 0.01
    }
}

private fun darkPrimary(pick: Oklch, s: StashistaColors): Color {
    var l = maxOf(pick.l, 0.80)
    val onPrimary = Oklch(0.22, 0.05, pick.h).toColor()
    while (true) {
        val c = Oklch(l, minOf(pick.c, 0.13), pick.h).toColor()
        val ok = listOf(s.background, s.surface, s.surfaceHigh).all { contrastRatio(c, it) >= TEXT } &&
            contrastRatio(onPrimary, c) >= TEXT
        if (ok || l >= 1.0) return c
        l += 0.01
    }
}

/** Hues (OKLCH degrees) the B surfaces were built from. Graphite is only for picks without colour. */
private val paletteHues = mapOf(
    Palette.Harbour to 215.0, Palette.Cobalt to 264.0, Palette.Moss to 145.0,
    Palette.Marigold to 78.0, Palette.Brick to 42.0,
)

private fun surfacePaletteFor(pick: Oklch): Palette =
    if (pick.c < 0.02) {
        Palette.Graphite
    } else {
        paletteHues.minBy { (_, hue) -> abs(((pick.h - hue + 540.0) % 360.0) - 180.0) }.key
    }

/** WCAG 2.x contrast ratio of two opaque colours. */
fun contrastRatio(a: Color, b: Color): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

private fun luminance(c: Color): Double =
    0.2126 * linear(c.red) + 0.7152 * linear(c.green) + 0.0722 * linear(c.blue)

private fun linear(v: Float): Double = if (v <= 0.04045f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)

private fun gamma(v: Double): Double = if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1 / 2.4) - 0.055

/** OKLCH (Björn Ottosson, 2020). Lightness 0 to 1, chroma, hue in degrees. */
internal data class Oklch(val l: Double, val c: Double, val h: Double) {

    /** The colour, with chroma reduced until it fits sRGB. */
    fun toColor(): Color {
        var lo = 0.0
        var hi = c
        if (inGamut(rgbOf(c))) return clamp(rgbOf(c))
        repeat(24) {
            val mid = (lo + hi) / 2
            if (inGamut(rgbOf(mid))) lo = mid else hi = mid
        }
        return clamp(rgbOf(lo))
    }

    private fun rgbOf(chroma: Double): DoubleArray {
        val rad = Math.toRadians(h)
        val a = chroma * cos(rad)
        val b = chroma * sin(rad)
        val l1 = (l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val m1 = (l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val s1 = (l - 0.0894841775 * a - 1.2914855480 * b).pow(3)
        return doubleArrayOf(
            4.0767416621 * l1 - 3.3077115913 * m1 + 0.2309699292 * s1,
            -1.2684380046 * l1 + 2.6097574011 * m1 - 0.3413193965 * s1,
            -0.0041960863 * l1 - 0.7034186147 * m1 + 1.7076147010 * s1,
        )
    }

    private fun inGamut(rgb: DoubleArray) = rgb.all { it in -1e-4..1.0001 }

    /** Rounded to 8 bits, so the contrast checked here is the contrast on screen. */
    private fun clamp(rgb: DoubleArray): Color {
        val (r, g, b) = rgb.map { (gamma(it.coerceIn(0.0, 1.0)) * 255).roundToInt().coerceIn(0, 255) }
        return Color(r, g, b)
    }

    companion object {
        fun fromArgb(argb: Int): Oklch {
            val c = Color(argb)
            val r = linear(c.red)
            val g = linear(c.green)
            val b = linear(c.blue)
            val l1 = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m1 = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s1 = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            val l = 0.2104542553 * l1 + 0.7936177850 * m1 - 0.0040720468 * s1
            val a = 1.9779984951 * l1 - 2.4285922050 * m1 + 0.4505937099 * s1
            val bb = 0.0259040371 * l1 + 0.7827717662 * m1 - 0.8086757660 * s1
            val hue = Math.toDegrees(atan2(bb, a)).let { if (it < 0) it + 360 else it }
            return Oklch(l, hypot(a, bb), hue)
        }
    }
}
