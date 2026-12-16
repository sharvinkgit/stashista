package com.stashista.feature.browser

import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.HistoryEntry
import com.stashista.core.model.Load
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeHistoryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset

/** History by day: open, copy, delete one, clear all with a question (PARITY K14). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h2400dp")
class HistoryScreenTest {
    @get:Rule val rule = createComposeRule()

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 16)
    private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 5).toInstant(zone).toEpochMilli()

    private val entries = listOf(
        HistoryEntry(4, "https://shop.example/cooker", "Pressure cooker", at(today, 10)),
        HistoryEntry(3, "https://news.example/a", "", at(today, 9)),
        HistoryEntry(2, "https://recipes.example/rasam", "Rasam", at(today.minusDays(1), 20)),
        HistoryEntry(1, "https://old.example/", "Old page", at(LocalDate.of(2025, 3, 2), 8)),
    )

    private val opened = mutableListOf<String>()
    private val copied = mutableListOf<String>()
    private val deleted = mutableListOf<Long>()
    private var cleared = 0

    private fun show(history: Load<List<HistoryEntry>> = Load.Ready(entries)) {
        rule.setContent {
            StashistaTheme {
                HistoryContent(
                    history, onBack = {}, onOpen = { opened += it }, onCopy = { copied += it }, onDelete = { deleted += it },
                    onClear = { cleared++ }, onRetry = {}, zone = zone, today = today,
                )
            }
        }
        rule.waitForIdle()
    }

    @Test fun groupsByTodayYesterdayAndDate_k14() {
        show()
        rule.onNodeWithText("Today").assertIsDisplayed()
        rule.onNodeWithText("Yesterday").assertIsDisplayed()
        rule.onNodeWithText("2 March 2025").assertIsDisplayed()
        rule.onNodeWithText("Pressure cooker").assertIsDisplayed()
        rule.onNodeWithText("news.example").assertIsDisplayed() // no title: the host instead
    }

    @Test fun tapOpensThePage_k14() {
        show()
        rule.onNodeWithText("Rasam").performClick()
        assertEquals(listOf("https://recipes.example/rasam"), opened)
    }

    @Test fun longPressOffersOpenCopyAndDelete_k14() {
        show()
        rule.onNodeWithText("Pressure cooker").performTouchInput { longClick() }
        rule.onNode(hasText("Copy link") and hasAnyAncestor(isPopup())).performClick()
        assertEquals(listOf("https://shop.example/cooker"), copied)

        rule.onNodeWithText("Pressure cooker").performTouchInput { longClick() }
        rule.onNode(hasText("Delete") and hasAnyAncestor(isPopup())).performClick()
        assertEquals(listOf(4L), deleted)

        rule.onNodeWithText("Old page").performTouchInput { longClick() }
        rule.onNode(hasText("Open") and hasAnyAncestor(isPopup())).performClick()
        assertEquals(listOf("https://old.example/"), opened)
    }

    @Test fun theCrossDeletesOneEntry_k14() {
        show()
        rule.onAllNodesWithContentDescription("Remove from history")[2].performClick()
        assertEquals(listOf(2L), deleted)
    }

    @Test fun clearHistoryAsksFirst_andSaysItSignsYouOut_k14() {
        show()
        rule.onNodeWithText("Clear history").performClick()
        rule.onNode(hasText("Clear browsing history?") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        rule.onNode(hasText("signed out", substring = true) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        rule.onNode(hasText("Cancel") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(0, cleared)

        rule.onNodeWithText("Clear history").performClick()
        rule.onNode(hasText("Clear") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, cleared)
    }

    @Test fun emptyHistoryExplainsAndCannotBeCleared_k14() {
        show(Load.Ready(emptyList()))
        rule.onNodeWithText("No browsing history yet.").assertIsDisplayed()
        rule.onNodeWithText("Back to the browser").assertIsDisplayed()
        rule.onNodeWithText("Clear history").assertIsNotEnabled()
    }

    @Test fun aStorageErrorStaysInsideTheScreen() {
        show(Load.Failed(Failure.STORAGE))
        rule.onNodeWithText("History could not be loaded.").assertIsDisplayed()
        rule.onNodeWithText("Try again").assertIsDisplayed()
    }

    @Test fun pageTitlesAreShownCleaned() {
        show(Load.Ready(listOf(HistoryEntry(9, "https://a.example/", "‮evil‬ title", at(today, 1)))))
        rule.onNodeWithText("evil title").assertIsDisplayed()
    }

    @Test fun theViewModelRecordsDeletesAndClearsThroughTheRepository_k13() {
        val repo = FakeHistoryRepository()
        val vm = BrowserViewModel(FakeAppServices(history = repo))
        vm.pageLoaded("https://shop.example/a", "A ‮title")
        vm.pageLoaded("javascript:alert(1)", "x")
        vm.pageLoaded("file:///sdcard/x", "x")
        vm.pageLoaded("https://user:hunter2@shop.example/a", "A \u202Etitle")
        shadowOf(Looper.getMainLooper()).idle()
        val rows = runBlocking { repo.observeRecent().first() }
        assertEquals(listOf("https://shop.example/a"), rows.map { it.url }) // the password part is never stored
        assertEquals("A title", rows.single().title)

        vm.deleteHistory(rows.single().id)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(runBlocking { repo.observeRecent().first() }.isEmpty())

        vm.pageLoaded("https://shop.example/b", "")
        vm.clearHistory()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(runBlocking { repo.observeRecent().first() }.isEmpty())
        assertEquals(BrowserNotice.HistoryCleared, vm.notice.value)
    }
}
