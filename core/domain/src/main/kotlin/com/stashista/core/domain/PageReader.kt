package com.stashista.core.domain

import com.stashista.core.model.PriceText
import com.stashista.core.model.UrlUtils
import okhttp3.HttpUrl
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeFilter
import org.jsoup.select.NodeTraversor
import java.math.BigDecimal
import java.util.Locale

/** A parsed page plus what is needed for follow-up requests. */
internal class Page(
    val result: ScrapeResult,
    /** Shopify "/products/<handle>.js" endpoint when the page is a Shopify product without a price. */
    val shopifyJs: HttpUrl? = null,
    val shopifyVariant: String? = null,
    val currency: String? = null,
)

/**
 * Reads details out of an HTML document (PARITY G03 to G07), ported from v1.2 `Scraper`. The page is untrusted: nothing
 * in it is run, every loop is bounded, JSON is checked for depth before it is parsed, and regular expressions only see
 * text cut to [MAX_SCRIPT_CHARS]. [Scraper] cleans the strings before they leave the module.
 */
internal object PageReader {

    const val MAX_SCRIPT_CHARS = 600_000
    const val MAX_PAGE_TEXT_CHARS = 4000
    const val MAX_TEXT_SCAN_CHARS = 60_000
    const val MAX_LINE_CHARS = 300
    private const val MAX_JSON_LD_CHARS = 200_000
    private const val MAX_JSON_DEPTH = 64
    val BOT_WALL_TITLES = listOf(
        "just a moment", "attention required", "access denied", "robot check",
        "are you a robot", "captcha", "403 forbidden", "404 not found", "page not found",
        "sorry! something went wrong", "service unavailable", "502 bad gateway",
        "503 service", "request rejected", "pardon our interruption", "security check",
        "verify you are human", "error 404", "not found",
    )

    val JUNK_TITLES = setOf(
        "instagram", "login • instagram", "log in • instagram", "facebook",
        "log into facebook", "log in or sign up to view", "youtube", "- youtube",
        "before you continue to youtube", "before you continue", "x", "twitter", "tiktok",
        "tiktok - make your day", "threads", "amazon.com", "amazon.in", "amazon.co.uk",
        "untitled", "home", "loading...", "redirecting...", "google maps",
    )

    val BAD_IMAGE_HINTS = listOf(
        "logo", "icon", "sprite", "pixel", "spacer", "avatar", "badge", "blank", "placeholder",
        "tracking", "1x1", "transparent", "loader", "loading", "favicon", ".svg", "emoji",
    )

    /** Current-price selectors of common shops, most specific first. */
    val PRICE_SELECTORS = listOf(
        // Amazon
        ".priceToPay .a-offscreen",
        "#corePrice_feature_div .a-price:not(.a-text-price) .a-offscreen",
        "#corePriceDisplay_desktop_feature_div .a-price:not(.a-text-price) .a-offscreen",
        "#corePriceDisplay_desktop_feature_div .a-offscreen",
        "#corePrice_desktop .a-price:not(.a-text-price) .a-offscreen",
        "#corePrice_mobile_feature_div .a-offscreen",
        "#apex_offerDisplay_mobile .a-offscreen",
        "#apex_desktop .a-price:not(.a-text-price) .a-offscreen",
        "#priceblock_dealprice",
        "#priceblock_ourprice",
        "#priceblock_saleprice",
        "#price_inside_buybox",
        "#newBuyBoxPrice",
        "#tp_price_block_total_price_ww .a-offscreen",
        ".a-price:not(.a-text-price) .a-offscreen",
        // Flipkart (2024+ and older class names)
        "div.Nx9bqj.CxhGGd",
        "div.Nx9bqj",
        "div._30jeq3._16Jk6d",
        "div._30jeq3",
        // Myntra
        ".pdp-price strong",
        ".pdp-price",
        // Ajio
        ".prod-sp",
        // Nykaa
        "span.css-1jczs19",
        // Meesho
        "[class*=ProductDescription__PriceRow] h4",
        "[class*=PriceRow] h4",
        // Tata CLiQ, Croma, Snapdeal, Reliance Digital, JioMart
        "[class*=ProductDetailsMainCard__price] h3",
        "#pdp-product-price",
        ".pdp-cur-price",
        "span.payBlkBig",
        ".pdp-final-price",
        ".pdp__offerPrice",
        // Shopify themes
        ".price__sale .price-item--sale",
        ".price__current .price-item--sale",
        ".price-item--sale",
        ".price__regular .price-item--regular",
        "[data-product-price]",
        ".product__price .money",
        ".product-single__price",
        "#ProductPrice",
        "#productPrice",
        ".product__price",
        // WooCommerce
        ".summary .price ins .woocommerce-Price-amount",
        ".summary .price .woocommerce-Price-amount",
        "p.price ins .woocommerce-Price-amount",
        "p.price .woocommerce-Price-amount",
        // Generic "selling price" naming
        "[class*=sellingPrice]",
        "[class*=selling-price]",
        "[class*=finalPrice]",
        "[class*=final-price]",
        "[class*=offerPrice]",
        "[class*=offer-price]",
        "[class*=salePrice]",
        "[class*=sale-price]",
        "[class*=special-price] .price",
    )

    val DATA_PRICE_ATTRS = listOf(
        "data-price", "data-product-price", "data-sale-price", "data-selling-price",
        "data-final-price", "data-current-price",
    )

    /** "offers": { … "price": "1299" … } inside inline JSON. */
    val OFFERS_PRICE_REGEX = Regex(
        """"offers"\s*:\s*[\[{][\s\S]{0,600}?"(?:price|lowPrice)"\s*:\s*"?([0-9][0-9.,]*)"?""",
    )
    val SELLING_PRICE_REGEX = Regex(
        """"(?:sellingPrice|selling_price|finalPrice|final_price|salePrice|sale_price|offerPrice|offer_price|""" +
            """discountedPrice|discounted_price|specialPrice|special_price|priceToPay|currentPrice|current_price)"""" +
            """\s*:\s*(?:\{[^{}]{0,120}?"(?:value|amount|decimalValue)"\s*:\s*)?"?([0-9][0-9.,]*)"?""",
    )
    val CURRENCY_JSON_REGEX = Regex(""""(?:priceCurrency|currencyCode|currency_code|currency)"\s*:\s*"([A-Za-z]{3})"""")
    val SHOPIFY_CURRENCY_REGEX = Regex("""Shopify\.currency\s*=\s*\{\s*"active"\s*:\s*"([A-Za-z]{3})"""")

    /** Visible lines that mention prices / stock go first in [ScrapeResult.pageText]. */
    val PRICE_LINE_REGEX = Regex(
        """(₹|\$|€|£|¥|\b(?:rs\.?|inr|usd|eur|gbp|mrp|price|offer|deal|sale|discount|stock|sold out|unavailable|add to (?:cart|bag|basket)|buy now)\b)""",
        RegexOption.IGNORE_CASE,
    )
    val SKIPPED_TEXT_TAGS = setOf(
        "script", "style", "noscript", "template", "svg", "iframe", "select", "option", "head",
        "input", "textarea", "canvas", "video", "audio", "picture",
    )

    val NEGATIVE_PRICE_HINTS = listOf(
        "old", "strike", "was-", "was_", "mrp", "compare", "original", "list-price",
        "listprice", "list_price", "before", "crossed", "a-text-price", "regular-price--",
        "save", "discount", "saving", "per-unit", "unit-price", "range", "filter", "shipping",
    )
    val POSITIVE_PRICE_HINTS = listOf("sale", "final", "current", "selling", "offer", "now", "actual", "special")

    val SOLD_OUT_PHRASES = listOf(
        "sold out", "out of stock", "currently unavailable", "temporarily unavailable",
        "no longer available", "out-of-stock", "soldout", "not available for purchase",
    )
    val IN_STOCK_BUTTON_PHRASES = listOf(
        "add to cart", "add to bag", "add to basket", "buy now", "add to trolley",
    )

    val HIDDEN_CLASS_REGEX = Regex("""(^|[\s_-])(hidden|hide|d-none|is-hidden|visually-hidden|sr-only)($|[\s_-])""")
    val WHITESPACE_REGEX = Regex("""\s+""")
    val YOUTUBE_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")

    /** MRP / list-price elements of common shops, most specific first. */
    val ORIGINAL_PRICE_SELECTORS = listOf(
        // Amazon
        "#corePriceDisplay_desktop_feature_div .basisPrice .a-offscreen",
        "#corePrice_feature_div .basisPrice .a-offscreen",
        ".basisPrice .a-offscreen",
        "#corePriceDisplay_desktop_feature_div .a-price.a-text-price .a-offscreen",
        "#corePrice_feature_div .a-price.a-text-price .a-offscreen",
        "#corePrice_mobile_feature_div .a-price.a-text-price .a-offscreen",
        "#priceblock_listprice",
        ".priceBlockStrikePriceString",
        // Flipkart (2024+ and older class names)
        "div.yRaY8j",
        "div._3I9_wc",
        // Myntra, Nykaa, Ajio
        ".pdp-mrp s",
        ".pdp-mrp",
        "span.css-17x46n5",
        ".prod-cp",
        // Shopify themes
        ".price__sale .price-item--regular",
        "s.price-item--regular",
        ".price--compare",
        "[data-compare-price]",
        ".compare-price",
        ".product__price--compare",
        ".product-single__price--compare",
        // WooCommerce
        ".summary .price del .woocommerce-Price-amount",
        "p.price del .woocommerce-Price-amount",
        // Generic naming
        "[class*=mrp]",
        "[class*=strike]",
        "[class*=list-price]",
        "[class*=was-price]",
        "[class*=old-price]",
        "[class*=original-price]",
        "[class*=compare-at]",
    )

    /** "mrp": 1999 / "listPrice": {"value": 1999} … inside inline JSON. */
    val ORIGINAL_PRICE_JSON_REGEX = Regex(
        """"(?:mrp|MRP|listPrice|list_price|compareAtPrice|compare_at_price|originalPrice|original_price|""" +
            """strikePrice|strike_price|strikethroughPrice|strikeOffPrice|regularPrice|regular_price|wasPrice|was_price|""" +
            """maxRetailPrice|marked_price|markedPrice)"\s*:\s*(?:\{[^{}]{0,120}?"(?:value|amount|decimalValue)"\s*:\s*)?"?([0-9][0-9.,]*)"?""",
    )

    /** "MRP: ₹1,999", "M.R.P.: Rs. 650", "List Price: $40" in visible text. */
    val ORIGINAL_PRICE_TEXT_REGEX = Regex(
        """(?i)\b(?:m\.?\s?r\.?\s?p\.?|list price|original price|regular price|was)\s*:?\s*(?:\(incl[^)]{0,30}\))?\s*((?:₹|rs\.?|inr|\$|€|£)\s*[0-9][0-9.,]*)""",
    )

    private const val MAX_DURATION_TEXT = 40
    private const val MAX_DURATION_SECONDS = 48 * 3600L
    private val ISO_DURATION_REGEX =
        Regex("""P(?:(\d{1,3})D)?(?:T(?:(\d{1,4})H)?(?:(\d{1,5})M)?(?:(\d{1,6})(?:\.\d{1,6})?S)?)?""", RegexOption.IGNORE_CASE)

    /** Seconds from "213" or ISO 8601 "PT3M33S"; null for anything else, zero or over two days. */
    fun seconds(raw: String?): Int? {
        val text = raw?.trim()?.takeIf { it.length in 1..MAX_DURATION_TEXT } ?: return null
        val total = text.toLongOrNull() ?: ISO_DURATION_REGEX.matchEntire(text)?.let { m ->
            val (d, h, min, s) = m.destructured
            (d.toLongOrNull() ?: 0) * 86_400 + (h.toLongOrNull() ?: 0) * 3_600 + (min.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)
        }
        return total?.takeIf { it in 1..MAX_DURATION_SECONDS }?.toInt()
    }

    fun isGenericTitle(title: String?): Boolean {
        if (title.isNullOrBlank()) return true
        return title.trim().lowercase(Locale.ROOT) in JUNK_TITLES
    }

    /** Result for a page that gave nothing usable. No icon is guessed here (PARITY A24). */
    fun emptyResult(url: HttpUrl): ScrapeResult = ScrapeResult(finalUrl = url.toString())

    // ---------------------------------------------------------------------------------------
    // HTML parsing
    // ---------------------------------------------------------------------------------------

    fun readDocument(doc: Document, finalUrl: HttpUrl, success: Boolean): Page {
        val metas = collectMeta(doc)
        fun meta(vararg keys: String): String? = keys.firstNotNullOfOrNull { metas[it] }

        val jsonLd = parseJsonLd(doc)

        var title = clean(meta("og:title", "twitter:title"))
            ?: if (success) clean(doc.title()) ?: clean(jsonLd.name) ?: clean(doc.selectFirst("h1")?.text()) else null
        var description = clean(meta("og:description", "description", "twitter:description"))
            ?: if (success) clean(jsonLd.description) else null

        val lowerTitle = title?.lowercase(Locale.ROOT)
        val botWall = lowerTitle != null && BOT_WALL_TITLES.any { lowerTitle.startsWith(it) }
        if (botWall) {
            return Page(
                emptyResult(finalUrl).copy(
                    imageUrl = meta("og:image", "twitter:image")?.let { resolve(finalUrl, it) },
                    faviconUrl = findFavicon(doc),
                )
            )
        }
        if (isGenericTitle(title)) {
            title = null
            val lowerDesc = description?.lowercase(Locale.ROOT)
            if (lowerDesc != null && listOf("log in", "login", "log into", "sign up").any { lowerDesc.contains(it) }) {
                description = null
            }
        }

        val imageRaw = meta("og:image:secure_url", "og:image", "og:image:url", "twitter:image", "twitter:image:src")
            ?: doc.selectFirst("link[rel=image_src]")?.attr("href")?.takeIf { it.isNotBlank() }
            ?: meta("image", "thumbnailurl")
            ?: jsonLd.image
        val imageUrl = imageRaw?.let { resolve(finalUrl, it) } ?: firstLargeImage(doc)

        val siteName = clean(meta("og:site_name", "application-name", "twitter:site"))?.removePrefix("@")

        val pageText = if (success) buildPageText(doc) else null
        val scripts = collectScripts(doc)
        val shopify = isShopify(doc, scripts)

        val ogType = meta("og:type")?.lowercase(Locale.ROOT).orEmpty()
        val productContext = jsonLd.isProduct || ogType.contains("product") ||
            metas.containsKey("product:price:amount") || metas.containsKey("og:price:amount") ||
            Classifier.looksLikeProductUrl(finalUrl.toString()) ||
            Classifier.isShoppingHost(finalUrl.toString()) ||
            hasBuyButton(doc)
        val currency = pageCurrency(doc, metas, scripts, pageText, finalUrl.host.lowercase(Locale.ROOT))

        val price = jsonLd.price
            ?: metaPrice(metas)
            ?: itemPropPrice(doc, currency)
            ?: if (productContext) {
                sitePrice(doc, currency)
                    ?: dataAttributePrice(doc, currency, shopify)
                    ?: scriptPrice(scripts, currency)
                    ?: heuristicPrice(doc)
            } else {
                null
            }

        val originalPrice = price?.let {
            originalPriceOf(doc, metas, jsonLd, scripts, pageText, currency, it, shopify)
        }

        val soldOut = when {
            jsonLd.inStock == true -> false
            jsonLd.inStock == false -> true
            else -> metaAvailability(doc, metas) ?: if (productContext || price != null) heuristicSoldOut(doc) else false
        }

        val result = ScrapeResult(
            finalUrl = finalUrl.toString(),
            title = title,
            description = description,
            imageUrl = imageUrl,
            faviconUrl = findFavicon(doc),
            price = price,
            soldOut = soldOut,
            siteName = siteName,
            isImage = false,
            pageText = pageText,
            originalPrice = originalPrice,
            brand = clean(jsonLd.brand ?: meta("product:brand", "og:brand")),
            durationSec = seconds(meta("video:duration", "og:video:duration", "duration")) ?: seconds(jsonLd.duration),
        )
        val shopifyJs = if (shopify && (price == null || originalPrice == null)) shopifyProductJs(finalUrl) else null
        return Page(
            result = result,
            shopifyJs = shopifyJs,
            shopifyVariant = finalUrl.queryParameter("variant")?.takeIf { v -> v.all { it.isDigit() } },
            currency = currency,
        )
    }

    /**
     * Visible text of the page as de-duplicated lines: the main heading, then lines mentioning
     * prices / stock, then everything else; at most [MAX_PAGE_TEXT_CHARS] characters.
     */
    private fun buildPageText(doc: Document): String? {
        val body = doc.body() ?: return null
        val lines = LinkedHashSet<String>()
        val current = StringBuilder()
        var scanned = 0

        fun flush() {
            if (current.isEmpty()) return
            val line = current.toString().replace(WHITESPACE_REGEX, " ").trim()
            current.setLength(0)
            if (line.length >= 2 && line.any { it.isLetterOrDigit() }) lines.add(line.take(MAX_LINE_CHARS))
        }

        NodeTraversor.filter(object : NodeFilter {
            override fun head(node: Node, depth: Int): NodeFilter.FilterResult {
                if (scanned > MAX_TEXT_SCAN_CHARS) return NodeFilter.FilterResult.STOP
                when (node) {
                    is Element -> {
                        val tag = node.normalName()
                        if (tag in SKIPPED_TEXT_TAGS || isSelfHidden(node)) return NodeFilter.FilterResult.SKIP_ENTIRELY
                        if (node.isBlock || tag == "br" || tag == "li" || tag == "td") flush()
                    }
                    is TextNode -> {
                        val text = node.text()
                        if (text.isNotBlank()) {
                            current.append(text).append(' ')
                            scanned += text.length
                        }
                    }
                }
                return NodeFilter.FilterResult.CONTINUE
            }

            override fun tail(node: Node, depth: Int): NodeFilter.FilterResult {
                if (node is Element && (node.isBlock || node.normalName() == "li" || node.normalName() == "td")) flush()
                return NodeFilter.FilterResult.CONTINUE
            }
        }, body)
        flush()
        if (lines.isEmpty()) return null

        val heading = clean(doc.selectFirst("h1")?.text())
        val ordered = LinkedHashSet<String>()
        heading?.let { ordered.add(it.take(MAX_LINE_CHARS)) }
        lines.filter { it.length <= 160 && PRICE_LINE_REGEX.containsMatchIn(it) }.forEach { ordered.add(it) }
        ordered.addAll(lines)

        val out = StringBuilder()
        for (line in ordered) {
            if (out.length + line.length + 1 > MAX_PAGE_TEXT_CHARS) {
                if (out.isEmpty()) out.append(line.take(MAX_PAGE_TEXT_CHARS))
                break
            }
            if (out.isNotEmpty()) out.append('\n')
            out.append(line)
        }
        return out.toString().takeIf { it.isNotBlank() }
    }

    /** Hidden by its own attributes (not by ancestors, which the traversal already skipped). */
    private fun isSelfHidden(el: Element): Boolean {
        if (el.hasAttr("hidden")) return true
        val style = el.attr("style")
        if (style.isNotEmpty()) {
            val compact = style.lowercase(Locale.ROOT).replace(" ", "")
            if (compact.contains("display:none") || compact.contains("visibility:hidden")) return true
        }
        return false
    }

    private fun clean(text: String?): String? {
        if (text == null) return null
        val t = text.replace(WHITESPACE_REGEX, " ").trim()
        return t.takeIf { it.isNotEmpty() }
    }

    /** First non-blank content per meta key (property / name / itemprop), keys lowercase. */
    private fun collectMeta(doc: Document): Map<String, String> {
        val map = HashMap<String, String>()
        for (el in doc.select("meta[content]")) {
            val content = el.attr("content").trim()
            if (content.isEmpty()) continue
            for (attr in arrayOf("property", "name", "itemprop")) {
                val key = el.attr(attr).trim().lowercase(Locale.ROOT)
                if (key.isNotEmpty() && !map.containsKey(key)) map[key] = content
            }
        }
        return map
    }

    private fun resolve(base: HttpUrl, ref: String): String? {
        val r = ref.trim()
        if (r.isEmpty() || r.startsWith("data:", ignoreCase = true) || r.startsWith("javascript:", ignoreCase = true)) {
            return null
        }
        return base.resolve(r)?.toString()
    }

    private fun firstLargeImage(doc: Document): String? {
        var fallback: String? = null
        for (img in doc.select("img").take(60)) {
            val src = sequenceOf("src", "data-src", "data-original", "data-lazy-src", "data-old-hires")
                .map { img.absUrl(it) }
                .firstOrNull { it.startsWith("http") } ?: continue
            val lower = src.lowercase(Locale.ROOT)
            if (BAD_IMAGE_HINTS.any { lower.contains(it) }) continue
            val width = leadingInt(img.attr("width"))
            val height = leadingInt(img.attr("height"))
            if ((width != null && width < 200) || (height != null && height < 200)) continue
            if ((width != null && width >= 200) || (height != null && height >= 200)) return src
            if (fallback == null) fallback = src
        }
        return fallback
    }

    private fun leadingInt(value: String): Int? {
        val digits = value.trim().takeWhile { it.isDigit() }
        if (digits.isEmpty() || value.trim().getOrNull(digits.length) == '%') return null
        return digits.take(6).toIntOrNull()
    }

    private fun findFavicon(doc: Document): String? {
        var best: String? = null
        var bestScore = -1
        for (link in doc.select("link[rel][href]")) {
            val rel = link.attr("rel").lowercase(Locale.ROOT)
            if (!rel.contains("icon")) continue
            val href = link.absUrl("href")
            if (!href.startsWith("http")) continue
            val size = link.attr("sizes").lowercase(Locale.ROOT).substringBefore('x').trim().toIntOrNull() ?: 0
            var score = when {
                rel.contains("apple-touch-icon") -> 300
                rel.contains("mask-icon") -> -1
                else -> 100
            }
            if (score < 0) continue
            score += size.coerceAtMost(512) / 4
            if (href.lowercase(Locale.ROOT).endsWith(".svg")) score -= 50
            if (score > bestScore) {
                bestScore = score
                best = href
            }
        }
        return best
    }

    // ---------------------------------------------------------------------------------------
    // JSON-LD (schema.org)
    // ---------------------------------------------------------------------------------------

    private class JsonLdInfo {
        var isProduct = false
        var name: String? = null
        var description: String? = null
        var image: String? = null
        var price: String? = null
        /** true = in stock, false = out of stock, null = unknown. */
        var inStock: Boolean? = null
        /** priceSpecification ListPrice / StrikethroughPrice of the first priced offer. */
        var originalPrice: String? = null
        var brand: String? = null
        var duration: String? = null
    }

    private class OfferInfo(
        val amount: BigDecimal?,
        val currency: String?,
        val availability: String?,
        val listAmount: BigDecimal? = null,
    )

    private fun parseJsonLd(doc: Document): JsonLdInfo {
        val info = JsonLdInfo()
        for (script in doc.select("script[type=application/ld+json]")) {
            val text = script.data().trim()
                .removePrefix("<!--").removeSuffix("-->").trim()
            if (text.isEmpty() || text.length > MAX_JSON_LD_CHARS || nestsTooDeep(text)) continue
            val root = try {
                JSONTokener(text).nextValue()
            } catch (e: JSONException) {
                null
            } ?: continue
            walkJson(root, 0) { obj -> handleJsonLdObject(obj, info) }
            if (info.isProduct && info.price != null) break
        }
        return info
    }

    /** JSONTokener recurses once per bracket; a page full of `[` would end in a StackOverflowError. */
    fun nestsTooDeep(text: String): Boolean {
        var depth = 0
        var inString = false
        var escaped = false
        for (c in text) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
            } else if (c == '"') {
                inString = true
            } else if (c == '[' || c == '{') {
                if (++depth > MAX_JSON_DEPTH) return true
            } else if (c == ']' || c == '}') {
                depth--
            }
        }
        return false
    }

    private fun walkJson(node: Any?, depth: Int, visit: (JSONObject) -> Unit) {
        if (depth > 10 || node == null) return
        when (node) {
            is JSONObject -> {
                visit(node)
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = node.opt(key)
                    if (child is JSONObject || child is JSONArray) walkJson(child, depth + 1, visit)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) walkJson(node.opt(i), depth + 1, visit)
            }
        }
    }

    private fun typesOf(obj: JSONObject): List<String> {
        val raw = obj.opt("@type") ?: return emptyList()
        val list = when (raw) {
            is JSONArray -> (0 until raw.length()).mapNotNull { raw.opt(it) as? String }
            is String -> listOf(raw)
            else -> emptyList()
        }
        return list.map { it.substringAfterLast('/').trim() }
    }

    private fun isProductType(obj: JSONObject): Boolean = typesOf(obj).any {
        it.endsWith("Product", ignoreCase = true) || it.equals("ProductGroup", ignoreCase = true) ||
            it.equals("ProductModel", ignoreCase = true)
    }

    private fun handleJsonLdObject(obj: JSONObject, info: JsonLdInfo) {
        if (info.duration == null && typesOf(obj).any { it.equals("VideoObject", ignoreCase = true) }) {
            info.duration = jsonString(obj, "duration")
        }
        if (!isProductType(obj)) return
        if (info.brand == null) {
            // "brand": "Name", {"name": "Name"} or a list of those; an "@id" alone is not a name.
            val brand = obj.opt("brand").let { if (it is JSONArray) it.opt(0) else it }
            info.brand = if (brand is JSONObject) jsonString(brand, "name") else brand as? String
        }
        val firstProduct = !info.isProduct
        info.isProduct = true
        if (firstProduct) {
            info.name = jsonString(obj, "name")
            info.description = jsonString(obj, "description")
            info.image = jsonImage(obj.opt("image"))
        }
        if (info.price != null) return
        val offers = ArrayList<OfferInfo>()
        collectOffers(obj.opt("offers"), offers, 0)
        if (offers.isEmpty()) return
        val priced = offers.firstOrNull { it.amount != null && it.amount.signum() > 0 }
        if (priced != null) {
            info.price = PriceText.format(priced.amount!!, priced.currency)
            val list = priced.listAmount ?: offers.firstNotNullOfOrNull { it.listAmount }
            if (list != null && list > priced.amount) info.originalPrice = PriceText.format(list, priced.currency)
        }
        val availabilities = offers.mapNotNull { it.availability?.let(::availabilityState) }
        if (availabilities.isNotEmpty()) info.inStock = availabilities.any { it }
    }

    private fun collectOffers(node: Any?, out: MutableList<OfferInfo>, depth: Int) {
        if (node == null || depth > 4) return
        when (node) {
            is JSONArray -> for (i in 0 until node.length()) collectOffers(node.opt(i), out, depth + 1)
            is JSONObject -> {
                val spec = node.optJSONObject("priceSpecification")
                    ?: node.optJSONArray("priceSpecification")?.optJSONObject(0)
                val amount = PriceText.parseAmount(node.opt("price"))
                    ?: PriceText.parseAmount(node.opt("lowPrice"))
                    ?: PriceText.parseAmount(spec?.opt("price"))
                    ?: PriceText.parseAmount(node.opt("highPrice"))
                val currency = jsonString(node, "priceCurrency") ?: spec?.let { jsonString(it, "priceCurrency") }
                val availability = jsonString(node, "availability")
                val listAmount = listPriceOf(node.opt("priceSpecification"))
                if (amount != null || availability != null) out.add(OfferInfo(amount, currency, availability, listAmount))
                // AggregateOffer → nested offers.
                val nested = node.opt("offers")
                if (nested != null) collectOffers(nested, out, depth + 1)
            }
        }
    }

    /** Amount of a priceSpecification entry whose priceType is ListPrice / StrikethroughPrice / SRP / MSRP. */
    private fun listPriceOf(spec: Any?): BigDecimal? {
        val entries = when (spec) {
            is JSONObject -> listOf(spec)
            is JSONArray -> (0 until spec.length()).mapNotNull { spec.optJSONObject(it) }
            else -> return null
        }
        for (entry in entries) {
            val type = jsonString(entry, "priceType")?.substringAfterLast('/')?.lowercase(Locale.ROOT) ?: continue
            if (type.contains("listprice") || type.contains("strikethrough") || type == "srp" || type == "msrp") {
                PriceText.parseAmount(entry.opt("price"))?.takeIf { it.signum() > 0 }?.let { return it }
            }
        }
        return null
    }

    private fun jsonString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return when (val value = obj.opt(key)) {
            is String -> value.trim().takeIf { it.isNotEmpty() }
            is Number -> value.toString()
            is JSONObject -> jsonString(value, "@id") ?: jsonString(value, "name")
            else -> null
        }
    }

    private fun jsonImage(node: Any?): String? = when (node) {
        is String -> node.trim().takeIf { it.isNotEmpty() }
        is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { jsonImage(node.opt(it)) }
        is JSONObject -> jsonString(node, "url") ?: jsonString(node, "contentUrl")
        else -> null
    }

    /** true = in stock, false = out of stock, null = unrecognised. */
    private fun availabilityState(raw: String): Boolean? {
        val v = raw.substringAfterLast('/').lowercase(Locale.ROOT).filter { it.isLetter() }
        return when {
            v.isEmpty() -> null
            v.contains("outofstock") || v.contains("soldout") || v.contains("discontinued") ||
                v == "oos" || v.contains("unavailable") -> false
            v.contains("instock") || v.contains("preorder") || v.contains("presale") ||
                v.contains("limitedavailability") || v.contains("onlineonly") ||
                v.contains("instoreonly") || v == "available" || v.contains("backorder") -> true
            else -> null
        }
    }

    // ---------------------------------------------------------------------------------------
    // Price & availability
    // ---------------------------------------------------------------------------------------

    /** Inline (non JSON-LD) script text, unescaped once, capped at [MAX_SCRIPT_CHARS]. */
    private fun collectScripts(doc: Document): String {
        val sb = StringBuilder()
        for (script in doc.select("script")) {
            val type = script.attr("type").lowercase(Locale.ROOT)
            if (type.contains("ld+json")) continue
            if (type.isNotEmpty() && !type.contains("json") && !type.contains("javascript") && type != "module") continue
            val data = script.data()
            if (data.isBlank()) continue
            sb.append(data).append('\n')
            if (sb.length >= MAX_SCRIPT_CHARS) break
        }
        val text = if (sb.length > MAX_SCRIPT_CHARS) sb.substring(0, MAX_SCRIPT_CHARS) else sb.toString()
        // Next.js / React payloads often embed JSON as escaped strings.
        return text.replace("\\\"", "\"")
    }

    /** Currency of the page (ISO code or symbol) from meta tags, embedded JSON or visible prices. */
    private fun pageCurrency(
        doc: Document,
        metas: Map<String, String>,
        scripts: String,
        visibleText: String?,
        host: String,
    ): String? {
        val fromMeta = metas["product:price:currency"] ?: metas["og:price:currency"]
            ?: metas["product:sale_price:currency"] ?: metas["pricecurrency"]
            ?: doc.selectFirst("[itemprop=priceCurrency]")?.let { it.attr("content").ifBlank { it.text() } }
        fromMeta?.trim()?.takeIf { it.isNotEmpty() && it.length <= 4 }?.let { return it }
        SHOPIFY_CURRENCY_REGEX.find(scripts)?.let { return it.groupValues[1].uppercase(Locale.ROOT) }
        CURRENCY_JSON_REGEX.find(scripts)?.let { return it.groupValues[1].uppercase(Locale.ROOT) }
        visibleText?.let { PriceText.dominantCurrency(it) }?.let { return it }
        return if (host.endsWith(".in")) "INR" else null
    }

    private fun metaPrice(metas: Map<String, String>): String? {
        val pairs = listOf(
            "product:sale_price:amount" to "product:sale_price:currency",
            "product:price:amount" to "product:price:currency",
            "og:price:amount" to "og:price:currency",
            "price" to "pricecurrency",
        )
        for ((amountKey, currencyKey) in pairs) {
            val raw = metas[amountKey] ?: continue
            val currency = metas[currencyKey]
            val amount = PriceText.parseAmount(raw) ?: continue
            PriceText.format(amount, currency ?: PriceText.symbolIn(raw))?.let { return it }
        }
        // Twitter "product" cards: twitter:label1 = "Price", twitter:data1 = "₹1,299".
        for (n in 1..4) {
            val data = metas["twitter:data$n"] ?: continue
            val label = metas["twitter:label$n"]?.lowercase(Locale.ROOT)
            if (label != null && !label.contains("price")) continue
            PriceText.parse(data)?.let { return it }
        }
        return null
    }

    private fun itemPropPrice(doc: Document, currencyHint: String?): String? {
        val currency = doc.selectFirst("[itemprop=priceCurrency]")?.let { it.attr("content").ifBlank { it.text() } }
            ?.trim()?.takeIf { it.isNotEmpty() }
        for (el in doc.select("[itemprop=price], [itemprop=lowPrice]").take(10)) {
            if (isInsideStrikethrough(el) || isHidden(el)) continue
            val raw = el.attr("content").ifBlank { el.text() }.trim()
            if (raw.isEmpty()) continue
            if (currency == null) PriceText.parse(raw)?.let { return it }
            val amount = PriceText.parseAmount(raw) ?: continue
            PriceText.format(amount, currency ?: PriceText.symbolIn(raw) ?: currencyHint)?.let { return it }
        }
        return null
    }

    private fun isInsideStrikethrough(el: Element): Boolean {
        var current: Element? = el
        var depth = 0
        while (current != null && depth < 4) {
            val tag = current.tagName().lowercase(Locale.ROOT)
            if (tag == "del" || tag == "s" || tag == "strike") return true
            current = current.parent()
            depth++
        }
        return false
    }

    /** Known shop layouts (Amazon, Flipkart, Myntra, Ajio, Nykaa, Meesho, Shopify, WooCommerce…). */
    private fun sitePrice(doc: Document, currencyHint: String?): String? {
        for (selector in PRICE_SELECTORS) {
            val elements = try {
                doc.select(selector)
            } catch (e: RuntimeException) {
                continue
            }
            for (el in elements.take(3)) {
                if (isInsideStrikethrough(el) || isHidden(el)) continue
                val text = el.text().trim().ifEmpty { el.attr("content").trim() }
                if (text.isEmpty() || text.length > 60) continue
                PriceText.parse(text, currencyHint)?.let { return it }
            }
        }
        return null
    }

    /** data-price style attributes (Magento finalPrice, theme data-product-price, …). */
    private fun dataAttributePrice(doc: Document, currencyHint: String?, shopify: Boolean): String? {
        doc.selectFirst("[data-price-type=finalPrice][data-price-amount]")?.let { el ->
            val amount = PriceText.parseAmount(el.attr("data-price-amount"))
            if (amount != null) PriceText.format(amount, currencyHint)?.let { return it }
        }
        val elements = doc.select(DATA_PRICE_ATTRS.joinToString(", ") { "[$it]" })
        for (el in elements.take(40)) {
            val hints = (el.className() + " " + el.id()).lowercase(Locale.ROOT)
            if (NEGATIVE_PRICE_HINTS.any { hints.contains(it) }) continue
            if (isInsideStrikethrough(el) || isHidden(el)) continue
            for (attr in DATA_PRICE_ATTRS) {
                val raw = el.attr(attr).trim()
                if (raw.isEmpty()) continue
                PriceText.parse(raw)?.let { return it }
                // Shopify themes store bare integers in cents: the product .js fallback is safer.
                if (shopify && !raw.contains('.')) continue
                if (currencyHint != null) PriceText.parse(raw, currencyHint)?.let { return it }
            }
            val text = el.ownText().trim()
            if (text.isNotEmpty() && text.length <= 40) PriceText.parse(text)?.let { return it }
        }
        return null
    }

    /** Prices embedded as JSON in inline scripts (offers blocks, Next.js / Redux state). */
    private fun scriptPrice(scripts: String, currencyHint: String?): String? {
        if (scripts.isEmpty()) return null
        OFFERS_PRICE_REGEX.find(scripts)?.let { m ->
            val amount = PriceText.parseAmount(m.groupValues[1])
            if (amount != null) {
                val window = scripts.substring(m.range.first, minOf(scripts.length, m.range.first + 900))
                val currency = CURRENCY_JSON_REGEX.find(window)?.groupValues?.get(1) ?: currencyHint
                PriceText.format(amount, currency)?.let { return it }
            }
        }
        if (currencyHint == null) return null
        SELLING_PRICE_REGEX.find(scripts)?.let { m ->
            val amount = PriceText.parseAmount(m.groupValues[1])
            if (amount != null) PriceText.format(amount, currencyHint)?.let { return it }
        }
        return null
    }

    private fun heuristicPrice(doc: Document): String? {
        var best: String? = null
        var bestScore = 0
        val candidates = doc.select("[class*=price], [id*=price], [class*=Price], [id*=Price]")
        for (el in candidates.take(150)) {
            val hints = (el.className() + " " + el.id()).lowercase(Locale.ROOT)
            if (NEGATIVE_PRICE_HINTS.any { hints.contains(it) }) continue
            if (isInsideStrikethrough(el) || isHidden(el)) continue
            val text = el.text().trim()
            if (text.isEmpty() || text.length > 40) continue
            val price = PriceText.parse(text) ?: continue
            val score = if (POSITIVE_PRICE_HINTS.any { hints.contains(it) }) 2 else 1
            if (score > bestScore) {
                best = price
                bestScore = score
                if (score == 2) break
            }
        }
        return best
    }

    internal fun isShopify(doc: Document, scripts: String): Boolean =
        scripts.contains("Shopify.shop") || scripts.contains("ShopifyAnalytics") ||
            scripts.contains("cdn.shopify.com") ||
            doc.selectFirst("meta[name=shopify-digital-wallet], meta[name=shopify-checkout-api-token], link[href*=cdn.shopify.com], script[src*=cdn.shopify.com]") != null

    /** "https://shop/…/products/<handle>" → "https://shop/products/<handle>.js". */
    private fun shopifyProductJs(url: HttpUrl): HttpUrl? {
        val segs = url.pathSegments
        val index = segs.indexOf("products")
        val handle = segs.getOrNull(index + 1)?.takeIf { index >= 0 && it.isNotBlank() }
            ?.removeSuffix(".js")?.removeSuffix(".json") ?: return null
        return url.newBuilder()
            .encodedPath("/")
            .addPathSegment("products")
            .addPathSegment("$handle.js")
            .query(null)
            .fragment(null)
            .build()
    }

    class ShopifyPrice(val price: String?, val compareAt: String?, val available: Boolean?)

    /** Price and compare-at price (from cents) and availability of a Shopify product (or the variant in the URL). */
    fun shopifyPrice(json: JSONObject, variantId: String?, currency: String?): ShopifyPrice {
        val variants = json.optJSONArray("variants")
        var variant: JSONObject? = null
        if (variants != null && variantId != null) {
            for (i in 0 until variants.length()) {
                val v = variants.optJSONObject(i) ?: continue
                if (v.opt("id")?.toString() == variantId) {
                    variant = v
                    break
                }
            }
        }
        val source = variant ?: json
        val cents = PriceText.parseAmount(source.opt("price"))
        val price = cents?.let {
            PriceText.format(it.movePointLeft(2), currency)
        }
        val compare = PriceText.parseAmount(source.opt("compare_at_price"))?.let {
            PriceText.format(it.movePointLeft(2), currency)
        }
        val available = if (source.has("available")) source.optBoolean("available", true) else null
        return ShopifyPrice(price, compare, available)
    }

    /**
     * MRP / list / compare-at price of the main product, only when it is higher than [price]
     * (and not absurdly higher): JSON-LD list price → meta tags → shop selectors → inline JSON →
     * "MRP ₹…" text.
     */
    private fun originalPriceOf(
        doc: Document,
        metas: Map<String, String>,
        jsonLd: JsonLdInfo,
        scripts: String,
        pageText: String?,
        currency: String?,
        price: String,
        shopify: Boolean,
    ): String? {
        fun ok(candidate: String?): String? =
            candidate?.takeIf { PriceText.isHigher(it, price) && !PriceText.isHigher(it, price, factor = 10.0) }

        ok(jsonLd.originalPrice)?.let { return it }
        for ((amountKey, currencyKey) in listOf(
            "product:original_price:amount" to "product:original_price:currency",
            "og:original_price:amount" to "og:original_price:currency",
            "product:compare_at_price:amount" to "product:compare_at_price:currency",
        )) {
            val amount = metas[amountKey]?.let { PriceText.parseAmount(it) } ?: continue
            ok(PriceText.format(amount, metas[currencyKey] ?: currency ?: PriceText.symbolIn(price)))?.let { return it }
        }
        val hint = currency ?: PriceText.symbolIn(price)
        for (selector in ORIGINAL_PRICE_SELECTORS) {
            val elements = try {
                doc.select(selector)
            } catch (e: RuntimeException) {
                continue
            }
            for (el in elements.take(3)) {
                if (isHidden(el)) continue
                val text = el.text().trim().ifEmpty { el.attr("data-compare-price").trim() }
                if (text.isEmpty() || text.length > 60) continue
                ok(PriceText.parse(text, hint))?.let { return it }
            }
        }
        if (scripts.isNotEmpty() && hint != null) {
            for (m in ORIGINAL_PRICE_JSON_REGEX.findAll(scripts).take(5)) {
                val amount = PriceText.parseAmount(m.groupValues[1]) ?: continue
                ok(PriceText.format(amount, hint))?.let { return it }
                // Shopify theme JSON stores cents.
                if (shopify && !m.groupValues[1].contains('.')) ok(PriceText.format(amount.movePointLeft(2), hint))?.let { return it }
            }
        }
        pageText?.let { text ->
            for (m in ORIGINAL_PRICE_TEXT_REGEX.findAll(text).take(5)) {
                ok(PriceText.parse(m.groupValues[1], hint))?.let { return it }
            }
        }
        return null
    }

    /** true = sold out, false = explicitly in stock, null = no availability metadata. */
    private fun metaAvailability(doc: Document, metas: Map<String, String>): Boolean? {
        val raw = metas["og:availability"] ?: metas["product:availability"] ?: metas["availability"]
            ?: doc.selectFirst("link[itemprop=availability]")?.attr("href")?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst("[itemprop=availability]")?.let { it.attr("content").ifBlank { it.attr("href") } }
                ?.takeIf { it.isNotBlank() }
            ?: return null
        val lower = raw.lowercase(Locale.ROOT)
        if (lower.contains("out of stock") || lower.trim() == "oos" || lower.contains("sold out")) return true
        return when (availabilityState(raw)) {
            false -> true
            true -> false
            null -> null
        }
    }

    private fun isHidden(el: Element): Boolean {
        var current: Element? = el
        var depth = 0
        while (current != null && depth < 5) {
            if (current.hasAttr("hidden")) return true
            if (current.attr("aria-hidden") == "true") return true
            val style = current.attr("style").lowercase(Locale.ROOT).replace(" ", "")
            if (style.contains("display:none") || style.contains("visibility:hidden")) return true
            val cls = current.className().lowercase(Locale.ROOT)
            if (HIDDEN_CLASS_REGEX.containsMatchIn(cls)) {
                return true
            }
            current = current.parent()
            depth++
        }
        return false
    }

    private fun buttonText(el: Element): String =
        if (el.tagName().equals("input", ignoreCase = true)) el.attr("value") else el.text()

    private fun isDisabled(el: Element): Boolean =
        el.hasAttr("disabled") || el.attr("aria-disabled") == "true" ||
            el.className().lowercase(Locale.ROOT).contains("disabled")

    private fun hasBuyButton(doc: Document): Boolean {
        for (el in doc.select("button, input[type=submit], a[class*=cart], a[class*=buy]").take(150)) {
            val text = buttonText(el).trim().lowercase(Locale.ROOT)
            if (text.length > 40) continue
            if (IN_STOCK_BUTTON_PHRASES.any { text.contains(it) } && !isDisabled(el) && !isHidden(el)) return true
        }
        return false
    }

    private fun heuristicSoldOut(doc: Document): Boolean {
        if (hasBuyButton(doc)) return false
        val elements = doc.select(
            "[class*=availability], [id*=availability], [class*=stock], [id*=stock], " +
                "[class*=sold], [id*=sold], [class*=buy], [id*=buy], [class*=cart], [id*=cart], " +
                "button, input[type=submit]"
        )
        for (el in elements.take(250)) {
            val text = buttonText(el).trim()
            if (text.isEmpty() || text.length > 80) continue
            val lower = text.lowercase(Locale.ROOT)
            if (SOLD_OUT_PHRASES.any { lower.contains(it) } && !isHidden(el)) return true
        }
        return false
    }
}
