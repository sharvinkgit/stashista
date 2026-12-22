package com.stashista.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test

/** Records the code used at start and while scrolling the main tabs. Run: `./gradlew :app:generateBaselineProfile`. */
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = APP_ID) {
        pressHome()
        seed()
        startActivityAndWait()
        skipFirstStart()
        scrollList(rounds = 2)
        listOf("Videos", "Others", "Shopping").forEach {
            openTab(it)
            scrollList(rounds = 2, required = false)
        }
        // The Settings button is in Home's header, which scrolls away; a second tap on the tab goes back to the top.
        repeat(2) { openTab("Home") }
        device.wait(Until.findObject(By.desc("Settings")), 10_000).click()
        scrollList(rounds = 1, required = false)
    }
}
