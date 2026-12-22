package com.stashista.app

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.work.Configuration
import androidx.work.WorkManager
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppSettings
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SavePipeline
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakePendingRepository
import com.stashista.core.model.fake.FakeSavePipeline
import com.stashista.core.model.fake.FakeSettingsRepository
import com.stashista.core.model.fake.fakeLink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboCursor
import java.io.File

/** REDESIGN 4.7 and SECURITY_PLAN 7: what a share does, seen through the card. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp")
class ShareCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val pending = FakePendingRepository()
    private val links = FakeLinkRepository()
    private val pipeline = FakeSavePipeline(pending, links)
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private var closed = 0

    private fun send(text: String, subject: String? = null) =
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, subject)

    private fun model(settings: AppSettings = AppSettings(), pipeline: SavePipeline = this.pipeline) = ShareCardModel(
        FakeAppServices(pending = pending, links = links, pipeline = pipeline, settings = FakeSettingsRepository(settings)), scope,
        IncomingBox(RuntimeEnvironment.getApplication(), scope, pipeline),
    )

    private fun show(model: ShareCardModel, locked: Boolean = false) = rule.setContent {
        StashistaTheme(reduceMotion = true) { ShareCardScreen(model.share!!, locked, model::toggle, { closed++ }) }
    }

    private fun waiting() = runBlocking { pending.observeAll().first() }

    @Test fun aVideoIsSavedBeforeAnythingIsDrawnAndOnlyTickedTagsAreWrittenWhenTheCardGoes() {
        runBlocking {
            repeat(3) { links.save(fakeLink("https://youtu.be/old$it", "Old", "Social/YouTube/Evening", LinkCategory.SOCIAL)) }
        }
        val model = model()
        model.open(send("https://youtu.be/abc123", "Guitar song for beginners"))
        assertEquals(listOf("https://youtu.be/abc123"), waiting().map { it.url })
        show(model)
        rule.onNodeWithText("Saved to Link Nest").assertExists()
        rule.onNodeWithText("Guitar song for beginners").assertExists()
        assertEquals(listOf("Music", "Evening"), model.share!!.tags)
        rule.onNodeWithText("Music").assertIsOff().assertHeightIsAtLeast(48.dp).performClick()
        rule.onNodeWithText("Evening").performClick()
        rule.onNodeWithText("Evening").performClick() // taken back
        assertEquals(emptyList<String>(), waiting().single().extras.tags)
        rule.onNodeWithText("Done, back to my video").performClick()
        assertEquals(1, closed)
        model.keepTags() // what the activity does when it finishes, and again when it stops
        model.keepTags()
        assertEquals(listOf("Music"), waiting().single().extras.tags)
    }

    @Test fun aLinkThatIsAlreadyThereShowsItsNameUnlessTheAppIsLocked() {
        pipeline.result = SaveResult.AlreadySaved(1, "My secret title")
        val model = model()
        model.open(send("https://example.org/a"))
        show(model)
        rule.onNodeWithText("You already have this").assertExists()
        rule.onNodeWithText("My secret title").assertExists()
        rule.onNodeWithText("Done").assertExists()
    }

    @Test fun aLockedAppShowsNoNameAndDoesNotEvenReadTheTags() {
        assertTrue(cardIsLocked(null))
        runBlocking { links.save(fakeLink("https://example.org/old", "Old", "Websites/Private")) }
        val model = model(AppSettings(appLock = true))
        model.open(send("https://example.org/recipe", "Cake recipe"))
        assertEquals(emptyList<String>(), model.share!!.tags)
        show(model, locked = true)
        rule.onNodeWithText("Saved to Link Nest").assertExists()
        rule.onNodeWithText("Cake recipe").assertDoesNotExist()
        assertEquals(1, waiting().size)
    }

    @Test fun hostileOrEmptySharesSaveNothingAndSayNoLink() {
        val forged = object : Intent(ACTION_SEND) {
            override fun getCharSequenceExtra(name: String?): CharSequence? = throw android.os.BadParcelableException("forged")
        }.setType("text/plain")
        val model = model()
        listOf(
            null, forged, send("hello"), send("x ".repeat(6_000) + "https://example.org/late"),
            send("https://example.org/").setType("image/png"), Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.org/")),
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Bundle()),
        ).forEach {
            model.open(it)
            assertEquals("$it", ShareStep.NO_LINK, model.share!!.step)
        }
        assertEquals(0, pipeline.submitted.size)
        show(model)
        rule.onNodeWithText("No link found").assertExists()
        rule.onRoot().performTouchInput { click(Offset(20f, 20f)) } // beside the card
        assertEquals(1, closed)
    }

    @Test fun severalLinksSaveTheFirstAndTheCardSaysHowMany() {
        val model = model()
        model.open(send("https://example.org/a https://example.org/b https://example.org/a https://example.org/c"))
        show(model)
        rule.onNodeWithText("3 links found. Only the first one is saved.").assertExists()
        assertEquals(listOf("https://example.org/a"), waiting().map { it.url })
    }

    @Test fun oneOfOurOwnLinksIsHandedToThePreviewAndNotSaved() {
        val model = model()
        model.open(send("A title\nhttps://sharvinkgit.github.io/l#1abcz"))
        assertEquals(ShareStep.OPEN to "1abcz", model.share!!.step to model.share!!.url)
        assertEquals(0, pipeline.submitted.size)
    }

    @Test fun aSecondShareKeepsTheFirstTagsAndASlowFirstShareNeverChangesTheCard() {
        val gate = CompletableDeferred<Unit>()
        val slow = object : SavePipeline by pipeline {
            override suspend fun submit(request: SaveRequest): SaveResult {
                if ("slow" in request.url) gate.await()
                if ("broken" in request.url) error("disk")
                return pipeline.submit(request)
            }
        }
        val model = model(pipeline = slow)
        model.open(send("https://example.org/first", "Cake recipe"))
        model.toggle("Recipes")
        model.open(send("https://example.org/slow"))
        assertEquals(ShareStep.SAVING, model.share!!.step)
        model.open(send("https://example.org/broken"))
        gate.complete(Unit)
        assertEquals(ShareStep.FAILED, model.share!!.step)
        assertEquals(listOf("Recipes"), waiting().single { it.url.endsWith("first") }.extras.tags)
        assertTrue(waiting().any { it.url.endsWith("slow") })
    }

    /** The real parts: the file is copied, and one that is not what the other app said does not stay. */
    @Test @Config(application = StashistaApplication::class)
    fun aSharedPictureIsKeptAndAnAppFileCalledAPictureIsNot() {
        val app = RuntimeEnvironment.getApplication() as StashistaApplication
        val services = app.container.services
        shadowOf(MimeTypeMap.getSingleton()).run {
            addExtensionMimeTypeMapping("png", "image/png")
            addExtensionMimeTypeMapping("apk", "application/vnd.android.package-archive")
        }
        fun share(name: String): Share {
            val names = RoboCursor()
            val uri = Uri.parse("content://com.chat.files/$name")
            shadowOf(app.contentResolver).registerInputStream(uri, name.byteInputStream())
            names.setColumnNames(listOf(OpenableColumns.DISPLAY_NAME))
            names.setResults(arrayOf(arrayOf<Any>(name)))
            shadowOf(app.contentResolver).setCursor(uri, names)
            val model = ShareCardModel(services, app.container.scope, app.container.incoming)
            model.open(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri))
            runBlocking(Dispatchers.Default) { withTimeout(10_000) { while (model.share!!.step == ShareStep.SAVING) delay(20) } }
            return model.share!!
        }
        share("cat.png").run { assertEquals(ShareStep.SAVED to "cat.png", step to name) }
        share("game.apk").run { assertEquals(ShareStep.FAILED to R.string.card_wrong_file, step to problem) }
        val kept = runBlocking(Dispatchers.Default) { services.links.observeAll().first().map { it.title } }
        assertEquals(listOf("cat.png"), kept)
        assertEquals(1, File(app.filesDir, "saved_files").list()!!.size)
    }

    /** The real activity with the real parts. */
    @Test @Config(application = StashistaApplication::class)
    fun turningThePhoneSavesOnceAndLeavingClosesTheCardWithoutAResult() {
        val app = RuntimeEnvironment.getApplication() as StashistaApplication
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build())
        val intent = send("https://example.org/turn").setComponent(ComponentName(app as Context, ShareCardActivity::class.java))
            .putExtra(Intent.EXTRA_INTENT, Intent().setComponent(ComponentName("com.evil", "com.evil.X")))
        ActivityScenario.launchActivityForResult<ShareCardActivity>(intent).use { card ->
            fun rows() = runBlocking(Dispatchers.Default) { withTimeout(10_000) { app.container.services.pending.observeAll().first { it.isNotEmpty() } } }
            val first = rows().single()
            runBlocking(Dispatchers.Default) { app.container.services.pending.remove(first.id) } // a second save would show as a new row
            card.recreate()
            card.onActivity {
                assertNull(shadowOf(it).nextStartedActivity)
                it.finish()
            }
            assertEquals(Activity.RESULT_CANCELED, card.result.resultCode)
            assertNull(card.result.resultData)
        }
        assertEquals(0, runBlocking(Dispatchers.Default) { app.container.services.pending.observeCount().first() })
    }
}
