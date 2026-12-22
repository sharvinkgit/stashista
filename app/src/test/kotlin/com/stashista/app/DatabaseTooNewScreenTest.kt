package com.stashista.app

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.stashista.core.data.StashistaDatabase
import com.stashista.core.designsystem.StashistaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Data from a newer version: the person is told to update; nothing crashes and nothing is touched. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class DatabaseTooNewScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication()

    private fun write(version: Int) {
        val file = app.getDatabasePath(StashistaDatabase.FILE_NAME).apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use {
            it.execSQL("CREATE TABLE precious(x TEXT)")
            it.execSQL("INSERT INTO precious VALUES('keep me')")
            it.version = version
        }
    }

    @Test fun onlyANewerFileCounts() {
        assertFalse(madeByNewerVersion(app)) // none yet
        write(StashistaDatabase.VERSION)
        assertFalse(madeByNewerVersion(app))
    }

    @Test fun aNewerFileIsSeenAndKept() {
        write(StashistaDatabase.VERSION + 1)
        assertTrue(madeByNewerVersion(app))
        SQLiteDatabase.openDatabase(app.getDatabasePath(StashistaDatabase.FILE_NAME).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals(StashistaDatabase.VERSION + 1, db.version)
            db.rawQuery("SELECT x FROM precious", null).use { assertTrue(it.moveToFirst() && it.getString(0) == "keep me") }
        }
    }

    @Test fun theScreenAsksToUpdate() {
        rule.setContent { StashistaTheme { DatabaseTooNewScreen() } }
        rule.onNodeWithText("Please update Link Nest").assertExists()
        rule.onNodeWithText("Nothing was changed or deleted", substring = true).assertExists()
    }
}
