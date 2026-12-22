package com.stashista.core.ui.share

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Outcome
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.fakeLink
import com.stashista.core.ui.LocalAppServices
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AddToProfileSheetTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()
    private var created = 0
    private var dismissed = 0

    private fun profile(name: String) = runBlocking { (services.profiles.create(name, "", null) as Outcome.Ok).value }
    private fun linkId() = runBlocking { services.links.save(fakeLink("https://a.example/1")).id }

    private fun show(ids: Set<Long>) = rule.setContent {
        CompositionLocalProvider(LocalAppServices provides services) {
            StashistaTheme { AddToProfileSheet(ids, { created++ }, { dismissed++ }) }
        }
    }

    @Test fun tappingAProfileAddsTheLinksAndSaysSo() {
        val id = linkId()
        val cooking = profile("Cooking")
        profile("Travel")
        show(setOf(id))
        rule.onNodeWithText("Cooking").assertHeightIsAtLeast(48.dp).performClick()
        rule.onNodeWithText("Added to Cooking").assertExists()
        assertEquals(listOf(id), runBlocking { services.profiles.linkIds(cooking) })
        assertEquals(1, runBlocking { services.profiles.observeMine().first().first { it.id == cooking }.linkCount })
        rule.onNodeWithText("Done").performClick()
        assertEquals(1, dismissed)
    }

    @Test fun createProfileShowsWhileThereAreFewerThanThree() {
        profile("A"); profile("B")
        show(setOf(1))
        rule.onNodeWithText("New collection").performClick()
        assertEquals(1, created)
        assertEquals(1, dismissed)
    }

    @Test fun noCreateProfileAtThree() {
        profile("A"); profile("B"); profile("C")
        show(setOf(1))
        rule.onNodeWithText("C").assertExists()
        rule.onNodeWithText("New collection").assertDoesNotExist()
    }

    @Test fun withoutProfilesItSaysSoAndOffersCreate() {
        show(setOf(1))
        rule.onNodeWithText("You have no collection yet.").assertExists()
        rule.onNodeWithText("New collection").assertExists()
    }
}
