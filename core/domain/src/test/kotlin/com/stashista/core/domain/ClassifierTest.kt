package com.stashista.core.domain

import com.stashista.core.model.LinkCategory
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PARITY C01, C02, D02. */
class ClassifierTest {

    private fun classify(url: String, price: String? = null, ai: Boolean? = null) = Classifier.classify(url, price, ai)

    @Test
    fun socialBeatsEverythingAndIsNeverAProduct() {
        assertEquals(LinkCategory.SOCIAL, classify("https://www.instagram.com/reel/abc123/", price = "₹10", ai = true))
        assertEquals(LinkCategory.SOCIAL, classify("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertFalse(Classifier.canBeProduct("https://x.com/someone/status/1"))
    }

    @Test
    fun imagesAreNeverProducts() {
        assertEquals(LinkCategory.WEBSITE, classify("https://cdn.example/shop/mug.jpg", price = "₹10", ai = true))
        assertFalse(Classifier.canBeProduct("https://cdn.example/a.png"))
    }

    @Test
    fun productUrlsOfKnownShops() {
        assertEquals(LinkCategory.PRODUCT, classify("https://www.amazon.in/Some-Thing/dp/B0ABCDEFGH?ref=x"))
        assertEquals(LinkCategory.PRODUCT, classify("https://www.flipkart.com/phone/p/itm123?pid=MOB1"))
        assertEquals(LinkCategory.PRODUCT, classify("https://amzn.to/3abc"))
        assertEquals(LinkCategory.PRODUCT, classify("https://tea.example/products/green-tea-100g"))
        assertEquals(LinkCategory.PRODUCT, classify("https://www.myntra.com/shirts/roadster/shirt/123/buy"))
    }

    @Test
    fun productWordInThePathOfOtherSitesIsNotEnough() {
        assertEquals(LinkCategory.WEBSITE, classify("https://github.com/org/products/readme"))
        assertEquals(LinkCategory.WEBSITE, classify("https://blog.example/products/overview"))
        assertEquals(LinkCategory.WEBSITE, classify("https://www.amazon.in/gp/help/customer/display.html"))
    }

    @Test
    fun aPriceOrAiMakesAProductExceptOnListingPages() {
        assertEquals(LinkCategory.PRODUCT, classify("https://tiny-shop.example/mug-blue", price = "₹499"))
        assertEquals(LinkCategory.PRODUCT, classify("https://tiny-shop.example/mug-blue", ai = true))
        assertEquals(LinkCategory.WEBSITE, classify("https://tiny-shop.example/mug-blue", ai = false))
        assertEquals(LinkCategory.WEBSITE, classify("https://tiny-shop.example/", price = "₹499", ai = true))
        assertEquals(LinkCategory.WEBSITE, classify("https://tiny-shop.example/search?q=mug", price = "₹499"))
        assertEquals(LinkCategory.WEBSITE, classify("https://tiny-shop.example/category/mugs", ai = true))
    }

    @Test
    fun shoppingHosts() {
        assertTrue(Classifier.isShoppingHost("https://www.flipkart.com/"))
        assertTrue(Classifier.isShoppingHost("https://amzn.to/x"))
        assertFalse(Classifier.isShoppingHost("https://www.apple.com/shop/buy-iphone"))
        assertFalse(Classifier.isShoppingHost("https://example.org"))
    }

    @Test
    fun defaultFolders() {
        assertEquals("Shopping/Products", Classifier.defaultFolder(LinkCategory.PRODUCT, "https://amzn.to/x"))
        assertEquals("Social/Instagram/Reels", Classifier.defaultFolder(LinkCategory.SOCIAL, "https://www.instagram.com/reel/abc/"))
        assertEquals("Social/YouTube", Classifier.defaultFolder(LinkCategory.SOCIAL, "https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("Websites/example.org", Classifier.defaultFolder(LinkCategory.WEBSITE, "https://www.example.org/a/b"))
        assertEquals("Websites", Classifier.defaultFolder(LinkCategory.WEBSITE, ""))
    }
}
