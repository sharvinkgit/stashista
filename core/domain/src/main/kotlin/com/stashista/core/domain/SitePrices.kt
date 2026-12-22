package com.stashista.core.domain

import com.stashista.core.domain.net.FetchKind
import com.stashista.core.domain.net.FetchResult
import com.stashista.core.domain.net.GuardedHttp
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.PriceText
import com.stashista.core.model.RangeSource
import com.stashista.core.model.SafeLog
import com.stashista.core.model.SitePriceRange
import com.stashista.core.model.SitePriceRepository
import com.stashista.core.model.UrlUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Price ranges (cheapest to most expensive product) of shops (PARITY G12 to G14). Tiers, first success wins:
 * the user's own saved products (live, no network), Shopify `products.json`, the WooCommerce store API, then JSON-LD
 * on the home page. There is no AI tier here (FIX-05): an AI range is only stored as part of sorting a saved shop page.
 * Marketplaces get only the range of saved products.
 *
 * Remote ranges are kept by [SitePriceRepository] (7 days, failures 1, 2, 4, then 7 days). At most [MAX_PER_PASS] shops
 * per call, [PARALLEL] at once, one request per second per host (the shared [HostThrottle]), and a host that answers
 * 429 or 430 rests for an hour. Every page is untrusted: it goes through [GuardedHttp] and is parsed defensively.
 * [baseUrl] says where a shop is read; the default is `https://<domain>`.
 */
class SitePrices(
    private val scope: CoroutineScope,
    private val http: GuardedHttp,
    private val links: LinkRepository,
    private val repo: SitePriceRepository,
    private val throttle: HostThrottle,
    private val now: () -> Long = System::currentTimeMillis,
    private val baseUrl: (String) -> String = { "https://$it" },
) {
    /** A min / max pair in major units; [sampled] when the list was full, so the true range may be wider. */
    data class Range(val min: Double, val max: Double, val currency: String?, val sampled: Boolean = false)

    enum class Platform { SHOPIFY, WOOCOMMERCE, OTHER }

    private val parallel = Semaphore(PARALLEL)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    /** Shop ranges for the Websites tab: saved products plus cached remote ranges. Reads only storage, never the network. */
    val ranges: Flow<Map<String, SitePriceRange>> = combine(
        links.observeAll().map { localRanges(it) }.distinctUntilChanged(),
        repo.observeAll(),
    ) { local, remote ->
        buildMap { for (domain in local.keys + remote.keys) merge(local[domain], remote[domain])?.let { put(domain, it) } }
    }.distinctUntilChanged()

    /** Looks the ranges of [domains] up in the background, without AI. Marketplaces, social sites and resting shops are skipped. */
    fun refreshSoon(domains: Collection<String>) {
        val targets = domains.map(::domainKey)
            .filter { it.contains('.') && !isMarketplace(it) && UrlUtils.socialAppFor("https://$it/") == null }
            .distinct().take(MAX_PER_PASS)
        for (domain in targets) {
            if (!inFlight.add(domain)) continue
            scope.launch {
                try {
                    if (repo.isDue(domain, now())) parallel.withPermit { refreshDomain(domain) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SafeLog.w("prices", "shop range failed")
                    repo.recordFailure(domain, now())
                } finally {
                    inFlight.remove(domain)
                }
            }
        }
    }

    /** One shop, all tiers. Awaitable so tests need no timing. */
    internal suspend fun refreshDomain(domain: String) {
        val home = get(baseUrl(domain) + "/", FetchKind.PAGE)
            ?: if (!domain.startsWith("www.")) get(baseUrl("www.$domain") + "/", FetchKind.PAGE) else null
        if (home == null) return fail(domain)
        val html = String(home.body, Charsets.UTF_8)
        val doc = Jsoup.parse(html, home.finalUrl)
        val base = baseUrl(UrlUtils.hostOf(home.finalUrl) ?: domain)
        val found: Pair<Range, RangeSource>? = when (detectPlatform(html, home.headers)) {
            Platform.SHOPIFY -> shopifyRange(base, doc, html)?.let { it to RangeSource.SHOPIFY }
            Platform.WOOCOMMERCE -> wooRange(base)?.let { it to RangeSource.WOOCOMMERCE }
            Platform.OTHER -> null
        } ?: parseJsonLdRange(doc)?.let { it to RangeSource.JSONLD }
        if (found == null) return fail(domain)
        val (range, source) = found
        val currency = range.currency ?: localCurrency(domain) ?: if (domain.endsWith(".in")) PriceText.displaySymbol("INR") else null
        repo.put(SitePriceRange(domain, range.min, range.max, currency, source, range.sampled, now()))
    }

    private suspend fun fail(domain: String) = repo.recordFailure(domain, now())

    private suspend fun localCurrency(domain: String): String? =
        localRanges(links.observeAll().first().filter { domainKey(it.domain) == domain })[domain]?.currency

    private suspend fun get(url: String, kind: FetchKind): FetchResult.Ok? {
        val host = UrlUtils.hostOf(url) ?: return null
        val result = throttle.run(host) { http.fetch(url, kind) } ?: return null
        val status = when (result) {
            is FetchResult.Ok -> result.status
            is FetchResult.Failed -> result.status
        }
        if (status == 429 || status == 430) throttle.block(host, HOUR_MS)
        return (result as? FetchResult.Ok)?.takeIf { it.status in 200..299 }
    }

    private fun isJson(page: FetchResult.Ok?): Boolean =
        page != null && !page.finalUrl.substringBefore('?').substringAfter("//").contains("/password") &&
            String(page.body, Charsets.UTF_8).trimStart().let { it.startsWith("{") || it.startsWith("[") }

    private suspend fun shopifyRange(base: String, doc: Document, html: String): Range? {
        var currency = SHOPIFY_CURRENCY.find(html)?.groupValues?.get(1)
            ?: doc.selectFirst("meta[property=og:price:currency], meta[property=product:price:currency]")?.attr("content")?.takeIf { it.isNotBlank() }
        val products = get("$base/products.json?limit=250", FetchKind.JSON)?.takeIf(::isJson) ?: return null
        if (currency == null) {
            val meta = get("$base/meta.json", FetchKind.JSON)?.takeIf(::isJson)
            currency = (meta?.let { parseJson(String(it.body, Charsets.UTF_8)) } as? JSONObject)?.optString("currency")?.takeIf { it.isNotBlank() }
        }
        return parseShopifyProducts(String(products.body, Charsets.UTF_8), PriceText.displaySymbol(currency))
    }

    private suspend fun wooRange(base: String): Range? {
        val api = "$base/wp-json/wc/store/v1/products?per_page=1&orderby=price"
        val asc = get("$api&order=asc", FetchKind.JSON)?.takeIf(::isJson) ?: return null
        val low = parseWooPrice(String(asc.body, Charsets.UTF_8), highest = false) ?: return null
        val high = get("$api&order=desc", FetchKind.JSON)?.takeIf(::isJson)?.let { parseWooPrice(String(it.body, Charsets.UTF_8), highest = true) }
        return Range(low.first, maxOf(high?.first ?: low.first, low.first), PriceText.displaySymbol(low.second ?: high?.second))
    }

    companion object {
        const val MAX_PER_PASS = 30
        private const val PARALLEL = 2
        private const val HOUR_MS = 60L * 60 * 1000

        /** Host labels of marketplaces: their range comes from saved products only, and they are never read. */
        val MARKETPLACE_LABELS = setOf(
            "amazon", "flipkart", "myntra", "nykaa", "nykaafashion", "ajio", "meesho", "tatacliq",
            "snapdeal", "ebay", "walmart", "aliexpress", "temu", "shein", "etsy", "jiomart", "bigbasket",
            "shopclues", "croma", "reliancedigital", "target", "bestbuy", "rakuten", "mercadolibre",
            "lazada", "shopee", "zalando", "firstcry", "purplle", "limeroad", "costco",
            "overstock", "wayfair", "newegg", "trendyol", "otto", "kohls", "macys", "nordstrom",
            "zeptonow", "blinkit", "swiggy", "zomato", "ikea",
        )

        private val SHOPIFY_REGEX = Regex("""(?i)cdn\.shopify\.com|Shopify\.(?:shop|theme)\s*=|myshopify\.com|shopify-checkout-api-token""")
        private val WOO_REGEX = Regex("""(?i)wp-content/plugins/woocommerce|woocommerce-page|class="[^"]*\bwoocommerce\b|wc-block|wc/store|content="WooCommerce""")
        private val SHOPIFY_CURRENCY = Regex("""Shopify\.currency\s*=\s*\{\s*"active"\s*:\s*"([A-Za-z]{3})"""")
        private val PRICE_RANGE_TEXT = Regex("""(\d[\d,]*(?:\.\d+)?)\s*(?:-|–|—|to)\s*\D{0,4}?(\d[\d,]*(?:\.\d+)?)""")

        /** "https://www.Shop.example/x" or "shop.example" gives "shop.example": the key ranges are stored and matched by. */
        fun domainKey(raw: String): String {
            val text = raw.trim()
            val url = if (text.contains('/') || text.contains(':')) text else "https://$text"
            return UrlUtils.domainOf(url).lowercase(Locale.ROOT)
        }

        /** True for marketplaces, their subdomains and country domains. */
        fun isMarketplace(domain: String): Boolean = domain.lowercase(Locale.ROOT).split('.').any { it in MARKETPLACE_LABELS }

        fun detectPlatform(html: String, headers: Map<String, String> = emptyMap()): Platform = when {
            "x-shopid" in headers || "x-shopify-stage" in headers -> Platform.SHOPIFY // a custom-domain shop names itself only here (v1.2)
            SHOPIFY_REGEX.containsMatchIn(html) -> Platform.SHOPIFY
            WOO_REGEX.containsMatchIn(html) -> Platform.WOOCOMMERCE
            else -> Platform.OTHER
        }

        /** min / max of the variant prices of a Shopify `products.json` body; [Range.sampled] when it held the full 250. */
        fun parseShopifyProducts(body: String, currency: String?): Range? {
            val products = (parseJson(body) as? JSONObject)?.optJSONArray("products") ?: return null
            var min = Double.MAX_VALUE
            var max = 0.0
            for (i in 0 until products.length()) {
                val variants = products.optJSONObject(i)?.optJSONArray("variants") ?: continue
                for (j in 0 until variants.length()) {
                    val price = PriceText.parseAmount(variants.optJSONObject(j)?.opt("price"))?.toDouble() ?: continue
                    if (price <= 0.0) continue
                    min = minOf(min, price)
                    max = maxOf(max, price)
                }
            }
            return if (max <= 0.0) null else Range(min, max, currency, sampled = products.length() >= 250)
        }

        /** Lowest or highest price of a WooCommerce store API list (minor units turned into major), with its currency. */
        fun parseWooPrice(body: String, highest: Boolean): Pair<Double, String?>? {
            val array = parseJson(body) as? JSONArray ?: return null
            var best: Double? = null
            var currency: String? = null
            for (i in 0 until array.length()) {
                val prices = array.optJSONObject(i)?.optJSONObject("prices") ?: continue
                val minor = prices.optInt("currency_minor_unit", 2).coerceIn(0, 4)
                val range = prices.optJSONObject("price_range")
                val raw = if (range != null) range.opt(if (highest) "max_amount" else "min_amount") else prices.opt("price")
                val value = PriceText.parseAmount(raw)?.movePointLeft(minor)?.toDouble() ?: continue
                if (value <= 0.0) continue
                currency = currency ?: prices.optString("currency_code").takeIf { it.isNotBlank() }
                    ?: prices.optString("currency_prefix").takeIf { it.isNotBlank() }
                best = best?.let { if (highest) maxOf(it, value) else minOf(it, value) } ?: value
            }
            return best?.let { it to currency }
        }

        fun parseJsonLdRange(html: String): Range? = parseJsonLdRange(Jsoup.parse(html))

        /** AggregateOffer low / high, a `priceRange` text ("₹200 - ₹5000"; "$$" is ignored), or two or more offers on the page. */
        private fun parseJsonLdRange(doc: Document): Range? {
            var aggregate: Range? = null
            var textRange: Range? = null
            val offers = ArrayList<Pair<Double, String?>>()
            for (script in doc.select("script[type=application/ld+json]")) {
                val root = parseJson(script.data().trim().removePrefix("<!--").removeSuffix("-->").trim()) ?: continue
                walk(root, 0) { obj ->
                    val types = typesOf(obj)
                    if (types.any { it.equals("AggregateOffer", true) } && aggregate == null) {
                        val lo = PriceText.parseAmount(obj.opt("lowPrice"))?.toDouble()
                        val hi = PriceText.parseAmount(obj.opt("highPrice"))?.toDouble()
                        val cur = obj.optString("priceCurrency").takeIf { it.isNotBlank() }
                        if (lo != null && hi != null && lo > 0 && hi >= lo) aggregate = Range(lo, hi, PriceText.displaySymbol(cur))
                    }
                    val priceRange = obj.optString("priceRange").trim()
                    if (priceRange.isNotEmpty() && textRange == null) {
                        PRICE_RANGE_TEXT.find(priceRange)?.let { m ->
                            val lo = PriceText.parseAmount(m.groupValues[1])?.toDouble()
                            val hi = PriceText.parseAmount(m.groupValues[2])?.toDouble()
                            if (lo != null && hi != null && lo > 0 && hi >= lo) {
                                textRange = Range(lo, hi, PriceText.symbolIn(priceRange)?.let { PriceText.displaySymbol(it) })
                            }
                        }
                    }
                    if (types.any { it.equals("Offer", true) }) {
                        val price = PriceText.parseAmount(obj.opt("price"))?.toDouble()
                        if (price != null && price > 0) {
                            offers += price to PriceText.displaySymbol(obj.optString("priceCurrency").takeIf { it.isNotBlank() })
                        }
                    }
                }
            }
            aggregate?.let { return it }
            textRange?.let { return it }
            if (offers.size >= 2) {
                val currency = offers.groupingBy { it.second }.eachCount().maxByOrNull { it.value }?.key
                val same = offers.filter { it.second == currency }.map { it.first }
                if (same.size >= 2) return Range(same.min(), same.max(), currency)
            }
            return null
        }

        /** A stranger's JSON: too deep or broken gives null, never a crash. */
        private fun parseJson(text: String): Any? {
            if (text.isBlank() || PageReader.nestsTooDeep(text)) return null
            return try {
                JSONTokener(text).nextValue()
            } catch (e: JSONException) {
                null
            }
        }

        private fun walk(node: Any?, depth: Int, visit: (JSONObject) -> Unit) {
            if (depth > 10 || node == null) return
            when (node) {
                is JSONObject -> {
                    visit(node)
                    for (key in node.keys()) {
                        val child = node.opt(key)
                        if (child is JSONObject || child is JSONArray) walk(child, depth + 1, visit)
                    }
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i), depth + 1, visit)
            }
        }

        private fun typesOf(obj: JSONObject): List<String> = when (val raw = obj.opt("@type")) {
            is String -> listOf(raw.substringAfterLast('/'))
            is JSONArray -> (0 until raw.length()).mapNotNull { (raw.opt(it) as? String)?.substringAfterLast('/') }
            else -> emptyList()
        }

        /** Ranges from the saved products of each shop (most used currency only), keyed by [domainKey]. */
        fun localRanges(all: List<LinkItem>): Map<String, SitePriceRange> {
            val byDomain = HashMap<String, MutableList<Pair<Double, String?>>>()
            for (link in all) {
                if (link.category != LinkCategory.PRODUCT || !link.mayBeRead()) continue
                val amount = PriceText.amountOf(link.price)?.takeIf { it > 0.0 } ?: continue
                val domain = domainKey(link.domain.ifBlank { link.url })
                if (domain.isBlank()) continue
                byDomain.getOrPut(domain) { ArrayList() }.add(amount to PriceText.currencyOf(link.price))
            }
            return byDomain.mapValues { (domain, prices) ->
                val currency = prices.groupingBy { it.second }.eachCount().maxByOrNull { it.value }!!.key
                val amounts = prices.filter { it.second == currency }.map { it.first }
                SitePriceRange(domain, amounts.min(), amounts.max(), currency, RangeSource.LOCAL, false, 0)
            }
        }

        /** One range per shop: the remote range widened by saved products of the same currency. Marketplaces keep only [local]. */
        fun merge(local: SitePriceRange?, remote: SitePriceRange?): SitePriceRange? {
            val domain = (local ?: remote)?.domain ?: return null
            if (isMarketplace(domain) || remote == null || remote.source == RangeSource.LOCAL) return local
            if (local == null) return remote
            if (!local.currency.equals(remote.currency, ignoreCase = true)) return if (remote.approximate) local else remote
            return remote.copy(
                min = minOf(local.min, remote.min),
                max = maxOf(local.max, remote.max),
                updatedAt = maxOf(local.updatedAt, remote.updatedAt),
            )
        }
    }
}
