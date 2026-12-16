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

fun MacrobenchmarkScope.openTab(label: String) {
    device.wait(Until.hasObject(By.text(label)), 10_000)
    device.findObject(By.text(label)).click()
    device.waitForIdle()
}

/** Scrolls the biggest scrolling list on screen down and back up. */
fun MacrobenchmarkScope.scrollList(rounds: Int = 2) {
    device.wait(Until.hasObject(By.scrollable(true)), 15_000)
    val list = device.findObjects(By.scrollable(true)).maxByOrNull { it.visibleBounds.area() } ?: error("no scrolling list on screen")
    list.setGestureMargin(device.displayWidth / 5)
    repeat(rounds) {
        list.fling(Direction.DOWN)
        device.waitForIdle()
    }
    repeat(rounds) {
        list.fling(Direction.UP)
        device.waitForIdle()
    }
}

private fun Rect.area() = width().toLong() * height()
