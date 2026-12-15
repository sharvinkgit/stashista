package com.stashista.core.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.stashista.core.designsystem.StashistaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LinkImageTest {
    @get:Rule val rule = createComposeRule()

    @Test fun firstLetterComesFromTheSiteName() {
        assertEquals("I", firstLetter("www.instagram.com"))
        assertEquals("A", firstLetter("amazon.co.in"))
        assertEquals("?", firstLetter(""))
    }

    @Test fun noPictureShowsTheLetter() {
        rule.setContent { StashistaTheme { LinkImage(null, "instagram.com") } }
        rule.onNodeWithText("I").assertIsDisplayed()
    }

    @Test fun withoutALoaderNothingIsFetchedAndTheLetterStays() {
        rule.setContent { StashistaTheme { LinkImage("https://example.com/a.jpg", "example.com") } }
        rule.onNodeWithText("E").assertIsDisplayed()
    }

    @Test fun aFailedLoadKeepsTheLetter() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loader = ImageLoader.Builder(context).build() // no fetcher for this scheme: the request fails
        rule.setContent { StashistaTheme { LinkImage("unsupported://x/a.jpg", "example.com", imageLoader = loader) } }
        rule.waitForIdle()
        rule.onNodeWithText("E").assertIsDisplayed()
    }
}
