package com.stashista.feature.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.BackupError
import com.stashista.core.model.BackupResult
import com.stashista.core.model.BackupService
import com.stashista.core.model.DataCounts
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeBackupService
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** At 360 dp and the biggest text. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h900dp-mdpi")
class BackupScreenTest {
    @get:Rule val rule = createComposeRule()

    private val fake = FakeBackupService().apply { counts = DataCounts(links = 3, folders = 1) }
    private val backup = object : BackupService by fake {
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        var wrong = true

        override suspend fun export(target: String, password: CharArray): BackupResult<DataCounts> {
            calls += "export $target ${String(password)}"
            gate.await()
            password.fill(' ')
            return fake.export(target, password)
        }

        override suspend fun preview(token: String, password: CharArray): BackupResult<DataCounts> =
            if (wrong.also { wrong = false }) BackupResult.Failed(BackupError.WRONG_PASSWORD) else fake.preview(token, password)

        override suspend fun import(token: String) = fake.import(token).also { calls += "import $token" }
        override suspend fun discard(token: String) { calls += "discard $token" }
    }

    /** The system file picker: answers at once with a made-up address. */
    private val picker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(code: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                dispatchResult(code, Activity.RESULT_OK, Intent().setData(Uri.parse("content://test/copy")))
            }
        }
    }

    private fun show() = rule.setContent {
        StashistaTheme(darkTheme = false, textScale = 1.36f) {
            ScaledText {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                    SettingsScreen(FakeAppServices(backup = backup), FakeAppNavigator())
                }
            }
        }
    }

    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()
    private fun type(field: String, text: String) = rule.onNode(hasSetTextAction() and hasText(field)).performScrollTo().performTextInput(text)
    private fun see(text: String) = rule.waitUntil(5_000) {
        rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun aCopyNeedsAGoodPasswordTwiceAndStartsOnce() {
        show()
        tap("Keep a copy")
        see("Last copy: None made yet")
        see("only on this same phone")
        type("Password", "short")
        rule.onNodeWithText("Choose where to keep it").assertIsNotEnabled()
        type("Password", " but now long")
        type("Type the password again", "short but now")
        rule.onNodeWithText("Choose where to keep it").assertIsNotEnabled()
        type("Type the password again", " long")

        // The password is never readable on the screen or by TalkBack.
        rule.onAllNodes(SemanticsMatcher("shows the password") { node ->
            node.config.getOrNull(SemanticsProperties.EditableText)?.text?.contains("short") == true
        }).fetchSemanticsNodes().also { assertEquals(0, it.size) }
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/keep_copy_large.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(
                    changeThreshold = 0.001f,
                    imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
                ),
            ),
        )

        tap("Choose where to keep it")
        see("Saving your copy")
        rule.onNodeWithContentDescription("Back").performClick() // ignored while it works
        see("Saving your copy")
        backup.gate.complete(Unit)
        see("Copy saved")
        see("3 links")
        assertEquals(listOf("export content://test/copy short but now long"), backup.calls)
    }

    @Test fun bringingBackRetriesAWrongPasswordThenAdds() {
        show()
        tap("Bring back a copy")
        tap("Choose the file")
        see("Open the copy")
        type("Password", "a guess")
        tap("Open the copy")
        see("Wrong password")
        type("Password", "the right one")
        tap("Open the copy")
        see("This will be added")
        tap("Add to this phone")
        see("Added to this phone")
        tap("Done")
        assertEquals("import backup-token", backup.calls.first())
    }

    @Test fun leavingForgetsTheCheckedFile() {
        show()
        tap("Bring back a copy")
        tap("Choose the file")
        see("Open the copy")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitUntil(5_000) { backup.calls == listOf("discard backup-token") }
    }

    @Test fun searchFindsRowsAndTheLockRowsAreHidden() {
        show()
        rule.onNodeWithText("App lock").assertDoesNotExist()
        rule.onNodeWithContentDescription("Search settings").performClick()
        rule.onNode(hasSetTextAction()).performTextInput("password")
        see("Bring back a copy")
        rule.onNodeWithText("Keep a copy").assertExists()
        rule.onNodeWithText("Dark mode").assertDoesNotExist()
    }
}
