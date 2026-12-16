package com.stashista.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import java.util.WeakHashMap

/**
 * `FLAG_SECURE` with a counter per window, so two screens that both ask for it cannot clear each other's flag
 * (SECURITY_PLAN section 6). The flag goes on with the first holder and off with the last. Main thread only.
 */
object SecureFlag {
    private val holders = WeakHashMap<Window, Int>()

    fun acquire(window: Window) {
        val n = (holders[window] ?: 0) + 1
        holders[window] = n
        if (n == 1) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun release(window: Window) {
        val n = (holders[window] ?: return) - 1
        if (n > 0) {
            holders[window] = n
        } else {
            holders.remove(window)
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

/** Blocks screenshots and the recents preview while this is in the composition. */
@Composable
fun SecureWindow() {
    val window = LocalContext.current.findActivity()?.window
    DisposableEffect(window) {
        window?.let(SecureFlag::acquire)
        onDispose { window?.let(SecureFlag::release) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
