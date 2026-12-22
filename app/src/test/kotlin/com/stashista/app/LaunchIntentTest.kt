package com.stashista.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.StrictMode
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** PARITY A03 and A17: the parts that only the real app classes can show. */
@RunWith(RobolectricTestRunner::class)
@Config(application = StashistaApplication::class)
class LaunchIntentTest {
    private val app get() = RuntimeEnvironment.getApplication() as StashistaApplication

    @Before fun workManager() {
        val rules = StrictMode.allowThreadDiskWrites() // the test itself sets things up on the main thread
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build())
        StrictMode.setThreadPolicy(rules)
    }

    /** Robolectric keeps the main thread for the next test, and with it the debug rules that forbid the disk. */
    @After fun noRules() = StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.LAX)

    @Test fun aRestoredActivityDoesNotSaveItsLaunchLinkAgain_a03() {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse("https://nowhere.invalid/once"))
            .setComponent(ComponentName(app as Context, MainActivity::class.java))
        // As after a rotation or a killed process: the same intent arrives with saved state.
        Robolectric.buildActivity(MainActivity::class.java, view).create(Bundle())
        shadowOf(app.mainLooper).idle()
        val services = app.container.services
        val saved = runBlocking(Dispatchers.Default) {
            delay(500) // a save would have written its row by now
            services.pending.observeAll().first().size + services.links.observeAll().first().size
        }
        assertEquals(0, saved)
    }

    @Test fun theRetryWaitsInWorkManagerForTheNetwork_a17() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        WorkSaveScheduler(app, scope).scheduleRetry(60_000)
        val work: WorkInfo = runBlocking(Dispatchers.Default) {
            withTimeout(10_000) { WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow("save-retry").first { it.isNotEmpty() }.single() }
        }
        assertEquals(WorkInfo.State.ENQUEUED to NetworkType.CONNECTED, work.state to work.constraints.requiredNetworkType)
    }
}
