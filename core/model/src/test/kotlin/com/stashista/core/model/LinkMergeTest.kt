package com.stashista.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pins v1.2 `LinkMerge` (reference domain/LinkMerge.kt) and the duplicate merge of `StartupUpgrader` (lines 95-175), PARITY B11, E10, C05. */
class LinkMergeTest {

    private fun link(
        id: Long = 1,
        url: String = "https://shop.example.com/p/1",
        category: LinkCategory = LinkCategory.PRODUCT,
        createdAt: Long = 100,
        updatedAt: Long = 100,
        folderPath: String = "Shopping/Products",
        tags: List<LinkTag> = emptyList(),
        price: String? = null,
        originalPrice: String? = null,
        soldOut: Boolean = false,
        title: String = "Title",
        titleLocked: Boolean = false,
        inCart: Boolean = false,
        isOrder: Boolean = false,
        orderedAt: Long? = null,
        userSorted: Boolean = false,
        categoryLocked: Boolean = false,
        socialApp: String? = null,
        description: String = "",
        imageUrl: String? = null,
        faviconUrl: String? = null,
        creatorId: String? = null,
        aiSortedAt: Long? = null,
        canonicalKey: String = CanonicalKeys.keyOf(url),
        priceApprox: Boolean = false,
        isImage: Boolean = false,
    ) = LinkItem(
        id = id, url = url, canonicalKey = canonicalKey, title = title, description = description, imageUrl = imageUrl, faviconUrl = faviconUrl,
        domain = UrlUtils.domainOf(url), category = category, folderPath = folderPath, tags = tags, socialApp = socialApp, creatorId = creatorId,
        isImage = isImage, price = price, originalPrice = originalPrice, priceApprox = priceApprox, soldOut = soldOut, inCart = inCart,
        isOrder = isOrder, orderedAt = orderedAt, categoryLocked = categoryLocked, titleLocked = titleLocked, userSorted = userSorted,
        aiSortedAt = aiSortedAt, createdAt = createdAt, updatedAt = updatedAt,
    )

    private fun tag(path: String, source: TagSource = TagSource.RULE, at: Long = 1) = LinkTag(path, source, at)

    // ---- threeWay ----

    @Test
    fun nothingChangedMeanwhileTakesTheJobsResult() {
        val base = link(price = null)
        val ours = base.copy(price = "₹1,299", originalPrice = "₹1,999", soldOut = true, description = "new text", imageUrl = "i", title = "Scraped")
        val merged = LinkMerge.threeWay(base, ours, base)
        assertEquals("₹1,299", merged.price)
        assertEquals("₹1,999", merged.originalPrice)
        assertTrue(merged.soldOut)
        assertEquals("new text", merged.description)
        assertEquals("i", merged.imageUrl)
        assertEquals("Scraped", merged.title)
        assertEquals(ours.updatedAt, merged.updatedAt)
    }

    @Test
    fun identityComesFromTheCurrentRow() {
        val base = link()
        val theirs = base.copy(id = 7, url = "https://shop.example.com/p/1?x=1", createdAt = 5, tags = listOf(tag("Shopping/Shoes")))
        val ours = base.copy(title = "Scraped", url = "https://old", createdAt = 99, tags = listOf(tag("Shopping/Other")))
        val merged = LinkMerge.threeWay(base, ours, theirs)
        assertEquals(7, merged.id)
        assertEquals("https://shop.example.com/p/1?x=1", merged.url)
        assertEquals(5, merged.createdAt)
        assertEquals(theirs.tags, merged.tags) // the user's tags always win
    }

    @Test
    fun cartEditDuringSlowWorkIsKept() {
        val base = link(price = "₹100")
        val ours = base.copy(price = "₹120") // price refresh
        val theirs = base.copy(inCart = true) // user added to cart meanwhile
        val merged = LinkMerge.threeWay(base, ours, theirs)
        assertTrue(merged.inCart)
        assertEquals("₹120", merged.price)
    }

    @Test
    fun orderEditDuringSlowWork() {
        val base = link(price = "₹100", inCart = true)
        val theirs = base.copy(inCart = false, isOrder = true, orderedAt = 55)
        val merged = LinkMerge.threeWay(base, base.copy(price = "₹120"), theirs)
        assertTrue(merged.isOrder)
        assertFalse(merged.inCart)
        assertEquals(55L, merged.orderedAt)
    }

    @Test
    fun jobCannotPutALinkInTheCartOnItsOwn() {
        val base = link(price = "₹100")
        val ours = base.copy(inCart = true, isOrder = true, orderedAt = 1)
        val merged = LinkMerge.threeWay(base, ours, base)
        assertFalse(merged.inCart) // an order is never also in the cart
        assertTrue(merged.isOrder)
    }

    @Test
    fun moveDuringSlowWorkWinsAndDropsPrices() {
        val base = link(category = LinkCategory.WEBSITE, folderPath = "Websites/shop.example.com")
        val ours = base.copy(category = LinkCategory.PRODUCT, folderPath = "Shopping/Products", price = "₹100", originalPrice = "₹200", soldOut = true, description = "d")
        val theirs = base.copy(folderPath = "Websites/Mine", userSorted = true, categoryLocked = true)
        val merged = LinkMerge.threeWay(base, ours, theirs)
        assertEquals(LinkCategory.WEBSITE, merged.category)
        assertEquals("Websites/Mine", merged.folderPath)
        assertTrue(merged.userSorted)
        assertTrue(merged.categoryLocked)
        assertNull(merged.price) // not a product: no price, no stock mark, no cart
        assertNull(merged.originalPrice)
        assertFalse(merged.soldOut)
        assertEquals("d", merged.description) // other groups still take the job's result
    }

    @Test
    fun titleEditDuringSlowWorkWins() {
        val base = link(title = "Old")
        val ours = base.copy(title = "Scraped")
        val theirs = base.copy(title = "Mine", titleLocked = true)
        val merged = LinkMerge.threeWay(base, ours, theirs)
        assertEquals("Mine", merged.title)
        assertTrue(merged.titleLocked)
    }

    @Test
    fun lockedTitleStaysLockedEvenIfTheJobDidNotKnow() {
        val base = link(title = "Old", titleLocked = true)
        val ours = base.copy(title = "Scraped", titleLocked = false)
        val merged = LinkMerge.threeWay(base, ours, base)
        assertEquals("Scraped", merged.title) // v1.2: the job decides what it writes; callers keep locked titles out of `ours`
        assertTrue(merged.titleLocked) // locked if either side says so
    }

    @Test
    fun concurrentPriceChangeWinsOverTheJobs() {
        val base = link(price = "₹100")
        val merged = LinkMerge.threeWay(base, base.copy(price = "₹120", soldOut = true), base.copy(price = "₹150", originalPrice = "₹300"))
        assertEquals("₹150", merged.price)
        assertEquals("₹300", merged.originalPrice)
        assertFalse(merged.soldOut) // the group comes from one side only
    }

    @Test
    fun priceMarkFollowsThePriceGroup() {
        // change: new field priceApprox (PLAN section 4.2) belongs to the price group
        val base = link(price = "₹100")
        assertTrue(LinkMerge.threeWay(base, base.copy(price = "₹120", priceApprox = true), base).priceApprox)
        assertFalse(LinkMerge.threeWay(base, base.copy(price = "₹120", priceApprox = true), base.copy(price = "₹150")).priceApprox)
        assertFalse(LinkMerge.threeWay(base, base.copy(priceApprox = true), base.copy(category = LinkCategory.WEBSITE, folderPath = "Websites")).priceApprox)
    }

    @Test
    fun otherFieldsPickTheConcurrentValueOnlyWhenItChanged() {
        val base = link(description = "a", imageUrl = "i0", faviconUrl = "f0", creatorId = null, aiSortedAt = null, isImage = false)
        val ours = base.copy(description = "ours", imageUrl = "i1", faviconUrl = "f1", creatorId = "c1", aiSortedAt = 9, isImage = true, canonicalKey = "k1")
        val theirs = base.copy(description = "theirs", creatorId = "c2")
        val merged = LinkMerge.threeWay(base, ours, theirs)
        assertEquals("theirs", merged.description)
        assertEquals("i1", merged.imageUrl)
        assertEquals("f1", merged.faviconUrl)
        assertEquals("c2", merged.creatorId)
        assertEquals(9L, merged.aiSortedAt)
        assertTrue(merged.isImage)
        assertEquals("k1", merged.canonicalKey)
    }

    @Test
    fun userSortedStaysOnceSet() {
        val base = link(userSorted = true)
        assertTrue(LinkMerge.threeWay(base, base.copy(userSorted = false), base).userSorted)
    }

    // ---- mustStayProduct (C05) ----

    @Test
    fun mustStayProduct_c05() {
        val url = "https://shop.example.com/p/1"
        assertTrue(LinkMerge.mustStayProduct(link(inCart = true), url))
        assertTrue(LinkMerge.mustStayProduct(link(isOrder = true), url))
        assertTrue(LinkMerge.mustStayProduct(link(price = "₹100"), url))
        assertFalse(LinkMerge.mustStayProduct(link(price = "  "), url))
        assertFalse(LinkMerge.mustStayProduct(link(), url))
        assertFalse(LinkMerge.mustStayProduct(link(category = LinkCategory.WEBSITE, price = "₹100"), url))
        assertFalse(LinkMerge.mustStayProduct(link(inCart = true), "https://www.instagram.com/p/abc/")) // social is never a product
        assertFalse(LinkMerge.mustStayProduct(link(inCart = true), "https://example.com/photo.jpg")) // nor an image
    }

    // ---- mergeDuplicates (B11) ----

    @Test
    fun keepsTheOldestRowWhenGivenAGroup() {
        val a = link(id = 3, createdAt = 300, title = "C")
        val b = link(id = 2, createdAt = 100, title = "B")
        val c = link(id = 1, createdAt = 100, title = "A")
        val merged = LinkMerge.mergeDuplicates(listOf(a, b, c))
        assertEquals(1, merged.id) // oldest date, then lowest ID
        assertEquals("A", merged.title)
    }

    @Test
    fun noOthersChangesNothingButFillsAMissingKey() {
        val keep = link(canonicalKey = "")
        assertEquals(keep.copy(canonicalKey = CanonicalKeys.keyOf(keep.url)), LinkMerge.mergeDuplicates(keep, emptyList()))
        val withKey = link()
        assertEquals(withKey, LinkMerge.mergeDuplicates(withKey, emptyList()))
    }

    @Test
    fun websiteRowTakesCartAndPriceFromAProductCopy() {
        val keep = link(id = 1, category = LinkCategory.WEBSITE, folderPath = "Websites/shop.example.com", createdAt = 1)
        val copy = link(id = 2, createdAt = 2, price = "₹100", originalPrice = "₹200", soldOut = true, inCart = true, priceApprox = true)
        val merged = LinkMerge.mergeDuplicates(keep, listOf(copy))
        assertEquals(1, merged.id)
        assertEquals(LinkCategory.PRODUCT, merged.category)
        assertEquals("₹100", merged.price)
        assertEquals("₹200", merged.originalPrice)
        assertTrue(merged.soldOut)
        assertTrue(merged.priceApprox)
        assertTrue(merged.inCart)
        assertEquals("Websites/shop.example.com", merged.folderPath) // the folder of the kept row stays; the copy's folder becomes a tag
        assertEquals(listOf("Shopping/Products"), merged.tags.map { it.folderPath })
    }

    @Test
    fun socialOrImageRowsNeverBecomeProducts() {
        val social = link(id = 1, url = "https://www.instagram.com/p/abc/", category = LinkCategory.SOCIAL, folderPath = "Social/Instagram", socialApp = "Instagram")
        val copy = link(id = 2, url = social.url, price = "₹100", inCart = true)
        assertEquals(LinkCategory.SOCIAL, LinkMerge.mergeDuplicates(social, listOf(copy)).category)
        val image = link(id = 1, url = "https://example.com/a.jpg", category = LinkCategory.WEBSITE, isImage = true)
        assertEquals(LinkCategory.WEBSITE, LinkMerge.mergeDuplicates(image, listOf(copy.copy(url = image.url))).category)
    }

    @Test
    fun keptPriceWinsOverTheCopys() {
        val keep = link(price = "₹100", originalPrice = null, soldOut = false)
        val copy = link(id = 2, price = "₹500", originalPrice = "₹900", soldOut = true)
        val merged = LinkMerge.mergeDuplicates(keep, listOf(copy))
        assertEquals("₹100", merged.price)
        assertNull(merged.originalPrice)
        assertFalse(merged.soldOut)
    }

    @Test
    fun priceIsTakenFromTheFirstPricedCopy() {
        val keep = link()
        val merged = LinkMerge.mergeDuplicates(keep, listOf(link(id = 2), link(id = 3, price = "₹3"), link(id = 4, price = "₹4")))
        assertEquals("₹3", merged.price)
    }

    @Test
    fun ordersBeatCartAndKeepTheEarliestDate() {
        val keep = link(inCart = true, price = "₹1")
        val o1 = link(id = 2, isOrder = true, orderedAt = 500)
        val o2 = link(id = 3, isOrder = true, orderedAt = 300)
        val merged = LinkMerge.mergeDuplicates(keep, listOf(o1, o2))
        assertTrue(merged.isOrder)
        assertFalse(merged.inCart)
        assertEquals(300L, merged.orderedAt)
        val cartOnly = LinkMerge.mergeDuplicates(link(), listOf(link(id = 2, inCart = true)))
        assertTrue(cartOnly.inCart)
        assertFalse(cartOnly.isOrder)
    }

    @Test
    fun nonProductNeverGetsCart() {
        val keep = link(id = 1, url = "https://example.com/page", category = LinkCategory.WEBSITE, folderPath = "Websites/example.com")
        val copy = link(id = 2, url = keep.url, category = LinkCategory.WEBSITE, inCart = true)
        assertFalse(LinkMerge.mergeDuplicates(keep, listOf(copy)).inCart)
    }

    @Test
    fun lockedTitleOfACopyIsKept() {
        val keep = link(title = "Scraped")
        val copy = link(id = 2, title = "Mine", titleLocked = true)
        val merged = LinkMerge.mergeDuplicates(keep, listOf(copy))
        assertEquals("Mine", merged.title)
        assertTrue(merged.titleLocked)
        val keepLocked = link(title = "Kept", titleLocked = true)
        assertEquals("Kept", LinkMerge.mergeDuplicates(keepLocked, listOf(copy)).title)
        val two = LinkMerge.mergeDuplicates(keep, listOf(link(id = 2, title = "First", titleLocked = true), link(id = 3, title = "Second", titleLocked = true)))
        assertEquals("First", two.title)
    }

    @Test
    fun blankFieldsAreFilledFromCopies() {
        val keep = link(description = "", imageUrl = null, faviconUrl = null, creatorId = null)
        val merged = LinkMerge.mergeDuplicates(
            keep,
            listOf(link(id = 2, description = "d2", imageUrl = "i2", faviconUrl = "f2", creatorId = "c2"), link(id = 3, description = "d3", imageUrl = "i3", faviconUrl = "f3", creatorId = "c3")),
        )
        assertEquals("d2", merged.description)
        assertEquals("i2", merged.imageUrl)
        assertEquals("f2", merged.faviconUrl)
        assertEquals("c2", merged.creatorId)
        val full = LinkMerge.mergeDuplicates(link(description = "mine", imageUrl = "i"), listOf(link(id = 2, description = "d2", imageUrl = "i2")))
        assertEquals("mine", full.description)
        assertEquals("i", full.imageUrl)
    }

    @Test
    fun flagsCombine() {
        val merged = LinkMerge.mergeDuplicates(
            link(userSorted = false, categoryLocked = false, aiSortedAt = 5),
            listOf(link(id = 2, userSorted = true, categoryLocked = true, aiSortedAt = 50), link(id = 3, aiSortedAt = 20)),
        )
        assertTrue(merged.userSorted)
        assertTrue(merged.categoryLocked)
        assertEquals(50L, merged.aiSortedAt)
        assertNull(LinkMerge.mergeDuplicates(link(), listOf(link(id = 2))).aiSortedAt)
    }

    @Test
    fun foldersOfCopiesBecomeTagsOfTheKeptRow() {
        val keep = link(folderPath = "Shopping/Products", tags = listOf(tag("Shopping/Shoes", TagSource.USER, 9)))
        val c1 = link(id = 2, folderPath = "shopping/products", tags = listOf(tag("Shopping/Gifts", TagSource.AI, 7), tag("shopping/shoes", TagSource.RULE, 8))) // same folders, other case
        val c2 = link(id = 3, folderPath = "Websites/Mine", userSorted = true, createdAt = 40)
        val c3 = link(id = 4, folderPath = "Websites/Auto", userSorted = false, createdAt = 50)
        val merged = LinkMerge.mergeDuplicates(keep, listOf(c1, c2, c3))
        assertEquals("Shopping/Products", merged.folderPath)
        assertEquals(
            listOf(
                tag("Shopping/Shoes", TagSource.USER, 9), // existing tag untouched
                tag("Shopping/Gifts", TagSource.AI, 7), // a copy's tag keeps its source
                tag("Websites/Mine", TagSource.USER, 40), // main folder of a hand-sorted copy
                tag("Websites/Auto", TagSource.RULE, 50),
            ),
            merged.tags,
        )
    }

    @Test
    fun aTagEqualToTheMainFolderIsNotAdded() {
        val keep = link(folderPath = "Shopping/Products")
        val copy = link(id = 2, folderPath = "Websites/x", tags = listOf(tag("Shopping/Products")))
        assertEquals(listOf("Websites/x"), LinkMerge.mergeDuplicates(keep, listOf(copy)).tags.map { it.folderPath })
    }

    @Test
    fun allFolderPathsHelper() {
        val l = link(folderPath = "A", tags = listOf(tag("a"), tag("B"), tag(""), tag("b")))
        assertEquals(listOf("A", "B"), l.allFolderPaths) // distinct without case, blanks dropped
        assertEquals(listOf("A"), link(folderPath = "A").allFolderPaths)
        assertEquals(emptyList(), link(folderPath = "").allFolderPaths)
    }

    // ---- fields of database version 2 ----

    @Test
    fun newFieldsKeepWhatChangedMeanwhile() {
        val base = link()
        val ours = base.copy(kind = LinkKind.MAP, detail = "page", durationSec = 68, brand = "Page brand", creatorName = "Page name")
        val untouched = LinkMerge.threeWay(base, ours, base)
        assertEquals(ours, untouched) // the job's values apply
        val theirs = base.copy(detail = "mine", favourite = true, brand = "My brand", creatorName = "My name")
        val merged = LinkMerge.threeWay(base, ours, theirs)
        assertEquals(theirs.copy(kind = LinkKind.MAP, durationSec = 68), merged)
    }

    @Test
    fun seenMergesAsTheLaterTimeButNotWatchedMeanwhileWins() {
        val base = link().copy(seenAt = 10)
        assertEquals(30, LinkMerge.threeWay(base, base.copy(seenAt = 20), base.copy(seenAt = 30)).seenAt)
        assertEquals(30, LinkMerge.threeWay(base, base.copy(seenAt = 30), base.copy(seenAt = 20)).seenAt)
        assertNull(LinkMerge.threeWay(base, base, base.copy(seenAt = null)).seenAt)
    }

    @Test
    fun joiningDuplicatesKeepsTheNewFields() {
        val keep = link(id = 1, createdAt = 1).copy(brand = "Kept", seenAt = 5)
        val copy = link(id = 2, createdAt = 2).copy(
            kind = LinkKind.MAP, detail = "1 Test Street", favourite = true, seenAt = 9, durationSec = 68, brand = "Other", creatorName = "Name",
        )
        val merged = LinkMerge.mergeDuplicates(keep, listOf(copy))
        val expected = copy.copy(id = 1, createdAt = 1, brand = "Kept")
        assertEquals(expected, merged)
    }
}
