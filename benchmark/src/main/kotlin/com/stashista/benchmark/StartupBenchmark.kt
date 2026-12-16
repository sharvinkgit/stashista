package com.stashista.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test

/** Cold start with 5,000 links, without and with the baseline profile (P2-18). Run on a device: `./gradlew :benchmark:connectedBenchmarkAndroidTest`. */
class StartupBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test fun coldStartWithoutProfile() = start(CompilationMode.None())

    @Test fun coldStartWithProfile() = start(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun start(mode: CompilationMode) = rule.measureRepeated(
        packageName = APP_ID,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = mode,
        startupMode = StartupMode.COLD,
        iterations = 15,
        setupBlock = { pressHome(); seed() },
    ) {
        startActivityAndWait()
    }
}
