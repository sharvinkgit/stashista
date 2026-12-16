package com.stashista.core.ai

import com.stashista.core.model.AiReply
import com.stashista.core.model.LinkCategory
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiBatchIsolationTest {
    @Test
    fun oneBadAnswerDoesNotStopTheOthersInTheSameBatch() = runTest {
        val rig = Rig {  _, _, _ ->
            ok(
                results(
                    """{"n":1,"title":"First","folders":["Websites/A"]}""",
                    """{"n":2,"title":12,"folders":"x","description":{"a":1}}""",
                    """{"n":3,"title":"Third","folders":["Websites/C"]}""",
                ),
            )
        }
        val batch = rig.run(listOf(item(1), item(2), item(3)))
        assertEquals(setOf(1L, 3L), batch.answers.keys)
        assertEquals("First", batch.answers[1]?.title)
        assertEquals(listOf("Websites/C"), batch.answers[3]?.folders)
        assertNull(batch.stop)
    }

    @Test
    fun aWrongFolderForOneItemIsNotAcceptedForAnotherAndDoesNotTouchIt() = runTest {
        val social = item(2, url = "https://www.youtube.com/watch?v=a", category = LinkCategory.SOCIAL)
        val rig = Rig { _, _, _ ->
            ok(results("""{"n":1,"folders":["Social/YouTube/Poison"]}""", """{"n":2,"folders":["Social/YouTube/Music"]}"""))
        }
        val batch = rig.run(listOf(item(1), social))
        assertNull(batch.answers[1]) // a website cannot be filed under Social
        assertEquals(listOf("Social/YouTube/Music"), batch.answers[2]?.folders)
    }

    @Test
    fun onlyTheLinksThatAreMissingAreAskedAgainTheRestComeFromTheCache() = runTest {
        val rig = Rig { _, _, req ->
            val asked = Regex(""""n":(\d+)""").findAll(req.user).map { it.groupValues[1].toInt() }.toList()
            ok(results(*asked.filter { it != 2 }.map { """{"n":$it,"title":"T$it"}""" }.toTypedArray()))
        }
        val items = listOf(item(1), item(2), item(3))
        assertEquals(setOf(1L, 3L), rig.run(items).answers.keys) // 2 had no answer: it was not cached
        rig.provider.script = { _, _, _ -> ok(results("""{"n":1,"title":"Second try"}""")) }
        val again = rig.run(items)
        assertEquals(2, rig.provider.calls.size)
        assertEquals("Second try", again.answers[2]?.title) // it was the only one sent, so it is n=1 now
        assertEquals("T1", again.answers[1]?.title)
    }

    @Test
    fun aDamagedCacheRowIsAskedAgainWithoutHurtingTheOthers() = runTest {
        val rig = Rig { _, _, _ -> ok(results("""{"n":1,"title":"Fresh"}""")) }
        rig.run(listOf(item(1)))
        rig.store.putCached("key-2|", com.stashista.core.model.AiJob.SORT, AiPrompts.VERSION, Q, "{{{ not json")
        rig.store.putCached("key-3|", com.stashista.core.model.AiJob.SORT, AiPrompts.VERSION, Q, """{"n":1,"title":"Cached three"}""")
        val batch = rig.run(listOf(item(2), item(3)))
        assertEquals("Cached three", batch.answers[3]?.title)
        assertEquals("Fresh", batch.answers[2]?.title)
        assertEquals(2, rig.provider.calls.size)
    }

    @Test
    fun aBatchIsAtMostTwentyLinksAndOneRequest() = runTest {
        val rig = Rig { _, _, _ -> ok(results((1..20).joinToString(",") { """{"n":$it,"title":"T$it"}""" })) }
        val batch = rig.run((1L..25L).map { item(it) })
        assertEquals(1, rig.provider.calls.size)
        assertEquals(20, batch.answers.size)
        assertTrue((21L..25L).none { it in batch.answers })
    }

    @Test
    fun twentyNewLinksCostOneCallAndTheSameLinksAgainCostNone() = runTest {
        val rig = Rig { _, _, _ -> ok(results((1..20).joinToString(",") { """{"n":$it,"title":"T$it"}""" })) }
        val items = (1L..20L).map { item(it) }
        rig.run(items)
        val again = rig.run(items)
        assertEquals(1, rig.provider.calls.size)
        assertEquals(20, again.answers.size)
        rig.run(items, fresh = true) // Reprocess is the only way around the cache
        assertEquals(2, rig.provider.calls.size)
    }

    @Test
    fun theCacheDoesNotAnswerForOtherQuestionsOrAnotherPrompt() = runTest {
        val rig = Rig { _, _, _ -> ok(results("""{"n":1,"title":"T"}""")) }
        rig.run(listOf(item(1)))
        rig.run(listOf(item(1, shop = true))) // asks for more: not the same question
        assertEquals(2, rig.provider.calls.size)
        assertEquals(null, rig.store.cached("key-1|", com.stashista.core.model.AiJob.SORT, AiPrompts.VERSION + 1, listOf(Q)))
    }

    @Test
    fun anUnusableReplyGivesNoAnswersForAnyLink() = runTest {
        val rig = Rig { _, _, _ -> AiReply.BadAnswer }
        val batch = rig.run(listOf(item(1), item(2)))
        assertTrue(batch.answers.isEmpty())
    }

    @Test
    fun aPriceIsNeverTakenFromTheCache() = runTest {
        val rig = Rig { call, _, _ ->
            ok(results("""{"n":1,"price":"${if (call == 0) "₹100" else "₹90"}"}"""))
        }
        val first = rig.run(listOf(item(1, category = LinkCategory.PRODUCT, text = "Now ₹100")), job = com.stashista.core.model.AiJob.PRICE)
        val second = rig.run(listOf(item(1, category = LinkCategory.PRODUCT, text = "Now ₹90")), job = com.stashista.core.model.AiJob.PRICE)
        assertEquals(2, rig.provider.calls.size)
        assertEquals("₹100", first.answers[1]?.price)
        assertEquals("₹90", second.answers[1]?.price)
    }
}
