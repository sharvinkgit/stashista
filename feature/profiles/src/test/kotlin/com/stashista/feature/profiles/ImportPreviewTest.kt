package com.stashista.feature.profiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Decoded
import com.stashista.core.model.ImportError
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkPayloadCodec
import com.stashista.core.model.SaveSource
import com.stashista.core.model.SharedLink
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeImportInbox
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakeSavePipeline
import com.stashista.core.ui.LocalAppServices
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** At 360 dp and 136% text, the narrowest case the screens must hold. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h860dp-mdpi", fontScale = 1.36f)
class ImportPreviewTest {
    @get:Rule val rule = createComposeRule()

    private var error = ImportError.DAMAGED
    private val codec = object : LinkPayloadCodec {
        override fun encode(link: SharedLink): String? = null
        override fun decode(payload: String): Decoded<SharedLink> =
            if (payload == "good") Decoded.Ok(shared()) else Decoded.Failed(ImportError.valueOf(payload))
    }
    private val services = FakeAppServices(linkCodec = codec)
    private val inbox = services.imports as FakeImportInbox

    @Test fun everyErrorHasItsMessage() {
        var page by mutableStateOf(ImportError.entries.first().name)
        show { androidx.compose.runtime.key(page) { ImportLinkScreen(services, FakeAppNavigator(), page) } }
        val seen = ImportError.entries.map { e ->
            page = e.name
            rule.waitForIdle()
            rule.onNodeWithText("Cannot open this").assertExists()
            e
        }
        assertEquals(ImportError.entries.size, seen.size)
        rule.onNodeWithText("This link points to an address the app does not open.").assertExists()
    }

    @Test fun aFileThatCannotBeOpenedSaysWhy() {
        inbox.openResult = Decoded.Failed(ImportError.IS_A_BACKUP)
        show { ImportFileScreen(services, FakeAppNavigator(), "content://other.app/1") }
        waitFor("This is a backup.")
    }

    @Test fun theRealHostIsShownAndAMissingFolderIsAskedAbout() {
        show { ImportLinkScreen(services, FakeAppNavigator(), "good") }
        waitFor("shop.example.com")
        rule.onNodeWithText("Trusted Shop").assertDoesNotExist()
        rule.onNodeWithText("Choose one of my folders").assertExists()
        val pipeline = services.pipeline as FakeSavePipeline
        rule.onNodeWithText("Save").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue("saved before the folder was decided", pipeline.submitted.isEmpty())

        rule.onNodeWithText("Create \"Cooking\"").performScrollTo().performClick()
        rule.onNodeWithText("Save").performScrollTo().performClick()
        waitFor("Added")
        val sent = pipeline.submitted.single()
        assertEquals(SaveSource.RECEIVED_LINK, sent.source)
        assertEquals("Cooking", sent.folderPath)
    }

    @Test fun savingAFileMakesASnapshotAndThrowsTheStagingAway() {
        val staged = staged(photo = byteArrayOf(1, 2, 3))
        inbox.openResult = Decoded.Ok(staged)
        show { ImportFileScreen(services, FakeAppNavigator(), "content://other.app/1") }
        waitFor("3 links were skipped")
        rule.onRoot().captureRoboImage("src/test/screenshots/file_preview.png")

        assertTrue(runBlocking { services.profiles.observeSaved().first() }.isEmpty())
        rule.onNodeWithText("Save as \"sana Cooking\"").performScrollTo().performClick()
        waitFor("received collections")
        val row = runBlocking { services.profiles.observeSaved().first() }.single()
        assertEquals("sana Cooking", row.title)
        assertTrue("the picture went through the cleaner", row.photoFile!!.endsWith(".clean.jpg"))
        assertTrue(staged.discarded)
    }

    @Test fun myCollectionsAndSharePage() {
        val library = services.links as FakeLinkRepository
        val profiles = services.profiles
        var page by mutableStateOf("list")
        val id = runBlocking {
            library.update {
                listOf(
                    link(1, "Steel pressure cooker", "Cooking/Kitchen"),
                    link(2, "Idli recipe with soft batter", "Cooking"),
                    link(3, "Door camera", "Home", url = "https://example.com/cam?token=abcdef123456"),
                )
            }
            services.settings.update { it.copy(username = "tester") }
            val made = (profiles.create("Cooking", "Things I cook with", null) as com.stashista.core.model.Outcome.Ok).value
            profiles.addLinks(made, listOf(1, 2, 3))
            profiles.create("Gifts for the family", "", null)
            made
        }
        services.folderSources.let {
            (it as com.stashista.core.model.fake.FakeFolderSources).sources[com.stashista.core.model.FolderSourceRef.MyProfile(id)] =
                com.stashista.core.model.fake.FakeFolderSource(
                    com.stashista.core.model.FolderSourceRef.MyProfile(id), emptySet(),
                    kotlinx.coroutines.flow.flowOf(null), library.observeAll(),
                )
        }
        (services.sharing as com.stashista.core.model.fake.FakeSharePlanner).warnings = mapOf(3L to com.stashista.core.model.PrivacyWarning.SECRET_IN_URL)
        show {
            if (page == "list") CollectionsScreen(services, FakeAppNavigator(), saved = false)
            else ShareScreen(services, FakeAppNavigator(), "my:$id")
        }
        waitFor("Gifts for the family")
        rule.onRoot().captureRoboImage("src/test/screenshots/my_collections.png")

        page = "share"
        waitFor("will be sent")
        waitFor("2 links and") // the link with a private code starts unticked
        rule.onRoot().captureRoboImage("src/test/screenshots/share_page.png")
    }

    private fun link(id: Long, title: String, folder: String, url: String = "https://example.com/$id") = LinkItem(
        id = id, url = url, canonicalKey = "k$id", title = title, domain = "example.com", category = LinkCategory.WEBSITE,
        folderPath = folder, createdAt = id, updatedAt = id,
    )

    private fun show(content: @Composable () -> Unit) =
        rule.setContent { StashistaTheme { CompositionLocalProvider(LocalAppServices provides services) { content() } } }

    private fun waitFor(text: String) =
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
}
