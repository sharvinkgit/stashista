package com.stashista.core.model

/**
 * The one search rule for link lists (PARITY E18). Up to [MAX_WORDS] words; every word must appear (any case) in one
 * of the fields the screen searches:
 * - Home: title, description, domain, URL (F03).
 * - Products: title, description, shop domain (F09). No URL noise.
 * - Websites: site names only (F15): the domain, its [SiteNames] name, and the name in the title (the part before
 *   " - " or " | ", or a title of at most 3 words).
 */
object LinkMatcher {

    enum class Scope { HOME, PRODUCTS, WEBSITES }

    const val MAX_WORDS = 16
    private const val MAX_QUERY = 500
    private val WHITESPACE = Regex("""\s+""")

    /** Build once per query, then test each link. A blank query matches everything. */
    fun of(query: String, scope: Scope): (LinkItem) -> Boolean {
        val words = query.take(MAX_QUERY).trim().split(WHITESPACE).filter { it.isNotEmpty() }.take(MAX_WORDS)
        if (words.isEmpty()) return { true }
        return { link ->
            val fields = fieldsOf(link, scope)
            words.all { word -> fields.any { it.contains(word, ignoreCase = true) } }
        }
    }

    private fun fieldsOf(link: LinkItem, scope: Scope): List<String> = when (scope) {
        Scope.HOME -> listOf(link.title, link.description, link.domain, link.url)
        Scope.PRODUCTS -> listOf(link.title, link.description, link.domain)
        Scope.WEBSITES -> listOf(link.domain, SiteNames.nameOf(link.domain), siteNameInTitle(link.title))
    }

    /** v1.2 WebsitesScreen.kt:77-89: "Nike | Just do it" → "Nike"; a short title is a home page's name. */
    private fun siteNameInTitle(title: String): String {
        val t = title.trim()
        val cut = listOf(t.indexOf(" - "), t.indexOf(" | ")).filter { it >= 0 }.minOrNull()
        if (cut != null) return t.substring(0, cut).trim()
        return if (t.split(' ').count { it.isNotBlank() } <= 3) t else ""
    }
}
