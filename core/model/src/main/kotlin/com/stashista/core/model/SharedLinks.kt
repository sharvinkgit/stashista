package com.stashista.core.model

/** What may leave the phone for one library or snapshot link (allow-list, SECURITY_PLAN 3.4). */
object SharedLinks {

    /** Only web links are shared. Phone numbers, emails, typed places and kept files have other schemes. */
    fun canShare(link: LinkItem): Boolean = UrlSafety.withoutUserInfo(LinkPrivacyScanner.cleanForSharing(link.url)) != null

    /** Never reads id, keys, favicon, cart, order, locks, sorting marks, times, social app or isImage. */
    fun from(link: LinkItem): SharedLink = SharedLink(
        url = LinkPrivacyScanner.cleanForSharing(link.url),
        title = link.title,
        description = link.description,
        category = link.category,
        folders = (listOf(link.folderPath) + link.tags.map { it.folderPath }).distinctBy { it.lowercase() },
        siteName = SiteNames.nameOf(link.domain),
        price = priceOf(link),
        creator = link.creatorId?.let(::creatorOf),
        imageUrl = link.imageUrl?.let { UrlSafety.parse(it)?.url },
    )

    private fun priceOf(link: LinkItem): SharedPrice? {
        if (link.category != LinkCategory.PRODUCT || PriceText.amountOf(link.price) == null) return null
        return SharedPrice(
            now = plain(link.price),
            was = plain(link.originalPrice),
            currency = PriceText.currencyOf(link.price),
            sold = link.soldOut,
            approx = link.priceApprox,
        )
    }

    private fun plain(price: String?): String? =
        price?.let { PriceText.parseAmount(it) }?.stripTrailingZeros()?.toPlainString()

    private fun creatorOf(id: String): SharedCreator? {
        val site = id.substringBefore(':', "")
        val handle = id.substringAfter(':', "")
        return if (site.isEmpty() || handle.isEmpty()) null else SharedCreator(site, handle)
    }
}
