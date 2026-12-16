package com.stashista.core.ui

import android.app.Activity
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SecureFlagTest {
    private val window = Robolectric.buildActivity(Activity::class.java).setup().get().window
    private fun secure() = window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE

    @Test fun theFlagIsOnWhileAnyScreenHoldsIt() {
        SecureFlag.acquire(window)
        SecureFlag.acquire(window)
        assertEquals(WindowManager.LayoutParams.FLAG_SECURE, secure())
        SecureFlag.release(window) // the first screen leaves; the second still needs it
        assertEquals(WindowManager.LayoutParams.FLAG_SECURE, secure())
        SecureFlag.release(window)
        assertEquals(0, secure())
    }

    @Test fun anExtraReleaseDoesNothing() {
        SecureFlag.release(window)
        SecureFlag.acquire(window)
        SecureFlag.release(window)
        SecureFlag.release(window)
        assertEquals(0, secure())
    }
}
