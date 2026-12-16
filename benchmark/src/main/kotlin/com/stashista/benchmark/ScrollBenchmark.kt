package com.stashista.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test

/** Frame times while scrolling 5,000 links on Home, Products and Folders (P2-18). */
class ScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test fun scrollHome() = scroll(tab = null)

    @Test fun scrollProducts() = scroll(tab = "Products")

    @Test fun scrollFolders() = scroll(tab = "Folders")

    private fun scroll(tab: String?) = rule.measureRepeated(
        packageName = APP_ID,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.DEFAULT,
        startupMode = StartupMode.WARM,
        iterations = 10,
        setupBlock = {
            pressHome()
            seed()
            startActivityAndWait()
            tab?.let { openTab(it) }
        },
    ) {
        scrollList()
    }
}
