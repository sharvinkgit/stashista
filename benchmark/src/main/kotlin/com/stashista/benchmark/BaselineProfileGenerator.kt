package com.stashista.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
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
        scrollList(rounds = 2)
        listOf("Products", "Websites", "Folders", "Settings").forEach {
            openTab(it)
            if (it != "Settings") scrollList(rounds = 2)
        }
    }
}
