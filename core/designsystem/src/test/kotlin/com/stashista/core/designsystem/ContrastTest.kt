package com.stashista.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * WCAG AA for Theva in light and dark. The ratio is computed here, not taken
 * from the code under test. Limits: 4.5:1 for all text, 3:1 for control edges (DESIGN.md section 2).
 */
class ContrastTest {

    @Test
    fun thevaMeetsAa() {
        val failures = mutableListOf<String>()
        for (c in listOf(ThevaLight, ThevaDark)) {
            fun need(limit: Double, name: String, fg: Color, bg: Color) {
                val r = ratio(fg, bg)
                if (r < limit) failures += "${mode(c.isDark)}: $name %.2f (needs $limit)".format(r)
            }
            for ((name, bg) in listOf("background" to c.background, "surface" to c.surface, "pressed" to c.pressed)) {
                need(4.5, "text on $name", c.text, bg)
                need(4.5, "text2 on $name", c.text2, bg)
                need(4.5, "textSoft on $name", c.textSoft, bg)
                need(4.5, "primary on $name", c.primary, bg)
                need(4.5, "ok on $name", c.ok, bg)
                need(4.5, "error on $name", c.error, bg)
            }
            need(4.5, "text on surfaceHigh", c.text, c.surfaceHigh)
            need(4.5, "text2 on surfaceHigh", c.text2, c.surfaceHigh)
            need(4.5, "onPrimary", c.onPrimary, c.primary)
            need(4.5, "onAction", c.onAction, c.action)
            need(4.5, "onContainer", c.onContainer, c.container)
            need(4.5, "textSoft on container", c.textSoft, c.container)
            need(4.5, "text2 on track", c.text2, c.track)
            need(4.5, "text on trackSelected", c.text, c.trackSelected)
            need(4.5, "onError", c.onError, c.error)
            need(4.5, "onErrorContainer", c.onErrorContainer, c.errorContainer)
            need(4.5, "toast", c.background, c.text)
            need(4.5, "toast button", c.inversePrimary, c.text)
            need(3.0, "outline on background", c.outline, c.background)
            need(3.0, "outline on surface", c.outline, c.surface)
            need(3.0, "chosen chip line", c.primary, c.container)
            need(3.0, "tick", Color.White, c.okFill)
        }
        // Over a white picture, the hardest case for both.
        assertTrue(ratio(ThevaFixed.onBadge, ThevaFixed.badge.compositeOver(Color.White)) >= 4.5)
        assertTrue(ratio(ThevaFixed.onDots, ThevaFixed.dots.compositeOver(Color.Black)) >= 4.5)
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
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
