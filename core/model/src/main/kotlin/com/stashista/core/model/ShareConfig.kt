package com.stashista.core.model

import java.util.Locale

/** The user's GitHub Pages site (PHASE4_DESIGN question 1). Changing it breaks every link already sent. */
object ShareConfig {
    const val SITE_HOST = "sharvinkgit.github.io" // lower case
    const val LINK_PREFIX = "https://$SITE_HOST/l#"
    /** False until the page behind [LINK_PREFIX] is online (T6-05): a link sent before that would lead nowhere. */
    const val LINK_PAGE_ONLINE = false
    const val APP_SCHEME = "stashista" // stashista://l/<payload>
    const val MAX_SELECTION_SHARE = 50

    /** True for https://SITE_HOST/l#… (exact host, path "/l", any case in scheme and host). Never for /login or /l/x. */
    fun isOwnLink(url: String): Boolean = payloadOf(url) != null

    /** The payload part of an own link, or null. */
    fun payloadOf(url: String): String? {
        val text = url.trim()
        if (!text.lowercase(Locale.ROOT).startsWith("https://")) return null // parseHttpUrl would add https to a bare host
        val u = UrlUtils.parseHttpUrl(text) ?: return null
        val own = u.scheme == "https" && u.host.equals(SITE_HOST, ignoreCase = true) && u.port == 443 &&
            u.username.isEmpty() && u.password.isEmpty() && u.encodedPath == "/l" && u.encodedQuery == null
        return if (own) u.encodedFragment?.takeIf { it.isNotEmpty() } else null
    }
}
