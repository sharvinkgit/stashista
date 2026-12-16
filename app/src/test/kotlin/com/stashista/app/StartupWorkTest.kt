package com.stashista.app

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** PARITY C10, D01, G17, I04: what runs at once, what waits, and that one failure stops nothing. */
@OptIn(ExperimentalCoroutinesApi::class)
class StartupWorkTest {
    private val log = mutableListOf<String>()

    private fun work(scope: kotlinx.coroutines.CoroutineScope, failing: String? = null) = StartupWork(
        scope,
        seedFolders = { log += "seed"; if (failing == "seed") error("x") },
        sweepEmptyFolders = { log += "sweep"; if (failing == "sweep") error("x") },
        resumeQueue = { log += "queue" },
        resolveMissingCreators = { log += "creators"; if (failing == "creators") error("x") },
        refreshCreators = { log += "profiles" },
        refreshShopRanges = { log += "shops" },
    )

    @Test fun databaseStepsRunAtOnceInOrderAndNetworkStepsWait() = runTest {
        work(backgroundScope).run()
        runCurrent()
        assertEquals(listOf("seed", "sweep", "queue"), log)
        advanceTimeBy(StartupWork.CREATOR_DELAY_MS - 1)
        assertEquals(listOf("seed", "sweep", "queue"), log)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("seed", "sweep", "queue", "creators", "profiles"), log)
        advanceTimeBy(StartupWork.SHOP_DELAY_MS - StartupWork.CREATOR_DELAY_MS)
        runCurrent()
        assertEquals("shops", log.last())
    }

    @Test fun aFailingStepDoesNotStopTheOthers() = runTest {
        work(backgroundScope, failing = "seed").run()
        runCurrent()
        assertEquals(listOf("seed", "sweep", "queue"), log)
        work(backgroundScope, failing = "creators").run()
        advanceTimeBy(StartupWork.CREATOR_DELAY_MS)
        runCurrent()
        assertEquals(true, "profiles" in log)
    }
}
