package com.stashista.core.model.shelf

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.SiteNames
import com.stashista.core.model.UrlUtils

object Shelves {
    // REDESIGN 1: WhatsApp, Telegram, Discord and LinkedIn are websites.
    private val VIDEO_APPS = setOf("YouTube", "Instagram", "Pinterest", "Facebook", "TikTok", "X", "Threads", "Reddit", "Snapchat")

    /** Null = an ordered product: it is in no list. */
    fun of(link: LinkItem): Shelf? = when {
        link.isOrder -> null
        link.kind != LinkKind.LINK -> Shelf.OTHERS
        link.category == LinkCategory.PRODUCT -> Shelf.SHOPPING
        videoApp(link) != null -> Shelf.VIDEOS
        else -> Shelf.OTHERS
    }

    /** The source chip: app, shop, or type name. */
    fun sourceOf(link: LinkItem): String = when (link.kind) {
        LinkKind.MAP -> "Maps"
        LinkKind.PHONE -> "Phone numbers"
        LinkKind.EMAIL -> "Emails"
        LinkKind.FILE -> "Files"
        LinkKind.LINK ->
            if (link.category == LinkCategory.PRODUCT) SiteNames.nameOf(link.domain) else videoApp(link) ?: "Websites"
    }

    internal fun videoApp(link: LinkItem): String? =
        if (link.category != LinkCategory.SOCIAL) null
        else (link.socialApp ?: UrlUtils.socialAppFor(link.url))?.takeIf { it in VIDEO_APPS }
}
