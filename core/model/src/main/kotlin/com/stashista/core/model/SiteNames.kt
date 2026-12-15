package com.stashista.core.model

import java.util.Locale

/**
 * The name shown for a site (PLAN section 7): "amazon.co.in" → "Amazon", "shop.myshopify.com" → "Shop".
 * Display only. Folders keep `Websites/<domain>`. Received links, files and the browser's address bar show the real
 * host instead, because any site can call itself "paypal.example".
 */
object SiteNames {

    private val PREFIXES = listOf("www.", "m.", "mobile.")
    private val IPV4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    /** Short hosts whose registrable name says nothing. */
    private val SHORT_HOSTS = mapOf(
        "youtu.be" to "YouTube", "t.me" to "Telegram", "wa.me" to "WhatsApp", "t.co" to "X", "fb.me" to "Facebook",
        "instagr.am" to "Instagram", "redd.it" to "Reddit", "pin.it" to "Pinterest", "a.co" to "Amazon",
    )

    /** Registrable name → brand spelling. Started from v1.2 `KNOWN_SITE_NAMES` (Classifier.kt:109-118). */
    private val BRANDS = mapOf(
        "youtube" to "YouTube", "instagram" to "Instagram", "facebook" to "Facebook", "twitter" to "X", "x" to "X",
        "tiktok" to "TikTok", "reddit" to "Reddit", "pinterest" to "Pinterest", "linkedin" to "LinkedIn",
        "wikipedia" to "Wikipedia", "medium" to "Medium", "amazon" to "Amazon", "amzn" to "Amazon", "flipkart" to "Flipkart",
        "myntra" to "Myntra", "ajio" to "AJIO", "meesho" to "Meesho", "nykaa" to "Nykaa", "ebay" to "eBay", "etsy" to "Etsy",
        "walmart" to "Walmart", "target" to "Target", "bestbuy" to "Best Buy", "aliexpress" to "AliExpress", "temu" to "Temu",
        "shein" to "SHEIN", "github" to "GitHub", "stackoverflow" to "Stack Overflow", "quora" to "Quora", "imdb" to "IMDb",
        "netflix" to "Netflix", "spotify" to "Spotify", "google" to "Google", "threads" to "Threads",
        "snapchat" to "Snapchat", "discord" to "Discord", "telegram" to "Telegram", "whatsapp" to "WhatsApp", "bbc" to "BBC",
        "cnn" to "CNN", "ikea" to "IKEA", "zara" to "Zara", "hm" to "H&M", "nike" to "Nike", "adidas" to "adidas",
        "decathlon" to "Decathlon", "uniqlo" to "UNIQLO", "croma" to "Croma", "snapdeal" to "Snapdeal",
        "tatacliq" to "Tata CLiQ", "reliancedigital" to "Reliance Digital",
    )

    /** Hosting services where the sub-domain is the site. `blogspot.*` is handled separately (any country). */
    private val HOSTING = listOf("myshopify.com", "wordpress.com", "github.io", "substack.com", "tumblr.com", "wixsite.com")

    private val SECOND_LEVEL = setOf("co", "com", "org", "net", "gov", "ac", "edu", "ne", "or")

    fun nameOf(domain: String): String {
        val host = clean(domain)
        if (host.isEmpty() || host == "localhost" || IPV4.matches(host) || host.contains(':')) return host
        SHORT_HOSTS[host]?.let { return it }
        val labels = host.split('.').filter { it.isNotEmpty() }
        hostedName(host, labels)?.let { return capitalize(it) }
        val base = registrableBase(labels)
        return BRANDS[base.filter { it.isLetterOrDigit() }] ?: capitalize(base)
    }

    /** The domains in [domains] whose name is also used by a different site in the same list: show the domain too. */
    fun ambiguous(domains: Collection<String>): Set<String> {
        val sitesByName = domains.groupBy { nameOf(it) }.mapValues { (_, same) -> same.map(::clean).toSet() }
        return domains.filter { (sitesByName[nameOf(it)]?.size ?: 0) > 1 }.toSet()
    }

    private fun clean(domain: String): String {
        var h = domain.trim().lowercase(Locale.ROOT).trimEnd('.')
        for (prefix in PREFIXES) {
            if (h.startsWith(prefix) && h.substring(prefix.length).contains('.')) h = h.substring(prefix.length)
        }
        return h
    }

    private fun hostedName(host: String, labels: List<String>): String? {
        val blogspot = labels.indexOf("blogspot")
        if (blogspot > 0) return labels[blogspot - 1]
        val service = HOSTING.firstOrNull { host.endsWith(".$it") } ?: return null
        return labels[labels.size - service.count { it == '.' } - 2]
    }

    /** v1.2 `registrableBase` (Classifier.kt:445-457): "amazon" for "amazon.co.in", "youtube" for "music.youtube.com". */
    private fun registrableBase(labels: List<String>): String = when {
        labels.isEmpty() -> ""
        labels.size == 1 -> labels[0]
        labels.size >= 3 && labels[labels.size - 2] in SECOND_LEVEL && labels.last().length == 2 -> labels[labels.size - 3]
        else -> labels[labels.size - 2]
    }

    /** First letter large, also after "-". `xn--` names stay as they are, never turned into look-alike letters. */
    private fun capitalize(name: String): String =
        if (name.startsWith("xn--")) name else name.split('-').joinToString("-") { it.replaceFirstChar { c -> c.titlecase(Locale.ROOT) } }
}
