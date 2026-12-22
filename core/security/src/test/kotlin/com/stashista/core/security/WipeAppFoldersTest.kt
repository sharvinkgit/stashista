package com.stashista.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class WipeAppFoldersTest {
    @Test
    fun everyFileGoesExceptTheMarker() {
        val app = RuntimeEnvironment.getApplication()
        val marker = File(app.noBackupFilesDir, "shred.pending")
        val folders = listOf(app.filesDir, app.cacheDir, app.noBackupFilesDir, app.getDatabasePath("x.db").parentFile!!, app.getDir("webview", 0), app.externalCacheDir!!)
        for (folder in folders) File(folder, "deep/er").apply { mkdirs() }.resolve("file").writeText("x")
        marker.writeText("LINKS")
        assertTrue(wipeAppFolders(app, marker))
        assertEquals(listOf(marker), (listOf(app.dataDir, app.externalCacheDir!!)).flatMap { it.walk() }.filter { it.isFile })
    }
}
