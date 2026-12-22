package com.stashista.core.domain

import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkMerge
import com.stashista.core.model.LinkPeek
import com.stashista.core.model.PriceText
import com.stashista.core.model.UrlUtils
import com.stashista.core.model.shelf.Detected
import com.stashista.core.model.shelf.SmartInput
import java.util.Locale

internal const val MAPS_FOLDER = "Maps"

/** MAP for a web map link, else LINK. [url] must be a web address. */
internal fun webKind(url: String): LinkKind =
    if ((SmartInput.detect(url).singleOrNull() as? Detected.Link)?.kind == LinkKind.MAP) LinkKind.MAP else LinkKind.LINK

/**
 * The one test before a page is read or anything about it is sent to AI. Phone numbers, emails, street addresses and
 * files never pass.
 */
internal fun LinkItem.mayBeRead(): Boolean = kind == LinkKind.LINK || kind == LinkKind.MAP && url.startsWith("https://")

/** Rules that turn a read page into a link row (v1.2 `LinkProcessor`, without AI). Pure. */
internal object LinkDetails {
    const val MAX_USER_TITLE = 200
    private val WHITESPACE = Regex("""\s+""")
    private val FILE_NAME_SEPARATORS = Regex("""[-_+]+""")

    /** The user's own title: whitespace folded, at most 200 characters, ignored when it looks like an address (PARITY A14). */
    fun cleanUserTitle(raw: String?): String? = raw
        ?.replace(WHITESPACE, " ")?.trim()
        ?.takeIf { it.isNotEmpty() && !looksLikeUrl(it) }
        ?.take(MAX_USER_TITLE)

    private fun looksLikeUrl(text: String): Boolean {
        val t = text.lowercase(Locale.ROOT)
        return t.startsWith("http://") || t.startsWith("https://") || t.startsWith("www.")
    }

    /** A new link. [page] is null when nothing could be read; the address alone then gives a title. [folderPath] is the user's choice. */
    fun fresh(url: String, page: ScrapeResult?, userTitle: String?, folderPath: String?, now: Long, isMap: Boolean = false): LinkItem {
        val domain = UrlUtils.domainOf(url)
        val social = UrlUtils.socialAppFor(url)
        val isImage = page?.isImage == true || UrlUtils.isImageUrl(url)
        val map = isMap || webKind(url) == LinkKind.MAP
        val price = if (isImage || map) null else page?.price
        val category = if (map) LinkCategory.WEBSITE else Classifier.classify(url, price, null)
        val product = category == LinkCategory.PRODUCT
        return LinkItem(
            url = url,
            canonicalKey = CanonicalKeys.keyOf(url),
            title = userTitle ?: if (map) mapTitle(page, url, domain) else fallbackTitle(page, url, domain, social, isImage),
            kind = if (map) LinkKind.MAP else LinkKind.LINK,
            description = TitleCleaner.shortDescription(page?.description),
            imageUrl = if (isImage) url else page?.imageUrl,
            faviconUrl = page?.faviconUrl,
            domain = domain,
            category = category,
            folderPath = folderPath ?: if (map) MAPS_FOLDER else Classifier.defaultFolder(category, url),
            socialApp = social.takeIf { category == LinkCategory.SOCIAL },
            isImage = isImage,
            price = price.takeIf { product },
            originalPrice = pageOriginal(page, price).takeIf { product },
            soldOut = product && page?.soldOut == true,
            brand = page?.brand.takeIf { product },
            durationSec = page?.durationSec,
            userSorted = folderPath != null,
            createdAt = now,
            updatedAt = now,
        )
    }

    /**
     * [link] with the details of a page read now (PARITY E12): details are refreshed, the folder only changes when the type
     * changed and the user never placed the link, the title only when it is a placeholder, a stored price stays when the
     * page shows none. The caller merges the result with [LinkMerge.threeWay].
     */
    fun refreshed(link: LinkItem, page: ScrapeResult, now: Long): LinkItem {
        val url = link.url
        val social = UrlUtils.socialAppFor(url)
        val isImage = link.isImage || page.isImage
        val pagePrice = if (isImage) null else page.price
        var category = if (link.kind == LinkKind.MAP) link.category else Classifier.classify(url, pagePrice ?: link.price, null)
        val lockHolds = link.categoryLocked &&
            !(link.category == LinkCategory.PRODUCT && !Classifier.canBeProduct(url)) &&
            !(social != null && link.category != LinkCategory.SOCIAL)
        if (lockHolds) category = link.category
        if (category != LinkCategory.PRODUCT && LinkMerge.mustStayProduct(link, url)) category = LinkCategory.PRODUCT
        val product = category == LinkCategory.PRODUCT
        val title = when {
            link.titleLocked -> link.title
            link.title.isBlank() || link.title == link.domain || isPlaceholder(link.title) ->
                fallbackTitle(page, url, link.domain, social, isImage)
            else -> link.title
        }
        return link.copy(
            title = title,
            description = link.description.ifBlank { TitleCleaner.shortDescription(page.description) },
            imageUrl = if (isImage) url else page.imageUrl ?: link.imageUrl,
            faviconUrl = page.faviconUrl ?: link.faviconUrl,
            category = category,
            folderPath = if (category != link.category && !link.userSorted) Classifier.defaultFolder(category, url) else link.folderPath,
            socialApp = social.takeIf { category == LinkCategory.SOCIAL },
            isImage = isImage,
            price = if (product) pagePrice ?: link.price else null,
            originalPrice = if (!product) null else if (pagePrice != null) pageOriginal(page, pagePrice) else link.originalPrice,
            brand = link.brand ?: page.brand.takeIf { product },
            durationSec = page.durationSec ?: link.durationSec,
            soldOut = product && (if (pagePrice != null || page.soldOut) page.soldOut else link.soldOut),
            priceApprox = product && pagePrice == null && link.priceApprox,
            inCart = product && link.inCart,
            updatedAt = now,
        )
    }

    private fun pageOriginal(page: ScrapeResult?, price: String?): String? {
        val original = page?.originalPrice ?: return null
        return original.takeIf { price != null && PriceText.isHigher(original, price) }
    }

    private fun mapTitle(page: ScrapeResult?, url: String, domain: String): String =
        TitleCleaner.shortTitle(page?.title, domain).takeIf { !page?.title.isNullOrBlank() && it.isNotBlank() }
            ?: SmartInput.nameFrom(url).ifEmpty { page?.finalUrl?.let(SmartInput::nameFrom).orEmpty() }.ifEmpty { "Map" }

    /** What [page] can fill in before Save is tapped; null = not found. */
    fun peek(url: String, page: ScrapeResult): LinkPeek {
        val link = fresh(url, page, userTitle = null, folderPath = null, now = 0)
        val named = !page.title.isNullOrBlank() || link.isImage || link.kind == LinkKind.MAP
        return LinkPeek(
            title = link.title.takeIf { named },
            imageUrl = link.imageUrl,
            creatorName = page.authorName,
            price = link.price,
            brand = link.brand,
            durationSec = link.durationSec,
        )
    }

    /** Titles for pages without one (PARITY A23). */
    fun fallbackTitle(page: ScrapeResult?, url: String, domain: String, social: String?, isImage: Boolean): String {
        if (isImage) {
            val name = UrlUtils.parseHttpUrl(url)?.pathSegments?.lastOrNull { it.isNotBlank() }
                ?.substringBeforeLast('.')
                ?.replace(FILE_NAME_SEPARATORS, " ")?.trim()
                ?.takeIf { it.length in 3..60 && it.any(Char::isLetter) }
            return TitleCleaner.shortTitle(name ?: "Image from $domain", domain)
        }
        val raw = page?.title?.takeIf { it.isNotBlank() }
        if (raw == null && social != null) {
            return when {
                UrlUtils.isInstagramReel(url) -> "Instagram reel"
                UrlUtils.isInstagramPostOrStory(url) -> "Instagram post"
                social == "YouTube" -> "YouTube video"
                else -> "$social link"
            }
        }
        val site = domain.ifBlank { page?.siteName.orEmpty() }
        return TitleCleaner.shortTitle(raw, site).ifBlank { "Untitled link" }
    }

    fun isPlaceholder(title: String): Boolean {
        val t = title.trim().lowercase(Locale.ROOT)
        return t == "instagram reel" || t == "instagram post" || t == "youtube video" ||
            t.endsWith(" link") || t == "untitled link" || t.startsWith("image from ")
    }
}
