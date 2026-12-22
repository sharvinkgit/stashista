package com.stashista.core.ui

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.ProcessingNotice
import com.stashista.core.model.ProcessingState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProcessingBannerTest {
    @get:Rule val rule = createComposeRule()

    private var syncs = 0
    private var timeouts = 0

    private fun show(state: ProcessingState, waiting: Int = 0) =
        rule.setContent { StashistaTheme { ProcessingBanner(state, waiting, { syncs++ }, { timeouts++ }) } }

    @Test fun showsProgress_a18() {
        show(ProcessingState(running = true, current = 3, total = 7), waiting = 4)
        rule.onNodeWithText("Processing 3/7…").assertExists()
        rule.onNodeWithText("Sync").assertDoesNotExist()
    }

    @Test fun showsPendingCountAndTapRetries() {
        show(ProcessingState(), waiting = 3)
        rule.onNodeWithText("3 links waiting").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, syncs)
    }

    @Test fun oneLinkIsSingular() {
        show(ProcessingState(), waiting = 1)
        rule.onNodeWithText("1 link waiting").assertExists()
    }

    @Test fun idleDrawsNothing() {
        show(ProcessingState(), waiting = 0)
        rule.onNodeWithText("Sync").assertDoesNotExist()
    }

    @Test fun resultMessages_a20() {
        show(ProcessingState(notice = ProcessingNotice.Done(1, saved = 2, stillWaiting = 3)))
        rule.onNodeWithText("Processed 2 of 5 – 3 still pending (tap Sync to retry)").assertExists()
    }

    @Test fun otherNotices() {
        show(ProcessingState(notice = ProcessingNotice.Done(1, 0, 0)))
        rule.onNodeWithText("No pending links").assertExists()
    }

    @Test fun alreadySavedCutsTheTitleTo60() {
        show(ProcessingState(notice = ProcessingNotice.AlreadySaved(1, "t".repeat(80))))
        rule.onNodeWithText("Already saved: " + "t".repeat(60)).assertExists()
    }

    @Test fun stoppedUsesTheFailureText() {
        show(ProcessingState(notice = ProcessingNotice.Stopped(1, Failure.OFFLINE)))
        rule.onNodeWithText("Processing stopped: " + org.robolectric.RuntimeEnvironment.getApplication().getString(failureRes(Failure.OFFLINE))).assertExists()
    }

    @Test fun aNoticeTimesOutAfter4500ms() {
        show(ProcessingState(notice = ProcessingNotice.Done(1, 1, 0)))
        rule.mainClock.advanceTimeBy(4_400)
        assertEquals(0, timeouts)
        rule.mainClock.advanceTimeBy(200)
        assertEquals(1, timeouts)
    }
}
