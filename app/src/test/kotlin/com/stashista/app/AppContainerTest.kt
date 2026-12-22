package com.stashista.app

import android.app.Application
import android.os.StrictMode
import org.robolectric.RuntimeEnvironment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AppContainerTest {

    @After fun stop() {
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.LAX)
    }

    @Test fun buildsWithoutDiskOrNetworkOnTheMainThreadAndSeedsFolders() {
        // Fails the test at once if building touches the disk or network on this (the main) thread.
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyDeath().build())
        val made = AppContainer(RuntimeEnvironment.getApplication()).also { it.start() }
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.LAX)
        val folders = runBlocking(Dispatchers.Default) {
            withTimeout(10_000) {
                made.services.settings.settings.first { it != null }
                made.services.folders.observeAll().first { it.isNotEmpty() }
            }
        }
        assertTrue(folders.any { it.path == "Websites" })
    }
}
