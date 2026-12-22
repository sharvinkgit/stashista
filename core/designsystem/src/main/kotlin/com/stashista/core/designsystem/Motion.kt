package com.stashista.core.designsystem

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** True when the in-app switch is on or the phone's animator duration scale is 0. Set by `StashistaTheme`. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/**
 * All motion values and transitions (docs/REDESIGN.md section 2.4). Screens call these instead of writing their own,
 * so reduced motion works everywhere: transitions become instant, the filter change becomes a 100 ms fade.
 */
object Motion {
    const val PRESS = 100
    const val MENU_IN = 200
    const val MENU_OUT = 150
    const val PANEL_IN = 250
    const val PANEL_OUT = 200
    const val TAB = 200
    const val FOLDER = 300
    const val FILTER_OUT = 150
    const val FILTER_IN = 350
    const val REDUCED_FADE = 100

    // Theva. Use them with [spec], which makes each instant when motion is reduced.
    const val SHEET_IN = 280
    const val SHARE_CARD_IN = 350
    /** Saved: the item falls, the tree squeezes, then the tick pops. */
    const val DROP = 550
    const val SQUEEZE = 500
    const val SQUEEZE_DELAY = 420
    const val TICK_POP = 300
    const val TICK_DELAY = 780
    /** Yellow ring on a new item, once; a still ring for as long when motion is reduced. */
    const val GLOW = 2400
    const val SWITCH = 150
    const val TOAST_FADE = 200
    const val TOAST_SHORT = 2000
    const val TOAST_WITH_BUTTON = 6000
    /** One turn of the refresh icon while work runs. */
    const val REFRESH_TURN = 800
    val SheetRise = 12.dp

    val Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val MenuRise = 6.dp
    val FolderShift = 30.dp
    val FilterShift = 12.dp

    /** A tween on the standard curve, or a jump to the end when motion is reduced. */
    @Composable
    @ReadOnlyComposable
    fun <T> spec(durationMillis: Int): FiniteAnimationSpec<T> =
        if (LocalReduceMotion.current) snap() else tween(durationMillis, easing = Easing)

    /** Press, switch and select: a short linear colour change, kept with reduced motion because nothing moves. */
    fun <T> press(): FiniteAnimationSpec<T> = tween(PRESS, easing = LinearEasing)

    @Composable
    fun menuEnter(): EnterTransition {
        if (LocalReduceMotion.current) return EnterTransition.None
        val rise = MenuRise.px()
        return fadeIn(tween(MENU_IN, easing = Easing)) + slideInVertically(tween(MENU_IN, easing = Easing)) { rise }
    }

    @Composable
    @ReadOnlyComposable
    fun menuExit(): ExitTransition =
        if (LocalReduceMotion.current) ExitTransition.None else fadeOut(tween(MENU_OUT, easing = Easing))

    /** Price panel and model section: height. */
    @Composable
    @ReadOnlyComposable
    fun panelEnter(): EnterTransition =
        if (LocalReduceMotion.current) EnterTransition.None else expandVertically(tween(PANEL_IN, easing = Easing))

    @Composable
    @ReadOnlyComposable
    fun panelExit(): ExitTransition =
        if (LocalReduceMotion.current) ExitTransition.None else shrinkVertically(tween(PANEL_OUT, easing = Easing))

    /** Changing tab: fade through, the old screen leaves before the new one arrives. */
    @Composable
    @ReadOnlyComposable
    fun tab(): ContentTransform {
        if (LocalReduceMotion.current) return instant()
        val out = TAB * 35 / 100
        return fadeIn(tween(TAB - out, delayMillis = out, easing = Easing)) togetherWith
            fadeOut(tween(out, easing = Easing))
    }

    /** Opening ([forward]) or leaving a folder or profile: shared axis X, mirrored for right-to-left. */
    @Composable
    fun folder(forward: Boolean): ContentTransform {
        if (LocalReduceMotion.current) return instant()
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val shift = FolderShift.px() * (if (forward != rtl) 1 else -1)
        val spec = tween<Float>(FOLDER, easing = Easing)
        val move = tween<IntOffset>(FOLDER, easing = Easing)
        return (fadeIn(spec) + slideInHorizontally(move) { shift }) togetherWith
            (fadeOut(spec) + slideOutHorizontally(move) { -shift })
    }

    /** Filtering by list or subfolder: 150 ms out, 350 ms in with a 12 dp slide; a 100 ms fade when reduced. */
    @Composable
    fun filter(): ContentTransform {
        if (LocalReduceMotion.current) {
            return fadeIn(tween(REDUCED_FADE)) togetherWith fadeOut(tween(REDUCED_FADE))
        }
        val shift = FilterShift.px()
        return (
            fadeIn(tween(FILTER_IN, delayMillis = FILTER_OUT, easing = Easing)) +
                slideInVertically(tween(FILTER_IN, delayMillis = FILTER_OUT, easing = Easing)) { shift }
            ) togetherWith fadeOut(tween(FILTER_OUT, easing = Easing))
    }

    private fun instant() = EnterTransition.None togetherWith ExitTransition.None

    @Composable
    @ReadOnlyComposable
    private fun Dp.px(): Int = with(LocalDensity.current) { roundToPx() }
}
