package com.stashista.feature.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.PlainImport
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakePlainLinks
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** At 360 dp and the biggest text. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h900dp-mdpi")
class LinksPageTest {
    @get:Rule val rule = createComposeRule()

    private val plain = FakePlainLinks().apply { preview = PlainImport.Preview(new = 3, alreadySaved = 1, refused = 2) }

    /** The system file picker: answers at once with a made-up address. */
    private val picker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(code: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                dispatchResult(code, Activity.RESULT_OK, Intent().setData(Uri.parse("content://test/file")))
            }
        }
    }

    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    @Test fun nothingIsWrittenBeforeThePreviewIsAccepted() {
        rule.setContent {
            StashistaTheme(darkTheme = false, textScale = 1.36f) {
                ScaledText {
                    CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                        SettingsScreen(FakeAppServices(plainLinks = plain), FakeAppNavigator())
                    }
                }
            }
        }
        tap("Import or export links")
        tap("Choose a file")
        rule.onNodeWithText("New links: 3").assertExists()
        rule.onNodeWithText("Refused, not web links: 2").assertExists()
        assertEquals(listOf("read content://test/file"), plain.calls)
        tap("Add new links")
        assertEquals(listOf("read content://test/file", "add"), plain.calls)
    }
}
