package com.stashista.core.data

import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HistoryRepositoryTest {

    @Test
    fun newestFirst_andTheSamePageTwiceInARowIsOneEntryWithANewTime_k13() = envTest { e ->
        e.history.record("https://a.example/", "A")
        e.history.record("https://b.example/x", "B")
        e.history.record("https://b.example/x/", null) // same page: trailing slash ignored, the title stays
        val list = e.history.observeRecent().first()
        assertEquals(listOf("https://b.example/x", "https://a.example/"), list.map { it.url })
        assertEquals("B", list[0].title)
        assertEquals(2L, e.count("history"))
    }

    @Test
    fun aPageVisitedAgainLaterIsAnotherEntry_k13() = envTest { e ->
        e.history.record("https://a.example/", "A")
        e.history.record("https://b.example/", "B")
        e.history.record("https://a.example/", "A")
        assertEquals(3L, e.count("history"))
    }

    @Test
    fun aRepeatTakesANewTitleButNeverABlankOne_k13() = envTest { e ->
        e.history.record("https://a.example/", null)
        assertEquals("https://a.example/", e.history.observeRecent().first().single().title) // no title: the address
        e.history.record("https://a.example/", "  New  ")
        e.history.record("https://a.example/", " ")
        assertEquals("New", e.history.observeRecent().first().single().title)
    }

    @Test
    fun onlyWebPagesAreRecorded_k13() = envTest { e ->
        listOf("", "  ", "about:blank", "ABOUT:blank", "data:text/html,x", "javascript:alert(1)", "blob:https://a.example/1").forEach { e.history.record(it, "x") }
        assertEquals(0L, e.count("history"))
    }

    @Test
    fun thousandAreKept_andFiveHundredAreShown_k13() = envTest { e ->
        repeat(1_005) { e.history.record("https://a.example/$it", "t$it") }
        assertEquals(1_000L, e.count("history"))
        val shown = e.history.observeRecent().first()
        assertEquals(500, shown.size)
        assertEquals("https://a.example/1004", shown.first().url)
        assertEquals("https://a.example/5", e.history.observeRecent(5_000).first().last().url)
    }

    @Test
    fun deleteAndClear() = envTest { e ->
        e.history.record("https://a.example/", "A")
        e.history.record("https://b.example/", "B")
        e.history.delete(e.history.observeRecent().first().first().id)
        assertEquals(listOf("https://a.example/"), e.history.observeRecent().first().map { it.url })
        e.history.clear()
        assertEquals(0L, e.count("history"))
    }
}
