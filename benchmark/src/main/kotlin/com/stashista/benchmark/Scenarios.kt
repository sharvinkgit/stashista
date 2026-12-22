package com.stashista.benchmark

import android.graphics.Rect
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until

const val APP_ID = "com.stashista.app"

/** Fills the library with 5,000 made-up links. Safe to repeat: known links are skipped. Only the speed-test builds have the receiver. */
fun MacrobenchmarkScope.seed() {
    device.executeShellCommand("am broadcast -n $APP_ID/.BenchmarkSeedReceiver")
}

/** A new install asks who you are first; the runs want the tabs. */
fun MacrobenchmarkScope.skipFirstStart() {
    device.wait(Until.findObject(By.text("Later")), 3_000)?.let {
        it.click()
        device.waitForIdle()
    }
}

fun MacrobenchmarkScope.openTab(label: String) {
    device.wait(Until.hasObject(By.text(label)), 10_000)
    device.findObject(By.text(label)).click()
    device.waitForIdle()
}

/** Scrolls the biggest scrolling list on screen down and back up. A speed test needs a list; the profile run may skip a short screen. */
fun MacrobenchmarkScope.scrollList(rounds: Int = 2, required: Boolean = true) {
    device.wait(Until.hasObject(By.scrollable(true)), if (required) 15_000 else 3_000)
    // Looked up before every fling: the screen redraws its list, and a kept object goes stale.
    fun fling(direction: Direction): Boolean {
        val list = device.findObjects(By.scrollable(true)).maxByOrNull { it.visibleBounds.area() } ?: return false
        list.setGestureMargin(device.displayWidth / 5)
        list.fling(direction)
        device.waitForIdle()
        return true
    }
    for (direction in List(rounds) { Direction.DOWN } + List(rounds) { Direction.UP }) {
        if (!fling(direction)) {
            if (required) error("no scrolling list on screen") else return
        }
    }
}

private fun Rect.area() = width().toLong() * height()
