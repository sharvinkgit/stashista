package com.stashista.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

/**
 * WCAG AA for every Regular palette in light and dark, and for custom accents. The ratio is computed here, not taken
 * from the code under test. Limits: 4.5:1 for all text, 3:1 for control edges (DESIGN.md section 2).
 */
class ContrastTest {

    @Test
    fun everyRegularPaletteMeetsAa() {
        val failures = mutableListOf<String>()
        println("Palette  Mode   lowest pair")
        for (palette in Palette.entries) {
            for (dark in listOf(false, true)) {
                val results = pairs(palette.colors(dark))
                failures += results.filter { it.ratio < it.needs }.map { "${palette.name} ${mode(dark)}: $it" }
                println("${palette.name.padEnd(8)} ${mode(dark).padEnd(6)} ${results.minBy { it.ratio / it.needs }}")
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** The code holds the values that DESIGN.md section 2 was calculated from. */
    @Test
    fun valuesMatchTheDesignTable() {
        val harbour = Palette.Harbour.colors(dark = false)
        assertEquals(14.6, ratio(harbour.text, harbour.background), 0.05)
        assertEquals(7.1, ratio(harbour.text2, harbour.background), 0.05)
        assertEquals(6.1, ratio(harbour.primary, harbour.background), 0.05)
        assertEquals(3.9, ratio(harbour.outline, harbour.background), 0.05)
        val marigold = Palette.Marigold.colors(dark = false)
        assertEquals(5.17, ratio(marigold.primary, marigold.surfaceHigh), 0.005)
        val graphite = Palette.Graphite.colors(dark = true)
        assertEquals(12.0, ratio(graphite.onPrimary, graphite.primary), 0.05)
    }

    @Test
    fun customAccentMeetsAaForAnyPick() {
        val picks = buildList {
            for (h in 0 until 360 step 5) {
                for (c in listOf(0.0, 0.015, 0.05, 0.1, 0.18, 0.3)) {
                    for (l in listOf(0.15, 0.45, 0.7, 0.95)) add(Oklch(l, c, h.toDouble()).toColor().toArgb())
                }
            }
            addAll(listOf(0xFFFFFF00, 0xFF00FFFF, 0xFFFF00FF, 0xFFFFFFFF, 0xFF000000, 0xFF00FF00).map { it.toInt() })
        }
        val failures = mutableListOf<String>()
        var lowest = Pair(Double.MAX_VALUE, "")
        for (pick in picks) {
            for (dark in listOf(false, true)) {
                val pickHex = "#%06X".format(pick and 0xFFFFFF)
                for (r in pairs(customAccentColors(pick, dark))) {
                    if (r.ratio < r.needs) failures += "$pickHex ${mode(dark)}: $r"
                    if (r.ratio / r.needs < lowest.first) lowest = r.ratio / r.needs to "$pickHex ${mode(dark)}: $r"
                }
            }
        }
        println("Custom accent: ${picks.size} picks, lowest pair ${lowest.second}")
        assertTrue(failures.take(20).joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun customAccentKeepsTheHue() {
        for (h in 0 until 360 step 15) {
            val pick = Oklch(0.6, 0.12, h.toDouble()).toColor().toArgb()
            for (dark in listOf(false, true)) {
                val primary = Oklch.fromArgb(customAccentColors(pick, dark).primary.toArgb())
                val turn = abs(((primary.h - h + 540) % 360) - 180)
                assertTrue("hue $h ${mode(dark)} moved $turn degrees", turn < 8)
            }
        }
    }

    @Test
    fun customAccentLeavesAReadablePickAlone() {
        val pick = 0xFF026071.toInt() // Harbour's own light primary already passes.
        val primary = customAccentColors(pick, dark = false).primary.toArgb()
        val channels = listOf(16, 8, 0).map { abs((primary shr it and 0xFF) - (pick shr it and 0xFF)) }
        assertTrue("changed to #%06X".format(primary and 0xFFFFFF), channels.all { it <= 1 })
    }

    @Test
    fun nearlyGreyPickUsesGraphiteSurfaces() {
        val grey = customAccentColors(0xFF777777.toInt(), dark = false)
        assertEquals(Palette.Graphite.colors(dark = false).background, grey.background)
        val teal = customAccentColors(0xFF008899.toInt(), dark = true)
        assertEquals(Palette.Harbour.colors(dark = true).background, teal.background)
    }

    private data class Result(val pair: String, val ratio: Double, val needs: Double) {
        override fun toString() = "$pair %.2f (needs %.1f)".format(ratio, needs)
    }

    private fun pairs(c: StashistaColors): List<Result> {
        fun text(name: String, fg: Color, bg: Color) = Result(name, ratio(fg, bg), 4.5)
        fun edge(name: String, fg: Color, bg: Color) = Result(name, ratio(fg, bg), 3.0)
        return listOf(
            text("text on bg", c.text, c.background),
            text("text on surface", c.text, c.surface),
            text("text on high", c.text, c.surfaceHigh),
            text("text on container", c.text, c.container),
            text("text2 on bg", c.text2, c.background),
            text("text2 on surface", c.text2, c.surface),
            text("text2 on high", c.text2, c.surfaceHigh),
            text("primary on bg", c.primary, c.background),
            text("primary on surface", c.primary, c.surface),
            text("primary on high", c.primary, c.surfaceHigh),
            text("onPrimary on primary", c.onPrimary, c.primary),
            text("onContainer on container", c.onContainer, c.container),
            text("ok on bg", c.ok, c.background),
            text("ok on surface", c.ok, c.surface),
            text("ok on high", c.ok, c.surfaceHigh),
            text("error on bg", c.error, c.background),
            text("error on surface", c.error, c.surface),
            text("error on high", c.error, c.surfaceHigh),
            text("onError on error", c.onError, c.error),
            text("onErrorContainer on errorContainer", c.onErrorContainer, c.errorContainer),
            text("bg on text (snackbar)", c.background, c.text),
            text("inversePrimary on text (snackbar action)", c.inversePrimary, c.text),
            edge("outline on bg", c.outline, c.background),
            edge("outline on surface", c.outline, c.surface),
            edge("primary on container", c.primary, c.container),
        )
    }

    private fun mode(dark: Boolean) = if (dark) "dark" else "light"

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a.toArgb())
        val lb = luminance(b.toArgb())
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun luminance(argb: Int): Double {
        fun channel(shift: Int): Double {
            val v = (argb shr shift and 0xFF) / 255.0
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
