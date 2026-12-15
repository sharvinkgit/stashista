package com.stashista.core.domain

import com.stashista.core.domain.SitePrices.Platform
import com.stashista.core.domain.net.LocalSites
import com.stashista.core.domain.net.page
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.RangeSource
import com.stashista.core.model.SitePriceRange
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakeSitePriceRepository
import com.stashista.core.model.fake.fakeLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY G12 to G14, F16, FIX-05: shop price ranges. Network parts run against local servers; pages are hostile data. */
class SitePriceTest {
    private val sites = LocalSites()
    private val links = FakeLinkRepository()
    private val repo = FakeSitePriceRepository()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val clock = 5_000_000_000L
    private val shops = SitePrices(scope, sites.client(), links, repo, HostThrottle(0), { clock }, { sites.httpsUrl("").removeSuffix("/") })

    @After
    fun close() {
        scope.cancel()
        sites.close()
    }

    private fun json(body: String) = page(body, "application/json")

    private fun range(domain: String, min: Double, max: Double, cur: String? = "₹", source: RangeSource = RangeSource.SHOPIFY, approx: Boolean = false, at: Long = 10) =
        SitePriceRange(domain, min, max, cur, source, approx, at)

    private suspend fun saved(path: String, domain: String, price: String?, category: LinkCategory = LinkCategory.PRODUCT) {
        val url = "https://$domain$path"
        links.save(fakeLink(url, "Item", "Shopping/Products", category).copy(canonicalKey = CanonicalKeys.keyOf(url), domain = domain, price = price))
    }

    // Parsing

    @Test
    fun shopifyRangeIsTheLowestAndHighestVariantPrice() {
        val body = """{"products":[{"variants":[{"price":"499.00"},{"price":"1299.00"}]},{"variants":[{"price":"0.00"},{"price":"99"}]}]}"""
        assertEquals(SitePrices.Range(99.0, 1299.0, "₹"), SitePrices.parseShopifyProducts(body, "₹"))
        assertNull(SitePrices.parseShopifyProducts("""{"products":[{"variants":[{"price":"0"}]}]}""", "₹"))
        assertNull(SitePrices.parseShopifyProducts("not json", "₹"))
    }

    @Test
    fun aFullListOf250ProductsIsMarkedAsASample() {
        val product = """{"variants":[{"price":"10"}]}"""
        val body = """{"products":[${List(250) { product }.joinToString(",")}]}"""
        assertTrue(SitePrices.parseShopifyProducts(body, null)!!.sampled)
    }

    @Test
    fun wooPricesAreInMinorUnits() {
        val body = """[{"prices":{"price":"49900","currency_code":"INR","currency_minor_unit":2,"price_range":null}}]"""
        assertEquals(499.0 to "INR", SitePrices.parseWooPrice(body, highest = false))
        val ranged = """[{"prices":{"currency_prefix":"$","currency_minor_unit":0,"price_range":{"min_amount":"15","max_amount":"90"}}}]"""
        assertEquals(90.0 to "$", SitePrices.parseWooPrice(ranged, highest = true))
        assertNull(SitePrices.parseWooPrice("{}", highest = true))
    }

    @Test
    fun jsonLdGivesAggregateOfferThenPriceRangeTextThenSeveralOffers() {
        fun ld(json: String) = """<script type="application/ld+json">$json</script>"""
        assertEquals(
            SitePrices.Range(10.0, 90.0, "$"),
            SitePrices.parseJsonLdRange(ld("""{"@type":"AggregateOffer","lowPrice":"10","highPrice":"90","priceCurrency":"USD"}""")),
        )
        assertEquals(
            SitePrices.Range(200.0, 5000.0, "₹"),
            SitePrices.parseJsonLdRange(ld("""{"@type":"Store","priceRange":"₹200 - ₹5000"}""")),
        )
        assertNull(SitePrices.parseJsonLdRange(ld("""{"@type":"Store","priceRange":"$$"}""")))
        assertEquals(
            SitePrices.Range(5.0, 20.0, "$"),
            SitePrices.parseJsonLdRange(ld("""[{"@type":"Offer","price":"5","priceCurrency":"USD"},{"@type":"Offer","price":"20","priceCurrency":"USD"}]""")),
        )
        assertNull(SitePrices.parseJsonLdRange(ld("""{"@type":"Offer","price":"5"}"""))) // one offer is not a range
    }

    @Test
    fun aHostileDeeplyNestedAnswerIsIgnoredNotACrash() {
        val deep = "[".repeat(50_000) + "]".repeat(50_000)
        assertNull(SitePrices.parseShopifyProducts(deep, null))
        assertNull(SitePrices.parseWooPrice(deep, true))
        assertNull(SitePrices.parseJsonLdRange("""<script type="application/ld+json">$deep</script>"""))
    }

    @Test
    fun thePlatformIsRecognisedFromThePage() {
        assertEquals(Platform.SHOPIFY, SitePrices.detectPlatform("""<script src="https://cdn.shopify.com/s/x.js"></script>"""))
        assertEquals(Platform.WOOCOMMERCE, SitePrices.detectPlatform("""<link href="/wp-content/plugins/woocommerce/a.css">"""))
        assertEquals(Platform.OTHER, SitePrices.detectPlatform("<html></html>"))
    }

    // Saved products, marketplaces and merging

    @Test
    fun savedProductsGiveARangeWithTheMostUsedCurrency() = runTest {
        saved("/a", "www.shop.example", "₹100")
        saved("/b", "shop.example", "₹250")
        saved("/c", "shop.example", "$5")
        saved("/d", "shop.example", null)
        saved("/e", "shop.example", "₹9999", LinkCategory.WEBSITE) // not a product
        val r = SitePrices.localRanges(links.observeAll().first())
        assertEquals(setOf("shop.example"), r.keys) // with and without www. are one shop
        assertEquals(listOf(100.0, 250.0, "₹"), r.getValue("shop.example").let { listOf(it.min, it.max, it.currency) })
        assertEquals(RangeSource.LOCAL, r.getValue("shop.example").source)
    }

    @Test
    fun aRemoteRangeIsWidenedBySavedProductsOfTheSameCurrency() {
        val local = range("shop.example", 50.0, 700.0, source = RangeSource.LOCAL, at = 0)
        val merged = SitePrices.merge(local, range("shop.example", 99.0, 15_000.0))!!
        assertEquals(listOf(50.0, 15_000.0, RangeSource.SHOPIFY), listOf(merged.min, merged.max, merged.source))
        assertEquals(local, SitePrices.merge(local, null))
        assertEquals(range("shop.example", 99.0, 15_000.0), SitePrices.merge(null, range("shop.example", 99.0, 15_000.0)))
    }

    @Test
    fun anApproximateRangeInAnotherCurrencyDoesNotReplaceSavedProducts() {
        val local = range("shop.example", 5.0, 9.0, "$", RangeSource.LOCAL)
        assertEquals(local, SitePrices.merge(local, range("shop.example", 100.0, 900.0, "₹", approx = true)))
        assertEquals(100.0, SitePrices.merge(local, range("shop.example", 100.0, 900.0, "₹"))!!.min)
    }

    @Test
    fun aMarketplaceKeepsOnlyTheRangeOfSavedProducts() {
        assertTrue(SitePrices.isMarketplace("www.amazon.in"))
        assertTrue(SitePrices.isMarketplace("shop.myntra.com"))
        assertFalse(SitePrices.isMarketplace("shop.example"))
        val local = range("amazon.in", 10.0, 20.0, source = RangeSource.LOCAL)
        assertEquals(local, SitePrices.merge(local, range("amazon.in", 1.0, 99_999.0)))
    }

    @Test
    fun theRangesFlowCombinesSavedProductsAndTheCache() = runTest {
        saved("/a", "shop.example", "₹300")
        repo.put(range("shop.example", 99.0, 15_000.0))
        val merged = shops.ranges.first().getValue("shop.example")
        assertEquals(listOf(99.0, 15_000.0), listOf(merged.min, merged.max))
        assertEquals(0, sites.https.requestCount) // reading ranges never touches the network
    }

    // Reading a shop

    private val shopifyHome = """<html><script>var Shopify = {}; Shopify.shop = "x"; Shopify.currency = {"active":"INR","rate":"1.0"};</script></html>"""

    @Test
    fun aShopifyShopGivesItsRangeFromProductsJson() = runTest {
        sites.https.enqueue(page(shopifyHome))
        sites.https.enqueue(json("""{"products":[{"variants":[{"price":"99.00"},{"price":"15000.00"}]}]}"""))
        shops.refreshDomain("shop.example")
        assertEquals(range("shop.example", 99.0, 15_000.0, at = clock), repo.observeAll().first().getValue("shop.example"))
        sites.https.takeRequest()
        assertEquals("/products.json?limit=250", sites.https.takeRequest().url.let { it.encodedPath + "?" + it.encodedQuery })
    }

    @Test
    fun aCustomDomainShopifyShopIsRecognisedByItsHeaderAlone() = runTest {
        assertEquals(Platform.SHOPIFY, SitePrices.detectPlatform("<html></html>", mapOf("x-shopid" to "123")))
        sites.https.enqueue(MockResponse.Builder().code(200).setHeader("Content-Type", "text/html").setHeader("X-ShopId", "123").body("<html><p>No clues</p></html>").build())
        sites.https.enqueue(json("""{"products":[{"variants":[{"price":"10"},{"price":"30"}]}]}"""))
        shops.refreshDomain("shop.example")
        val r = repo.observeAll().first().getValue("shop.example")
        assertEquals(listOf(10.0, 30.0, RangeSource.SHOPIFY), listOf(r.min, r.max, r.source))
    }

    @Test
    fun aWooShopGivesItsRangeFromTwoStoreApiCalls() = runTest {
        sites.https.enqueue(page("""<html><body class="woocommerce-page"></body></html>"""))
        sites.https.enqueue(json("""[{"prices":{"price":"19900","currency_code":"INR","currency_minor_unit":2}}]"""))
        sites.https.enqueue(json("""[{"prices":{"price":"259900","currency_code":"INR","currency_minor_unit":2}}]"""))
        shops.refreshDomain("shop.example")
        val r = repo.observeAll().first().getValue("shop.example")
        assertEquals(listOf(199.0, 2599.0, RangeSource.WOOCOMMERCE), listOf(r.min, r.max, r.source))
    }

    @Test
    fun otherShopsFallBackToJsonLdOnTheHomePage() = runTest {
        sites.https.enqueue(page("""<html><script type="application/ld+json">{"@type":"AggregateOffer","lowPrice":"5","highPrice":"40","priceCurrency":"USD"}</script></html>"""))
        shops.refreshDomain("shop.example")
        val r = repo.observeAll().first().getValue("shop.example")
        assertEquals(listOf(5.0, 40.0, RangeSource.JSONLD, "$"), listOf(r.min, r.max, r.source, r.currency))
        assertEquals(1, sites.https.requestCount)
    }

    @Test
    fun aShopWithNoRangeAndAnUnreadableShopBothWaitBeforeTheNextTry() = runTest {
        sites.https.enqueue(page("<html><p>Hello</p></html>"))
        shops.refreshDomain("shop.example")
        assertTrue(repo.observeAll().first().isEmpty())
        assertFalse(repo.isDue("shop.example", clock + 1000)) // wait a day
        assertTrue(repo.isDue("shop.example", clock + 25 * 3_600_000L))

        sites.https.enqueue(MockResponse.Builder().code(503).build())
        shops.refreshDomain("other.example")
        assertFalse(repo.isDue("other.example", clock + 1000))
    }

    @Test
    fun aHostThatAnswers429IsLeftAloneForAnHour() = runTest {
        sites.https.enqueue(page(shopifyHome))
        sites.https.enqueue(MockResponse.Builder().code(429).setHeader("Content-Type", "application/json").body("{}").build())
        shops.refreshDomain("shop.example")
        assertFalse(repo.isDue("shop.example", clock + 1000))
        val asked = sites.https.requestCount
        shops.refreshDomain("shop.example") // the host rests: nothing is requested
        assertEquals(asked, sites.https.requestCount)
    }

    @Test
    fun refreshingInTheBackgroundSkipsMarketplacesSocialSitesAndNonShops() = runTest {
        sites.https.enqueue(page("""<html><script type="application/ld+json">{"@type":"AggregateOffer","lowPrice":"1","highPrice":"2","priceCurrency":"USD"}</script></html>"""))
        shops.refreshSoon(listOf("www.amazon.in", "instagram.com", "localhost", "shop.example"))
        repo.observeAll().first { it.isNotEmpty() }
        assertEquals(1, sites.https.requestCount)
        assertNotNull(repo.observeAll().first()["shop.example"])
    }
}
