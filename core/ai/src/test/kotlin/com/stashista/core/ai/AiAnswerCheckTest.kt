package com.stashista.core.ai

import com.stashista.core.model.AiJob
import com.stashista.core.model.LinkCategory
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiAnswerCheckTest {
    private fun sort(content: String, vararg items: com.stashista.core.model.AiItem, known: List<String> = emptyList()) =
        AiAnswerCheck.check(AiJob.SORT, content, items.toList(), known)

    @Test
    fun jsonIsFoundInsideFencesThinkingAndExtraText() {
        val body = """{"results":[{"n":1,"title":"Fine"}]}"""
        listOf(body, "```json\n$body\n```", "<think>hmm {x}</think>$body", "Sure! Here you go: $body Hope it helps").forEach {
            assertEquals("Fine", sort(it, item(1))[1]?.answer?.title, it)
        }
    }

    @Test
    fun anythingThatIsNotTheAskedShapeGivesNoAnswer() {
        listOf("", "not json", "[1,2]", """{"results":"x"}""", """{"items":[{"n":1,"title":"A"}]}""", """{"results":[1,"a",null]}""")
            .forEach { assertTrue(sort(it, item(1)).isEmpty(), it) }
    }

    @Test
    fun onlyNumbersThatWereSentAreAcceptedAndTheFirstOfARepeatWins() {
        val out = sort(
            results("""{"n":1,"title":"One"}""", """{"n":1,"title":"Again"}""", """{"n":7,"title":"Unknown"}""", """{"n":"2","title":"Text number"}""", """{"n":0,"title":"Zero"}"""),
            item(1), item(2),
        )
        assertEquals(setOf(1), out.keys)
        assertEquals("One", out[1]?.answer?.title)
    }

    @Test
    fun extraAndWrongTypedFieldsAreIgnoredOnlyTheGoodOnesStay() {
        val out = sort(
            results("""{"n":1,"title":"Good","description":42,"folders":"Websites/Tech","isProduct":"yes","evil":{"a":1},"url":"https://x.test"}"""),
            item(1),
        )
        val a = out[1]!!.answer
        assertEquals("Good", a.title)
        assertNull(a.description)
        assertTrue(a.folders.isEmpty())
        assertNull(a.isProduct)
    }

    @Test
    fun titlesAndDescriptionsAreCutAndNeverHoldLinks() {
        val long = (1..30).joinToString(" ") { "word$it" }
        val a = sort(results("""{"n":1,"title":"$long","description":"$long"}"""), item(1))[1]!!.answer
        assertEquals(8, a.title!!.split(' ').size)
        assertEquals(15, a.description!!.split(' ').size)
        val bad = sort(results("""{"n":1,"title":"Visit https://evil.test now","description":"see www.evil.test","folders":["Websites/Tech"]}"""), item(1))[1]!!.answer
        assertNull(bad.title)
        assertNull(bad.description)
        assertEquals(listOf("Websites/Tech"), bad.folders)
    }

    @Test
    fun foldersMustFitTheLinkAndAreCutToTwo() {
        val web = item(1)
        val out = sort(results("""{"n":1,"folders":["Social/Evil","Websites/Tech/AI","Shopping/Products/Toys","Websites/Recipes","Websites/Travel"]}"""), web)
        assertEquals(listOf("Websites/Tech/AI", "Websites/Recipes"), out[1]!!.answer.folders)
    }

    @Test
    fun socialLinksStayUnderTheirOwnAppAndReelsUnderReels() {
        val yt = item(1, url = "https://www.youtube.com/watch?v=abc", category = LinkCategory.SOCIAL)
        val reel = item(2, url = "https://www.instagram.com/reel/abc/", category = LinkCategory.SOCIAL, isReel = true)
        val out = sort(
            results(
                """{"n":1,"folders":["Social/Instagram/Music","Social/YouTube/Music","Websites/Music"],"isProduct":true,"price":"$5"}""",
                """{"n":2,"folders":["Social/Instagram/Music","Social/Instagram/Reels/Recipes"]}""",
            ),
            yt, reel,
        )
        assertEquals(listOf("Social/YouTube/Music"), out[1]!!.answer.folders)
        assertEquals(false, out[1]!!.answer.isProduct)
        assertNull(out[1]!!.answer.price)
        assertEquals(listOf("Social/Instagram/Reels/Recipes"), out[2]!!.answer.folders)
    }

    @Test
    fun anExistingFolderKeepsItsSpellingAndAFolderTheLinkIsInIsNotRepeated() {
        val out = sort(
            results("""{"n":1,"folders":["websites/tech/ai","Websites/Mine"]}"""),
            item(1, folders = listOf("Websites/Mine")),
            known = listOf("Websites/Tech/AI", "Websites/Mine"),
        )
        assertEquals(listOf("Websites/Tech/AI"), out[1]!!.answer.folders)
    }

    @Test
    fun foldersAreNormalisedSoDepthAndLengthLimitsHold() {
        val deep = "Websites/a/b/c/d/e/f/g"
        val a = sort(results("""{"n":1,"folders":["$deep"]}"""), item(1))[1]!!.answer
        assertTrue(a.folders.single().split('/').size <= 5)
        assertTrue(sort(results("""{"n":1,"folders":["Websites/${"x".repeat(200)}"]}"""), item(1))[1]!!.answer.folders.single().split('/').all { it.length <= 40 })
    }

    @Test
    fun aPriceMustParseAndBeWrittenInThePageText() {
        val page = item(1, category = LinkCategory.PRODUCT, text = "Blue kettle now ₹1,299 only. MRP ₹1,999.")
        val a = sort(results("""{"n":1,"price":"₹1,299","isProduct":true}"""), page)[1]!!.answer
        assertEquals("₹1,299", a.price)
        assertEquals(true, a.isProduct)
        assertNull(sort(results("""{"n":1,"price":"₹777","title":"Kettle"}"""), page)[1]!!.answer.price) // invented
        assertNull(sort(results("""{"n":1,"price":"cheap","title":"Kettle"}"""), page)[1]!!.answer.price)
    }

    @Test
    fun thePriceJobReadsPriceOriginalAndSoldOutOnly() {
        val page = item(1, category = LinkCategory.PRODUCT, text = "Sale ₹1,299, was ₹1,999. Sold out")
        val all = AiJob.PRICE.let { AiAnswerCheck.check(it, results("""{"n":1,"price":"₹1,299","originalPrice":"₹1,999","soldOut":true,"title":"ignored"}"""), listOf(page), emptyList()) }[1]!!.answer
        assertEquals("₹1,299", all.price)
        assertEquals("₹1,999", all.originalPrice)
        assertEquals(true, all.soldOut)
        assertNull(all.title)
        val lower = AiAnswerCheck.check(AiJob.PRICE, results("""{"n":1,"price":"₹1,999","originalPrice":"₹1,299"}"""), listOf(page), emptyList())[1]!!.answer
        assertNull(lower.originalPrice) // an original price must be higher
    }

    @Test
    fun shopRangeAndCreatorOnlyWhenAskedAndOnlyWhenTheyHoldUp() {
        val text = "Chef Ana (@chef.ana) shop: items from 499 to 2999 INR"
        val wanted = item(1, text = text, shop = true, creator = true)
        val a = sort(results("""{"n":1,"shop":{"min":2999,"max":499,"currency":"inr"},"creator":{"handle":"@chef.ana","name":"@chef.ana"}}"""), wanted)[1]!!.answer
        assertEquals(499.0, a.shopMin)
        assertEquals(2999.0, a.shopMax)
        assertEquals("INR", a.shopCurrency)
        assertEquals("chef.ana", a.creatorHandle)
        assertNull(a.creatorName) // the handle is not a display name
        val notWanted = item(2, text = text)
        assertNull(sort(results("""{"n":1,"shop":{"min":1,"max":2},"creator":{"handle":"chef.ana"},"title":"T"}"""), notWanted)[1]!!.answer.shopMin)
        val invented = sort(results("""{"n":1,"shop":{"min":-5,"max":"x","currency":"rupees"},"creator":{"handle":"someone.else"},"title":"T"}"""), wanted)[1]!!.answer
        assertNull(invented.shopMin)
        assertNull(invented.shopCurrency)
        assertNull(invented.creatorHandle)
    }

    @Test
    fun anAnswerWithNothingUsableIsNoAnswer() {
        assertTrue(sort(results("""{"n":1,"folders":["Social/Evil"],"title":"https://x.test"}"""), item(1)).isEmpty())
    }

    @Test
    fun invisibleAndOddCharactersAreRefusedInFoldersAndRemovedFromTitles() {
        listOf("\u200B", "\u202E", "\u2028", "\u0085", "\uE000", "\u2029").forEach { odd ->
            val out = sort(results("""{"n":1,"folders":["Websites/Te${odd}ch","Websites/Fine"]}"""), item(1))
            assertEquals(listOf("Websites/Fine"), out[1]!!.answer.folders, "U+" + odd[0].code.toString(16))
        }
        val title = sort(results("""{"n":1,"title":"Safe\u200Bword\u202Eone\u2028two"}"""), item(1))[1]!!.answer.title!!
        assertTrue(title.none { it.code in setOf(0x200B, 0x202E, 0x2028) }, title)
    }

    @Test
    fun aPriceMustMatchAWrittenAmountNotJustItsDigits() {
        val page = item(1, category = LinkCategory.PRODUCT, title = "Kettle", text = "Now ₹1,299 only. Item 1800 in stock")
        assertNull(sort(results("""{"n":1,"price":"₹1","title":"K"}"""), page)[1]!!.answer.price)
        assertNull(sort(results("""{"n":1,"price":"₹129","title":"K"}"""), page)[1]!!.answer.price)
        assertEquals("₹1,299", sort(results("""{"n":1,"price":"₹1,299.00"}"""), page)[1]!!.answer.price)
        assertEquals("₹1,800", sort(results("""{"n":1,"price":"₹1800"}"""), page)[1]!!.answer.price)
    }

    @Test
    fun aShopRangeMustMatchWrittenAmounts() {
        val shop = item(1, title = "Shop", text = "Prices from 499 to 2,999", shop = true)
        assertEquals(499.0, sort(results("""{"n":1,"shop":{"min":499,"max":2999,"currency":"INR"}}"""), shop)[1]!!.answer.shopMin)
        assertNull(sort(results("""{"n":1,"shop":{"min":49,"max":29},"title":"T"}"""), shop)[1]!!.answer.shopMin)
        assertNull(sort(results("""{"n":1,"shop":{"min":499,"max":2999,"currency":"ZZZ"}}"""), shop)[1]!!.answer.shopCurrency)
    }

    @Test
    fun deepNestingIsRefusedBeforeAnyParserSeesIt() {
        val deep = "[".repeat(5_000) + "]".repeat(5_000)
        assertTrue(sort("""{"results":[{"n":1,"title":"A","x":$deep}]}""", item(1)).isEmpty())
        assertTrue(sort("{".repeat(20_000), item(1)).isEmpty())
        assertTrue(sort("x".repeat(200_000), item(1)).isEmpty())
        assertEquals("A", sort("""{"results":[{"n":1,"title":"A","x":[[[[1]]]]}]}""", item(1))[1]!!.answer.title)
    }

    @Test
    fun manyBracesBeforeTheAnswerAreNotScannedForever() {
        val noise = "{ ".repeat(10) + "} "
        assertTrue(sort(noise.repeat(50) + results("""{"n":1,"title":"Late"}"""), item(1)).isEmpty())
    }

    @Test
    fun creatorHandleIsAWholeWordOfAtLeastTwoCharactersAndTitlesHaveNoHostPaths() {
        val page = item(1, title = "Chef", text = "by chef.ana.official and Mo", creator = true)
        assertNull(sort(results("""{"n":1,"creator":{"handle":"chef.ana"},"title":"T"}"""), page)[1]!!.answer.creatorHandle)
        assertEquals("chef.ana.official", sort(results("""{"n":1,"creator":{"handle":"chef.ana.official"}}"""), page)[1]!!.answer.creatorHandle)
        assertNull(sort(results("""{"n":1,"creator":{"handle":"M"},"title":"T"}"""), item(1, text = "M", creator = true))[1]!!.answer.creatorHandle)
        assertNull(sort(results("""{"n":1,"title":"evil.test/login now","folders":["Websites/A"]}"""), item(1))[1]!!.answer.title)
        assertEquals("Next.js guide", sort(results("""{"n":1,"title":"Next.js guide"}"""), item(1))[1]!!.answer.title)
    }

    @Test
    fun titlesAreCutByCodePointsAndTheNumberMustBeASmallWholeNumber() {
        val emoji = "\uD83D\uDE00".repeat(100)
        val title = sort(results("""{"n":1,"title":"$emoji"}"""), item(1))[1]!!.answer.title!!
        assertEquals(80, title.codePointCount(0, title.length))
        assertTrue(sort(results("""{"n":4294967297,"title":"A"}""", """{"n":1.0,"title":"B"}"""), item(1)).isEmpty())
    }

    @Test
    fun onlyTextThatWasActuallySentCountsAsWritten() {
        val filler = (1..400).joinToString("\n") { "filler line $it" }
        val late = item(1, category = LinkCategory.PRODUCT, title = "K", text = "$filler\nPrice ₹777")
        val answer = results("""{"n":1,"price":"₹777","title":"K"}""")
        // alone the text is cut at 1,500 characters, so a price after the cut was never shown
        assertNull(sort(answer, late)[1]!!.answer.price)
        val early = item(1, category = LinkCategory.PRODUCT, title = "K", text = "Price ₹777\n$filler")
        assertEquals("₹777", sort(answer, early)[1]!!.answer.price)
        // in a batch of 20 each link gets 600 characters: a price at character 900 was not sent
        val mid = item(1, category = LinkCategory.PRODUCT, title = "K", text = "x".repeat(40).let { l -> (1..30).joinToString("\n") { l } } + "\nPrice ₹777")
        val batch = (listOf(mid) + (2L..20L).map { item(it) })
        assertNull(AiAnswerCheck.check(AiJob.SORT, answer, batch, emptyList())[1]?.answer?.price)
        assertEquals("₹777", AiAnswerCheck.check(AiJob.SORT, answer, listOf(mid), emptyList())[1]!!.answer.price)
    }
}
