package com.stashista.app

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsProperties
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppSettings
import com.stashista.core.model.SaveResult
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeSavePipeline
import com.stashista.core.model.fake.FakeSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** With app lock on, a link that is new, saved already or waiting already gives the very same card, also for TalkBack. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp")
class LockedShareHidesTitleTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val pipeline = FakeSavePipeline()

    @Test fun theLockedCardIsTheSameForANewAndAKnownLink() {
        val settings = AppSettings(appLock = true)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val model = ShareCardModel(
            FakeAppServices(pipeline = pipeline, settings = FakeSettingsRepository(settings)), scope,
            IncomingBox(RuntimeEnvironment.getApplication(), scope, pipeline),
        )
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "https://example.org/a")
        model.open(share)
        rule.setContent {
            StashistaTheme(reduceMotion = true) { ShareCardScreen(model.share!!, cardIsLocked(settings), model::toggle, {}) }
        }
        fun words() = rule.onAllNodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes()
            .flatMap { node -> listOf(SemanticsProperties.Text, SemanticsProperties.PaneTitle, SemanticsProperties.ContentDescription).map { if (it in node.config) node.config[it].toString() else "" } }
        val new = words()
        rule.onNodeWithText("Saved to Link Nest").assertExists()
        listOf(SaveResult.AlreadySaved(1, "My secret title"), SaveResult.AlreadyWaiting).forEach {
            pipeline.result = it
            rule.runOnUiThread { model.open(share) }
            assertEquals(ShareStep.HAVE, model.share!!.step)
            assertEquals(new, words())
        }
    }
}
