package com.stashista.core.ai

import com.stashista.core.model.AiJob
import com.stashista.core.model.LinkCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What may leave the phone (SECURITY_PLAN 9.4, PARITY J13): page title, a short part of its text, folder names. */
class AiRequestContentsTest {
    private fun items(user: String) = JSONObject(user).getJSONArray("items").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    @Test
    fun noKeyNoIdsNoQueryAndNoOtherData() = runTest {
        val rig = Rig(secrets = listOf("gsk_SECRET1234"))
        val link = item(
            41, url = "https://user:pass@shop.example/p/9?utm_source=mail&token=abc123#frag", title = "Kettle", text = "Boils water",
            folders = listOf("Shopping/Products/Kitchen", "Websites/NotFitting"), category = LinkCategory.PRODUCT,
        )
        rig.run(listOf(link), listOf("Shopping/Products/Kitchen"))
        val sent = rig.provider.calls.single()
        val everything = sent.request.system + sent.request.user
        assertFalse("gsk_" in everything)
        assertFalse("key-41" in everything) // the canonical key
        assertFalse("utm_source" in everything || "token" in everything || "frag" in everything || "pass" in everything || "user:" in everything)
        assertEquals(listOf("Shopping/Products/Kitchen"), items(sent.request.user).single().getJSONArray("in").let { a -> (0 until a.length()).map { a.getString(it) } })
        assertEquals("https://shop.example/p/9", items(sent.request.user).single().getString("url"))
        assertFalse("\"id\"" in sent.request.user || "linkId" in sent.request.user)
        assertEquals(setOf("n", "kind", "site", "url", "title", "text", "in"), items(sent.request.user).single().keys().asSequence().toSet())
        assertEquals("gsk_SECRET1234", sent.key) // the key goes in the header parameter only
    }

    @Test
    fun onlyFoldersThatCouldFitTheLinksAreSentAndAtMostSixty() = runTest {
        val rig = Rig()
        val folders = (1..100).map { "Websites/Topic $it" } + listOf("Social/Instagram/Reels/Private", "Shopping/Products/Secret")
        rig.run(listOf(item(1)), folders)
        val sent = JSONObject(rig.provider.calls.single().request.user).getJSONArray("folders")
        assertEquals(60, sent.length())
        assertTrue((0 until sent.length()).all { sent.getString(it).startsWith("Websites/") })
    }

    @Test
    fun aBatchGetsUpToOneHundredTwentyFolders() = runTest {
        val rig = Rig()
        rig.run(listOf(item(1), item(2)), (1..200).map { "Websites/Topic $it" })
        assertEquals(120, JSONObject(rig.provider.calls.single().request.user).getJSONArray("folders").length())
    }

    @Test
    fun textIsCutPerLinkAndPerBatch() = runTest {
        val rig = Rig()
        val long = (1..400).joinToString("\n") { "line number $it of the page" }
        rig.run(listOf(item(1, text = long)))
        assertTrue(items(rig.provider.calls.last().request.user).single().getString("text").length <= 1_500)
        rig.run((1L..20L).map { item(it + 10, text = long) })
        val batch = items(rig.provider.calls.last().request.user)
        assertEquals(20, batch.size)
        assertTrue(batch.all { it.getString("text").length <= 600 })
        assertTrue(batch.sumOf { it.getString("text").length } <= AiPrompts.BATCH_TEXT_CHARS)
        rig.run(listOf(item(99, text = long, url = "https://www.instagram.com/reel/a/", category = LinkCategory.SOCIAL, isReel = true)))
        assertTrue(items(rig.provider.calls.last().request.user).single().getString("text").length <= 600)
        rig.run(listOf(item(98, text = long, category = LinkCategory.PRODUCT)), job = AiJob.PRICE)
        assertTrue(items(rig.provider.calls.last().request.user).single().getString("text").length <= 1_500) // v1.2 had 2,500
    }

    @Test
    fun titlesAndDescriptionsAreCutAndControlCharactersRemoved() = runTest {
        val rig = Rig()
        rig.run(listOf(item(1, title = "T".repeat(500) + "\u0000\u0007", description = "D".repeat(900), text = "a\u0000b\r\n\r\nc")))
        val o = items(rig.provider.calls.single().request.user).single()
        assertEquals(200, o.getString("title").length)
        assertEquals(400, o.getString("description").length)
        assertEquals("a b\nc", o.getString("text"))
    }

    @Test
    fun settingsPerRequestFollowTheJobAndTheBatchSize() = runTest {
        val rig = Rig()
        rig.run((1L..5L).map { item(it) })
        val req = rig.provider.calls.single().request
        assertEquals(Q, req.model)
        assertEquals(ModelPick.maxTokens(AiJob.SORT, Q, 5), req.maxTokens)
        assertEquals(1500, req.maxTokens)
        assertTrue(req.json)
        assertEquals(0.2, req.temperature)
        rig.run(listOf(item(50, category = LinkCategory.PRODUCT)), job = AiJob.PRICE)
        val price = rig.provider.calls[1].request
        assertEquals(S20, price.model)
        assertEquals(0.0, price.temperature)
    }

    @Test
    fun theKeyTestSendsOnlyAFixedSentence() = runTest {
        val rig = Rig(secrets = listOf("gsk_one")) { _, _, _ -> ok("OK") }
        rig.jobs.testKey(rig.keys.observeAll().first().first().id)
        val req = rig.provider.calls.single().request
        assertEquals("Reply with the single word: OK", req.user)
        assertFalse(req.json)
    }
}
