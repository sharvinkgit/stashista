package com.stashista.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** PHASE4_DESIGN 3: the allow-list for one link. */
class SharedLinksTest {

    private val product = LinkItem(
        id = 42,
        url = "https://shop.example/p/1?utm_source=x&id=7",
        canonicalKey = "shop.example/p/1?id=7",
        title = "Red shoes",
        description = "Size 8",
        imageUrl = "https://cdn.shop.example/1.jpg",
        faviconUrl = "https://shop.example/favicon.ico",
        domain = "www.myntra.com",
        category = LinkCategory.PRODUCT,
        folderPath = "Products/Shoes",
        tags = listOf(
            LinkTag("Gifts", TagSource.USER, 1),
            LinkTag("products/shoes", TagSource.AI, 2),
        ),
        socialApp = null,
        creatorId = "instagram:asha.k",
        price = "₹1,299",
        originalPrice = "₹1,999.50",
        priceApprox = true,
        soldOut = true,
        createdAt = 100,
        updatedAt = 200,
    )

    @Test
    fun everyFieldComesFromItsSource() {
        assertEquals(
            SharedLink(
                url = "https://shop.example/p/1?id=7",
                title = "Red shoes",
                description = "Size 8",
                category = LinkCategory.PRODUCT,
                folders = listOf("Products/Shoes", "Gifts"),
                siteName = SiteNames.nameOf("www.myntra.com"),
                price = SharedPrice(now = "1299", was = "1999.5", currency = "₹", sold = true, approx = true),
                creator = SharedCreator("instagram", "asha.k"),
                imageUrl = "https://cdn.shop.example/1.jpg",
            ),
            SharedLinks.from(product),
        )
    }

    @Test
    fun privateStateDoesNotChangeWhatIsShared() {
        val busy = product.copy(
            id = 7, canonicalKey = "other", faviconUrl = null, inCart = true, isOrder = true, orderedAt = 5,
            categoryLocked = true, titleLocked = true, userSorted = true, aiSortedAt = 9, createdAt = 1, updatedAt = 2,
            socialApp = "Instagram", isImage = true,
        )
        assertEquals(SharedLinks.from(product), SharedLinks.from(busy))
    }

    @Test
    fun priceOnlyForProductsWithAnAmount() {
        assertNull(SharedLinks.from(product.copy(category = LinkCategory.WEBSITE)).price)
        assertNull(SharedLinks.from(product.copy(price = "Sold out")).price)
        assertNull(SharedLinks.from(product.copy(price = null)).price)
        assertNull(SharedLinks.from(product.copy(originalPrice = null)).price?.was)
    }

    @Test
    fun creatorAndPictureNeedValidValues() {
        assertNull(SharedLinks.from(product.copy(creatorId = "nohandle")).creator)
        assertNull(SharedLinks.from(product.copy(creatorId = "instagram:")).creator)
        assertEquals(SharedCreator("x", "a:b"), SharedLinks.from(product.copy(creatorId = "x:a:b")).creator)
        assertNull(SharedLinks.from(product.copy(imageUrl = "javascript:alert(1)")).imageUrl)
        assertNull(SharedLinks.from(product.copy(imageUrl = "https://u@cdn.example/1.jpg")).imageUrl)
        assertNull(SharedLinks.from(product.copy(imageUrl = null)).imageUrl)
    }

    @Test
    fun onlyWebLinksCanBeShared() {
        for (web in listOf("https://a.example/", "http://a.example/x", "https://me@a.example/")) assertEquals(true, SharedLinks.canShare(product.copy(url = web)), web)
        for (other in listOf("tel:+10000000000", "mailto:a@b.example", "geo:0,0?q=x", "kept:ab", "")) assertEquals(false, SharedLinks.canShare(product.copy(url = other)), other)
    }

    @Test
    fun currencyCodes() {
        assertEquals(listOf("INR", "USD", "CAD", "AED", null), listOf("₹", "usd", "C$", "AED", "??").map(PriceText::codeOf))
    }
}
