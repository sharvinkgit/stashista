package com.stashista.core.domain

import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.UrlUtils
import java.util.Locale

/**
 * Rule-based link classification (PARITY C01, C02, D02). Ported from v1.2 `Classifier`; title and description cleaning
 * moved to [TitleCleaner].
 *
 * Hard rules: social links are always [LinkCategory.SOCIAL] (never products) and URLs that point directly at an image
 * are never products.
 */
object Classifier {

    /** Host labels of major shopping sites (matched against any label of the host). */
    private val SHOPPING_LABELS = setOf(
        "amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "nykaafashion", "ebay",
        "etsy", "walmart", "target", "bestbuy", "aliexpress", "temu", "shein", "snapdeal",
        "tatacliq", "croma", "reliancedigital", "ikea", "zara", "hm", "nike", "adidas",
        "decathlon", "uniqlo", "jiomart", "bigbasket", "firstcry", "lenskart", "pepperfry",
        "urbanladder", "asos", "costco", "homedepot", "lowes", "newegg", "wayfair", "macys",
        "nordstrom", "sephora", "ulta", "mercadolibre", "lazada", "shopee", "rakuten",
        "zalando", "argos", "currys", "johnlewis", "boat-lifestyle", "puma", "levi",
        "bewakoof", "souledstore", "purplle", "mamaearth", "vijaysales", "swiggy", "blinkit",
        "zeptonow", "shopclues", "limeroad", "libas", "biba", "westside", "trendyol",
        "otto", "kohls", "gap", "oldnavy", "hollisterco", "abercrombie", "underarmour",
        "newbalance", "reebok", "skechers", "samsclub", "overstock", "chewy", "zappos",
        "bhphotovideo", "microcenter", "dell", "lenovo", "oneplus", "mi", "noise",
    )

    /** Short-link hosts used by shopping apps' share buttons (virtually always products). */
    private val PRODUCT_SHORT_HOSTS = setOf(
        "amzn.to", "amzn.eu", "amzn.in", "amzn.asia", "amzn.com", "a.co", "fkrt.it", "fkrt.cc",
        "fkrt.co", "fkrt.to", "myntr.it", "ajiio.in", "msho.in",
    )

    /** Sites that use "/product(s)/" paths for things that are not purchasable items. */
    private val NEVER_PRODUCT_HOSTS = listOf(
        "github.com", "gitlab.com", "producthunt.com", "stackoverflow.com", "stackexchange.com",
        "wikipedia.org", "medium.com", "atlassian.com", "notion.so", "figma.com",
    )

    /** First path segments that indicate a listing / search / account page, not an item. */
    private val LISTING_FIRST_SEGMENTS = setOf(
        "s", "search", "searches", "b", "browse", "category", "categories", "c", "cat",
        "collections", "deals", "offers", "sale", "stores", "store", "brand", "brands",
        "cart", "checkout", "account", "login", "signin", "sign-in", "register", "wishlist",
        "help", "customer-service", "orders", "your-orders", "gift-cards", "giftcards",
    )

    private val ASIN_REGEX = Regex("""(?:^|/)(?:dp|gp/product|gp/aw/d|exec/obidos/asin|o/asin)/[a-z0-9]{10}(?:/|$)""")
    private val TARGET_REGEX = Regex("""/-/a-\d+""")
    private val SHEIN_REGEX = Regex("""-p-\d{5,}""")
    private val TEMU_REGEX = Regex("""-g-\d{6,}\.html$""")
    private val ZARA_REGEX = Regex("""-p\d{6,}\.html$""")
    private val HM_REGEX = Regex("""productpage\.\d+\.html$""")
    private val TATACLIQ_REGEX = Regex("""/p-mp\d+""")
    private val DECATHLON_REGEX = Regex("""/r-p-\d+""")
    private val ADIDAS_REGEX = Regex("""/[a-z0-9]{6}\.html$""")
    private val ALIEXPRESS_ITEM_REGEX = Regex("""/item/\d+\.html$""")
    private val SLUG_LIKE_REGEX = Regex("""[-_\d]""")

    // ---------------------------------------------------------------------------------------
    // Classification
    // ---------------------------------------------------------------------------------------

    /**
     * SOCIAL for social hosts (beats everything); otherwise PRODUCT when a price was found,
     * the URL strongly looks like a product page, or the AI says so; else WEBSITE. Direct
     * image URLs are never products. Price / AI signals are ignored for obvious listing
     * pages (home page, search results, categories).
     */
    fun classify(url: String, scrapedPrice: String?, aiSaysProduct: Boolean?): LinkCategory {
        if (UrlUtils.socialAppFor(url) != null) return LinkCategory.SOCIAL
        if (UrlUtils.isImageUrl(url)) return LinkCategory.WEBSITE
        if (looksLikeProductUrl(url)) return LinkCategory.PRODUCT
        val listing = looksLikeListingPage(url)
        if (!listing && !scrapedPrice.isNullOrBlank()) return LinkCategory.PRODUCT
        if (!listing && aiSaysProduct == true) return LinkCategory.PRODUCT
        return LinkCategory.WEBSITE
    }

    /** False for social links and direct images, which can never be products. */
    fun canBeProduct(url: String): Boolean =
        UrlUtils.socialAppFor(url) == null && !UrlUtils.isImageUrl(url)

    /** True when the host belongs to a major shopping site (any path). */
    fun isShoppingHost(url: String): Boolean {
        val host = UrlUtils.hostOf(url) ?: return false
        if (host in PRODUCT_SHORT_HOSTS) return true
        if (UrlUtils.hostMatches(host, "apple.com")) return false
        return host.split('.').any { it in SHOPPING_LABELS }
    }

    /** Strict product URL detection (path patterns of known stores, Shopify, query ids). */
    fun looksLikeProductUrl(url: String): Boolean {
        if (!canBeProduct(url)) return false
        val http = UrlUtils.parseHttpUrl(url) ?: return false
        val host = http.host.lowercase(Locale.ROOT)
        if (host in PRODUCT_SHORT_HOSTS) return true
        if (NEVER_PRODUCT_HOSTS.any { UrlUtils.hostMatches(host, it) }) return false

        val segs = http.pathSegments.filter { it.isNotEmpty() }.map { it.lowercase(Locale.ROOT) }
        val path = "/" + segs.joinToString("/")
        val query = http.queryParameterNames.map { it.lowercase(Locale.ROOT) }.toSet()

        // Strong patterns valid on any host.
        if (ASIN_REGEX.containsMatchIn(path)) return true
        if (query.any { it == "productid" || it == "product_id" || it == "skuid" || it == "sku" }) {
            return true
        }
        val labels = host.split('.')
        val shopping = labels.any { it in SHOPPING_LABELS }
        if (hasSlugAfter(segs, "products", requireSlug = !shopping && "variant" !in query)) return true
        if (hasSlugAfter(segs, "product", requireSlug = !shopping)) return true
        if (labels.contains("etsy") && hasSlugAfter(segs, "listing", requireSlug = false)) return true
        if (UrlUtils.hostMatches(host, "apple.com")) {
            val shopIndex = segs.indexOf("shop")
            if (shopIndex >= 0) {
                val next = segs.getOrNull(shopIndex + 1) ?: return false
                return next.startsWith("buy-") || next == "product"
            }
            return false
        }
        if (!shopping) return false

        // Shopping host specific patterns.
        if (labels.contains("amazon")) return false // only /dp/ & /gp/product/ (checked above)
        if (hasSlugAfter(segs, "p", requireSlug = false)) return true // flipkart, meesho, ajio, nykaa, target, croma, ikea…
        if (hasSlugAfter(segs, "pd", requireSlug = false)) return true // bigbasket
        if (hasSlugAfter(segs, "itm", requireSlug = false)) return true // ebay
        if (hasSlugAfter(segs, "ip", requireSlug = false)) return true // walmart
        if (hasSlugAfter(segs, "item", requireSlug = false)) return true // aliexpress & others
        if (hasSlugAfter(segs, "buy", requireSlug = false)) return true
        if (segs.size >= 2 && segs.last() == "buy") return true // myntra …/<id>/buy
        val shopIndex = segs.indexOf("shop")
        if (shopIndex >= 0 && segs.size - shopIndex >= 3) return true // /shop/<cat>/<slug>
        if (segs.lastOrNull()?.endsWith(".p") == true) return true // bestbuy …/<sku>.p
        if (query.contains("pid")) return true // flipkart & co.
        if (TARGET_REGEX.containsMatchIn(path)) return true
        if (ALIEXPRESS_ITEM_REGEX.containsMatchIn(path)) return true
        if (labels.contains("shein") && SHEIN_REGEX.containsMatchIn(path)) return true
        if (labels.contains("temu") && TEMU_REGEX.containsMatchIn(path)) return true
        if (labels.contains("zara") && ZARA_REGEX.containsMatchIn(path)) return true
        if (labels.contains("hm") && HM_REGEX.containsMatchIn(path)) return true
        if (labels.contains("tatacliq") && TATACLIQ_REGEX.containsMatchIn(path)) return true
        if (labels.contains("decathlon") && DECATHLON_REGEX.containsMatchIn(path)) return true
        if (labels.contains("adidas") && ADIDAS_REGEX.containsMatchIn(path)) return true
        if (labels.contains("nike") && segs.size >= 3 && segs[0] == "t") return true
        if (labels.contains("nike") && segs.size >= 4 && segs[1] == "t") return true // /in/t/<slug>/<style>
        return false
    }

    /** "/<marker>/<next>" exists; when [requireSlug] the next segment must look like a slug/id. */
    private fun hasSlugAfter(segs: List<String>, marker: String, requireSlug: Boolean): Boolean {
        var index = segs.indexOf(marker)
        while (index >= 0) {
            val next = segs.getOrNull(index + 1)
            if (next != null && next.isNotBlank() && (!requireSlug || SLUG_LIKE_REGEX.containsMatchIn(next))) {
                return true
            }
            val rest = segs.subList(index + 1, segs.size)
            val nextIndex = rest.indexOf(marker)
            index = if (nextIndex >= 0) index + 1 + nextIndex else -1
        }
        return false
    }

    /** Home pages, search results, category / account pages. */
    private fun looksLikeListingPage(url: String): Boolean {
        val http = UrlUtils.parseHttpUrl(url) ?: return false
        val segs = http.pathSegments.filter { it.isNotEmpty() }.map { it.lowercase(Locale.ROOT) }
        if (segs.isEmpty()) return true
        if (segs[0] in LISTING_FIRST_SEGMENTS) return true
        if (segs.size >= 2 && segs[0] == "gp" && segs[1] == "browse") return true
        if (segs.any { it == "search" || it == "search.html" || it == "s" && segs.size == 1 }) return true
        return false
    }

    /** PRODUCT → "Shopping/Products"; SOCIAL → "Social/<App>" (reels → "Social/Instagram/Reels");
     *  WEBSITE → "Websites/<domain>". */
    fun defaultFolder(category: LinkCategory, url: String): String = when (category) {
        LinkCategory.PRODUCT -> FolderNormalizer.SHOPPING_PRODUCTS
        LinkCategory.SOCIAL -> {
            val app = UrlUtils.socialAppFor(url)
            when {
                app == null -> FolderNormalizer.ROOT_SOCIAL
                UrlUtils.isInstagramReel(url) -> FolderNormalizer.INSTAGRAM_REELS
                else -> FolderNormalizer.normalizePath("${FolderNormalizer.ROOT_SOCIAL}/$app")
                    .ifBlank { FolderNormalizer.ROOT_SOCIAL }
            }
        }
        LinkCategory.WEBSITE -> {
            val domain = UrlUtils.domainOf(url)
            if (domain.isBlank()) {
                FolderNormalizer.ROOT_WEBSITES
            } else {
                FolderNormalizer.normalizePath("${FolderNormalizer.ROOT_WEBSITES}/$domain")
                    .ifBlank { FolderNormalizer.ROOT_WEBSITES }
            }
        }
    }
}
