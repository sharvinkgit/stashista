package com.stashista.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.PackageInfoFlags
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.os.StrictMode
import android.view.WindowManager
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.work.Configuration
import androidx.work.WorkManager
import com.stashista.core.model.AppSettings
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.MainTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowActivity
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** SECURITY_PLAN 6.2 with the real activities and the real parts: every way in, app lock on, a secret in the library. */
@RunWith(RobolectricTestRunner::class)
@Config(application = StashistaApplication::class, qualifiers = "w400dp-h900dp")
class AppLockCoversEveryActivityTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication() as StashistaApplication
    private val keyguard get() = shadowOf(app.getSystemService(KeyguardManager::class.java))

    /** Every activity of ours with each way in, and the words it shows while locked. A new activity must be locked and added here. */
    private val ways = mapOf(
        MainActivity::class.java.name to listOf(
            Intent(Intent.ACTION_MAIN) to LOCKED,
            Intent(Intent.ACTION_VIEW, Uri.parse(SAVED)) to LOCKED,
            Intent(Intent.ACTION_VIEW, Uri.parse("https://sharvinkgit.github.io/l#1abcz")) to LOCKED,
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://com.chat.files/7"), "application/octet-stream") to LOCKED,
        ),
        ShareCardActivity::class.java.name to listOf(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, SAVED) to "Saved to Link Nest",
        ),
    )

    @Before fun lockedLibrary() {
        val rules = StrictMode.allowThreadDiskWrites() // the test itself sets things up on the main thread
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build())
        StrictMode.setThreadPolicy(rules)
        keyguard.setIsDeviceSecure(true)
        settings { it.copy(appLock = true, username = "asha", reduceMotion = true, startTab = MainTab.OTHERS) }
        runBlocking(Dispatchers.Default) {
            app.container.services.links.save(
                LinkItem(url = SAVED, canonicalKey = SAVED, title = SECRET, domain = "example.org", category = LinkCategory.WEBSITE, folderPath = "Websites", createdAt = 1, updatedAt = 1),
            )
        }
    }

    /** Robolectric keeps the main thread for the next test, and with it the debug rules that forbid the disk. */
    @After fun noRules() = StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.LAX)

    private fun settings(change: (AppSettings) -> AppSettings) = runBlocking(Dispatchers.Default) {
        withTimeout(10_000) {
            app.container.services.settings.settings.first { it != null }
            app.container.services.settings.update(change)
        }
    }

    private fun await(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun hidden(text: String) = rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty()

    @Test fun everyWayIntoEveryActivityShowsNothingOfTheLibrary() {
        val ours = app.packageManager.getPackageInfo(app.packageName, PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong()))
            .activities!!.map { it.name } - "androidx.activity.ComponentActivity" // the test host of debug builds
        assertEquals("lock the new activity, then add it to `ways`", ways.keys, ours.toSet())
        ways.forEach { (name, intents) ->
            intents.forEach { (intent, words) ->
                open(name, intent) {
                    await(words)
                    listOf(SECRET, "Search", "already", "Already").forEach { assertTrue("$name shows $it", hidden(it)) }
                }
            }
        }
    }

    @Test fun onlyThePassedCheckOpensAndAMinuteAwayLocksAgain() {
        ActivityScenario.launch(MainActivity::class.java).use { main ->
            fun asked(): Int? {
                var code: Int? = null
                main.onActivity { code = shadowOf(it).nextStartedActivityForResult?.requestCode }
                return code
            }
            fun answer(code: Int, result: Int) = main.onActivity { it.activityResultRegistry.dispatchResult(code, result, null) }
            await(LOCKED)
            val first = checkNotNull(asked()) { "the phone's check did not open by itself" }
            main.recreate() // turned while the check is on top
            await(LOCKED)
            assertNull("asked twice", asked())
            answer(first, Activity.RESULT_CANCELED)
            assertTrue(hidden(PAGE))
            rule.onNodeWithText("Unlock").performClick()
            answer(checkNotNull(asked()), Activity.RESULT_OK)
            await(PAGE)
            main.recreate()
            await(PAGE)
            main.moveToState(Lifecycle.State.CREATED)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(AppLock.STAYS_OPEN_MS))
            main.moveToState(Lifecycle.State.RESUMED)
            await(LOCKED)
            assertTrue(hidden(PAGE))
        }
    }

    @Test fun whenThePhoneHasNoLockAnyMoreTheAppOpensAndSaysSo() {
        keyguard.setIsDeviceSecure(false)
        ActivityScenario.launch(MainActivity::class.java).use {
            await("App lock is off")
            await(PAGE)
            runBlocking(Dispatchers.Default) { withTimeout(10_000) { app.container.services.settings.settings.first { it?.appLock == false } } }
        }
    }

    @Test @Config(shadows = [RecentsShadow::class])
    fun everyActivityHidesItsPictureInRecents() {
        settings { it.copy(appLock = false, hideInRecents = true) }
        everyActivity { assertEquals("${it.javaClass}", false, Shadow.extract<RecentsShadow>(it).picture) }
    }

    @Test fun beforeAndroid13EveryActivityIsASecureWindow() {
        val real = Build.VERSION.SDK_INT
        settings { it.copy(appLock = false, hideInRecents = true) }
        noRules() // a real older phone reads its language file before the rules start; here it is read late
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 32)
        try {
            everyActivity { assertTrue("${it.javaClass}", it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) }
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", real)
        }
    }

    private fun everyActivity(check: (Activity) -> Unit) = ways.forEach { (name, intents) ->
        open(name, intents.first().first) {
            rule.waitForIdle()
            check(it)
        }
    }

    /** Not ActivityScenario: it finds the activity by its intent, which [MainActivity] forgets after use. */
    @Suppress("UNCHECKED_CAST")
    private fun open(name: String, intent: Intent, check: (Activity) -> Unit) {
        val type = Class.forName(name) as Class<Activity>
        Robolectric.buildActivity(type, intent.setComponent(ComponentName(app.packageName, name))).use { check(it.setup().get()) }
    }

    private companion object {
        const val SAVED = "https://example.org/secret"
        const val SECRET = "My secret title"
        const val PAGE = "Search maps"
        const val LOCKED = "Link Nest is locked"
    }
}

/** Remembers what the app told Android about the picture in recent apps. */
@Implements(Activity::class)
class RecentsShadow : ShadowActivity() {
    var picture: Boolean? = null

    @Implementation
    fun setRecentsScreenshotEnabled(enabled: Boolean) {
        picture = enabled
    }
}
