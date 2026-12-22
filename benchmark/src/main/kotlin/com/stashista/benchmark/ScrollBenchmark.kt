package com.stashista.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test

/** Frame times while scrolling 5,000 links on Home, Products and Folders (P2-18). */
class ScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test fun scrollHome() = scroll(tab = null)

    @Test fun scrollProducts() = scroll(tab = "Shopping")

    /** The folder tree, all folders open. */
    @Test fun scrollFolders() = scroll(tab = null) { openFolders(); device.wait(Until.hasObject(By.text("Expand all")), 15_000); device.findObject(By.text("Expand all")).click(); device.waitForIdle() }

    /** The page of one folder: 2,000 links in a grid. */
    @Test fun scrollFolderPage() = scroll(tab = null) { openFolders(); device.wait(Until.hasObject(By.text("Shopping")), 15_000); device.findObject(By.text("Shopping")).click(); device.waitForIdle() }

    /** Folders is a row on the Profile page. */
    private fun MacrobenchmarkScope.openFolders() {
        device.findObject(By.desc("Your profile")).click()
        openTab("Folders")
    }

    private fun scroll(tab: String?, prepare: MacrobenchmarkScope.() -> Unit = {}) = rule.measureRepeated(
        packageName = APP_ID,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.DEFAULT,
        startupMode = StartupMode.WARM,
        iterations = 8,
        setupBlock = {
            pressHome()
            seed()
            startActivityAndWait()
            skipFirstStart()
            tab?.let { openTab(it) }
            prepare()
        },
    ) {
        scrollList()
    }
}
