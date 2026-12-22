package com.stashista.feature.profiles

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.intercept.Interceptor
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSourceRefs
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.SourceInfo
import com.stashista.core.model.Decoded
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeFolderSource
import com.stashista.core.model.fake.FakeFolderSources
import com.stashista.core.model.fake.FakeImportInbox
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeSavePipeline
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.LocalLinkImageLoader
import java.util.Collections
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Opening something received must not tell the sender: no picture request, no save, until a tap. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h900dp-mdpi")
class PreviewLoadsNothingTest {
    @get:Rule val rule = createComposeRule()

    private val asked = Collections.synchronizedList(mutableListOf<Any>())
    private val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext<Context>())
        .components { add(Interceptor { chain -> asked += chain.request.data; chain.proceed() }) }
        .build()

    private val sources = FakeFolderSources()
    private val services = FakeAppServices(folderSources = sources)
    private val preview = FolderSourceRef.ImportPreview("t1")
    private val saved = FolderSourceRef.SavedProfile(7)

    private val received = LinkItem(
        id = -1, url = "https://shop.example.com/pot", canonicalKey = "k", title = "Steel pot", domain = "shop.example.com",
        imageUrl = "https://track.example.net/pot.jpg", category = LinkCategory.PRODUCT, folderPath = "Cooking",
        createdAt = 1, updatedAt = 1,
    )

    @Test fun nothingIsFetchedOrSavedUntilTheTap() {
        listOf(preview, saved).forEach {
            sources.sources[it] = FakeFolderSource(
                it, setOf(SourceAbility.COPY_OUT), flowOf(SourceInfo("sana Cooking", "sana", null, null)), flowOf(listOf(received)),
            )
        }
        (services.imports as FakeImportInbox).openResult = Decoded.Ok(staged(photo = byteArrayOf(1, 2, 3)))
        val link = services.linkCodec.encode(shared(image = "https://track.example.net/link.jpg"))!!

        var page by mutableStateOf("link")
        val nav = FakeAppNavigator()
        rule.setContent {
            StashistaTheme {
                CompositionLocalProvider(LocalAppServices provides services, LocalLinkImageLoader provides loader) {
                    when (page) {
                        "link" -> ImportLinkScreen(services, nav, link)
                        "file" -> ImportFileScreen(services, nav, "content://other.app/1")
                        "preview" -> SourceScreen(services, nav, FolderSourceRefs.encode(preview))
                        else -> SourceScreen(services, nav, FolderSourceRefs.encode(saved))
                    }
                }
            }
        }
        waitFor("shop.example.com")
        page = "file"
        waitFor("From sana")
        page = "preview"
        waitFor("Steel pot")
        page = "saved"
        waitFor("Steel pot")

        assertEquals(emptyList<Any>(), asked.toList())
        assertTrue((services.pipeline as FakeSavePipeline).submitted.isEmpty())
        assertTrue((services.opener as FakeLinkOpener).openedItems.isEmpty())

        rule.onNodeWithText("Load pictures").performClick()
        rule.onNodeWithText("Load pictures").assertDoesNotExist()
        rule.waitUntil(5_000) { asked.isNotEmpty() }
        assertEquals(received.imageUrl, asked.first())
    }

    private fun waitFor(text: String) =
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
}
