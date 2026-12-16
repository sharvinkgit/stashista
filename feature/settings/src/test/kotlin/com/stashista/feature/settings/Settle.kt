package com.stashista.feature.settings

import android.os.Looper
import kotlinx.coroutines.delay
import org.robolectric.Shadows.shadowOf

/** ViewModels run on the main looper, which Robolectric pauses. Let it run until [cond] holds (at most about 5 s). */
internal suspend fun settle(cond: () -> Boolean) {
    var tries = 0
    while (!cond() && tries++ < 200) {
        shadowOf(Looper.getMainLooper()).idle()
        delay(25)
    }
}
