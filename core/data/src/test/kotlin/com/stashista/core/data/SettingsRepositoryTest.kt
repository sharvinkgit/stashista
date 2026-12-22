package com.stashista.core.data

import com.stashista.core.model.AiJob
import com.stashista.core.model.AppSettings
import com.stashista.core.model.MainTab
import com.stashista.core.model.ThemeMode
import com.stashista.core.model.shelf.ShelfSort
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

@RunWith(RobolectricTestRunner::class)
class SettingsRepositoryTest {

    private suspend fun Env.put(name: String, value: String) = db.write("settings") {
        it.execSQL("INSERT OR REPLACE INTO settings(name, value) VALUES (?, ?)", arrayOf<Any>(name, value))
    }

    @Test
    fun anEmptyTableGivesTheDefaults_andNothingIsNullAfterTheFirstRead() = envTest { e ->
        assertEquals(AppSettings(), e.settings.settings.first { it != null })
    }

    @Test
    fun everyFieldComesBackAsWritten_oneRowEach() = envTest { e ->
        val all = AppSettings(
            username = "Sam", photoFile = "p.jpg", avatar = "{\"a\":1}", themeMode = ThemeMode.DARK, textScale = 1.3f, reduceMotion = true,
            aiOn = true, aiAutoSort = false, aiSortReels = false, aiProvider = "groq", aiDailyLimit = 7,
            aiModels = mapOf(AiJob.SORT to "m1", AiJob.PRICE to "m2"), openLinksInApps = false, appLock = true, hideInRecents = true,
            itemsPerRow = 2, startTab = MainTab.VIDEOS, askBeforeRemoving = false, videoApps = setOf("YouTube", "X"),
            videoSort = ShelfSort.LONGEST, language = "hi", aiCompanies = setOf("Cloudflare", "Decart"), lastBackupAt = 1_800_000_000_000,
        )
        e.settings.update { all }
        assertEquals(all, e.settings.settings.first { it?.username == "Sam" })
        assertEquals(24L, e.count("settings"))
        e.settings.update { it.copy(username = null, language = null, aiModels = mapOf(AiJob.PRICE to "m2")) }
        val back = e.settings.settings.first { it != null && it.username == null && it.language == null }!!
        assertEquals(mapOf(AiJob.PRICE to "m2"), back.aiModels)
        assertEquals(21L, e.count("settings"))
    }

    @Test
    fun unknownNamesAreIgnoredAndBadValuesFallBackToDefaults() = envTest { e ->
        e.put("something_new", "x")
        e.put("theme_mode", "NEON")
        e.put("text_scale", "-3")
        e.put("items_per_row", "0")
        e.put("start_tab", "NOWHERE")
        e.put("ai_daily_limit", "many")
        e.put("ai_on", "maybe")
        e.put("accent", "-65536")
        e.put("ai_model.NOPE", "m")
        e.put("ai_model.SORT", "good")
        e.put("reduce_motion", "1")
        val s = e.settings.settings.first { it != null }!!
        assertEquals(AppSettings(reduceMotion = true, aiModels = mapOf(AiJob.SORT to "good")), s)
        e.settings.update { it.copy(username = "Sam") }
        assertEquals(2L, e.db.read { d -> d.rawQuery("SELECT COUNT(*) FROM settings WHERE name = 'something_new' OR name = 'accent'", null).use { it.moveToFirst(); it.getLong(0) } })
        assertNull(e.settings.settings.first { it?.username == "Sam" }!!.accent)
    }

    @Test
    fun updatesAtTheSameTimeAreAllKept() = envTest { e ->
        val pool = Executors.newFixedThreadPool(4)
        try {
            withContext(pool.asCoroutineDispatcher()) {
                (1..40).map { n -> async { e.settings.update { it.copy(aiDailyLimit = it.aiDailyLimit + 1, username = "u$n") } } }.awaitAll()
            }
        } finally {
            pool.shutdown()
        }
        assertEquals(140, e.settings.settings.first { it?.aiDailyLimit == 140 }!!.aiDailyLimit)
    }

    @Test
    fun aChangeThatThrowsChangesNothing() = envTest { e ->
        e.settings.update { it.copy(username = "Sam") }
        runCatching { e.settings.update { error("no") } }
        assertEquals("Sam", e.settings.settings.first { it?.username == "Sam" }!!.username)
    }

    @Test
    fun theStateHoldsTheNewValueAsSoonAsUpdateReturns() = envTest { e ->
        e.settings.settings.first { it != null }
        e.settings.update { it.copy(username = "Sam", themeMode = ThemeMode.DARK) }
        assertEquals("Sam", e.settings.settings.value!!.username)
        e.settings.update { it.copy(username = "Kim") }
        assertEquals("Kim", e.settings.settings.value!!.username)
        assertEquals(ThemeMode.DARK, e.settings.settings.value!!.themeMode)
    }
}
