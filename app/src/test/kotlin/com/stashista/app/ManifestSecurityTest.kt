package com.stashista.app

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.PackageInfoFlags
import android.content.pm.PackageManager.ResolveInfoFlags
import android.net.Uri
import com.stashista.core.model.ShareConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/** SECURITY_PLAN 6.3 and 7, read from the merged manifest, so library additions are seen too. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ManifestSecurityTest {
    private val context = RuntimeEnvironment.getApplication()
    private val info = context.packageManager.getPackageInfo(
        context.packageName,
        PackageInfoFlags.of(
            (PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or
                PackageManager.GET_PROVIDERS or PackageManager.GET_PERMISSIONS).toLong(),
        ),
    )

    /** Names of exported components of every kind. */
    private val exported: Set<String> = buildList {
        info.activities.orEmpty().filter { it.exported }.forEach { add(it.name) }
        info.services.orEmpty().filter { it.exported }.forEach { add(it.name) }
        info.receivers.orEmpty().filter { it.exported }.forEach { add(it.name) }
        info.providers.orEmpty().filter { it.exported }.forEach { add(it.name) }
    }.toSet()

    @Test fun onlyMainActivityAndTheShareCardAreExported() {
        // Test host of the Compose tests; it comes from `debugImplementation` and is not in the release manifest.
        val debugOnly = setOf("androidx.activity.ComponentActivity")
        // Libraries' own exported parts, each protected by a permission that only the system or adb holds.
        val libraryParts = setOf(
            "androidx.profileinstaller.ProfileInstallReceiver",
            "androidx.work.impl.background.systemjob.SystemJobService", // BIND_JOB_SERVICE: only the system
            "androidx.work.impl.diagnostics.DiagnosticsReceiver", // DUMP: only adb
        )
        assertEquals(setOf("com.stashista.app.MainActivity", CARD), exported - debugOnly - libraryParts)
    }

    @Test fun libraryReceiversAreProtectedByAPermission() {
        info.receivers.orEmpty().filter { it.exported }.forEach { assertTrue("${it.name} needs a permission", it.permission != null) }
    }

    @Test fun libraryServicesAreProtectedByAPermission() {
        info.services.orEmpty().filter { it.exported }.forEach { assertTrue("${it.name} needs a permission", it.permission != null) }
    }

    @Test fun mainActivityIsTheSingleTaskLauncher() {
        val main = info.activities!!.single { it.name == "com.stashista.app.MainActivity" }
        assertEquals(android.content.pm.ActivityInfo.LAUNCH_SINGLE_TASK, main.launchMode)
        assertTrue(main.taskAffinity.isNullOrEmpty())
    }

    @Test fun theShareCardStaysOutOfRecentsAndInTheTaskOfTheOtherApp() {
        val card = info.activities!!.single { it.name == CARD }
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, card.launchMode)
        assertTrue(card.taskAffinity.isNullOrEmpty())
        assertTrue(card.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        assertEquals(0, card.flags and ActivityInfo.FLAG_ALLOW_TASK_REPARENTING)
    }

    @Test fun sharedTextOpensOnlyTheCardAndTheCardTakesNothingElse() {
        fun opens(intent: Intent) = context.packageManager
            .queryIntentActivities(intent.setPackage(context.packageName), ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            .map { it.activityInfo.name }
        listOf("text/plain", "image/png", "application/pdf").forEach {
            assertEquals(it, listOf(CARD), opens(Intent(Intent.ACTION_SEND).setType(it)))
        }
        listOf("text/html", "application/zip", "video/mp4").forEach {
            assertEquals(it, emptyList<String>(), opens(Intent(Intent.ACTION_SEND).setType(it)))
        }
        val main = listOf("com.stashista.app.MainActivity")
        val file = Uri.parse("content://com.chat.files/7")
        listOf("application/octet-stream", "application/x-stashista").forEach {
            assertEquals(it, main, opens(Intent(Intent.ACTION_SEND).setType(it)))
            assertEquals(it, main, opens(Intent(Intent.ACTION_VIEW).setDataAndType(file, it)))
        }
        assertEquals(emptyList<String>(), opens(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("file:///sdcard/a"), "application/octet-stream")))
        assertEquals(emptyList<String>(), opens(Intent(Intent.ACTION_VIEW).setDataAndType(file, "application/pdf")))
        assertEquals(emptyList<String>(), opens(Intent(Intent.ACTION_SEND_MULTIPLE).setType("text/plain")))
        assertEquals(listOf("com.stashista.app.MainActivity"), opens(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org/")).addCategory(Intent.CATEGORY_BROWSABLE)))
    }

    @Test fun ourOwnLinksAreExactlyTheAddressWeSend() {
        val filters = shadowOf(context.packageManager).getIntentFiltersForActivity(ComponentName(context, MainActivity::class.java))
        val own = filters.single { it.countDataAuthorities() > 0 && it.hasDataScheme("https") }
        assertEquals(1, own.countDataAuthorities())
        assertEquals(ShareConfig.SITE_HOST, own.getDataAuthority(0).host)
        assertTrue(own.hasDataPath("/l"))
        assertFalse(own.hasDataPath("/login"))
        assertEquals("l", filters.single { it.hasDataScheme(ShareConfig.APP_SCHEME) }.getDataAuthority(0).host)
    }

    @Test fun ourFilesAreReadOnlyWithAGrantAndOnlyFromTheTwoFoldersMadeForIt() {
        val ours = info.providers.orEmpty().filter { it.authority in setOf("${context.packageName}.files", "${context.packageName}.kept") }
        assertEquals(2, ours.size)
        ours.forEach {
            assertFalse(it.exported)
            assertTrue(it.grantUriPermissions)
        }
        fun paths(id: Int) = context.resources.getXml(id).use { xml ->
            buildList {
                while (xml.next() != XmlPullParser.END_DOCUMENT) {
                    if (xml.eventType == XmlPullParser.START_TAG && xml.name != "paths") add(xml.name + ":" + xml.getAttributeValue(null, "path"))
                }
            }
        }
        assertEquals(listOf("cache-path:share_out/"), paths(R.xml.share_paths))
        assertEquals(listOf("files-path:saved_files/"), paths(com.stashista.core.data.R.xml.kept_files))
    }

    @Test fun backupIsOffAndOnlyTheAllowedPermissionsAreAsked() {
        assertEquals(0, context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
        // Ours (SECURITY_PLAN 7), then what libraries add: the permission that guards non-exported broadcast receivers.
        val allowed = setOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
            // WorkManager (background save queue): keep the CPU awake for a job, rerun after a reboot, long jobs.
            "android.permission.WAKE_LOCK",
            "android.permission.RECEIVE_BOOT_COMPLETED",
            "android.permission.FOREGROUND_SERVICE",
        )
        val asked = info.requestedPermissions.orEmpty().toSet()
        assertEquals(emptySet<String>(), asked - allowed)
        assertFalse("android.permission.ACCESS_LOCAL_NETWORK" in asked)
    }

    private companion object {
        const val CARD = "com.stashista.app.ShareCardActivity"
    }
}
