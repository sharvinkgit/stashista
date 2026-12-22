package com.stashista.core.model

/**
 * Merge rules for a link row (v1.2 `LinkMerge` and the duplicate merge of `StartupUpgrader`). Pure: the repositories
 * run them inside one transaction (`LinkRepository.mutate`, `rekey`).
 */
object LinkMerge {

    /**
     * Three-way merge for slow work (scrape, AI, price refresh) that read [base], changed it into [ours] and now meets the
     * current row [theirs] (PLAN section 3, lost updates).
     *
     * Every field group that changed between [base] and [theirs] keeps the concurrent value; the job's own changes
     * apply only to groups nobody else touched.
     */
    fun threeWay(base: LinkItem, ours: LinkItem, theirs: LinkItem): LinkItem {
        fun <T> pick(get: (LinkItem) -> T): T = if (get(theirs) != get(base)) get(theirs) else get(ours)
        fun changed(vararg getters: (LinkItem) -> Any?): Boolean = getters.any { it(theirs) != it(base) }

        // Coupled groups: take all of a group from one side so it stays consistent.
        val placementChanged = changed(
            { it.category }, { it.folderPath }, { it.socialApp }, { it.categoryLocked }, { it.userSorted },
        )
        val priceChanged = changed({ it.price }, { it.originalPrice }, { it.soldOut }, { it.priceApprox })
        val cartChanged = changed({ it.inCart }, { it.isOrder }, { it.orderedAt })
        val titleChanged = changed({ it.title }, { it.titleLocked })

        val placement = if (placementChanged) theirs else ours
        val prices = if (priceChanged) theirs else ours
        val cart = if (cartChanged) theirs else ours
        val titled = if (titleChanged) theirs else ours
        val category = placement.category
        return ours.copy(
            id = theirs.id,
            url = theirs.url,
            createdAt = theirs.createdAt,
            title = titled.title,
            titleLocked = titled.titleLocked || theirs.titleLocked,
            description = pick { it.description },
            imageUrl = pick { it.imageUrl },
            faviconUrl = pick { it.faviconUrl },
            domain = pick { it.domain },
            category = category,
            folderPath = placement.folderPath,
            socialApp = placement.socialApp,
            categoryLocked = placement.categoryLocked,
            userSorted = placement.userSorted || theirs.userSorted,
            price = if (category == LinkCategory.PRODUCT) prices.price else null,
            originalPrice = if (category == LinkCategory.PRODUCT) prices.originalPrice else null,
            soldOut = category == LinkCategory.PRODUCT && prices.soldOut,
            priceApprox = category == LinkCategory.PRODUCT && prices.priceApprox, // change: new field (PLAN 4.2), part of the price group
            inCart = category == LinkCategory.PRODUCT && cart.inCart && !cart.isOrder,
            isOrder = cart.isOrder,
            orderedAt = cart.orderedAt,
            isImage = pick { it.isImage },
            canonicalKey = pick { it.canonicalKey },
            creatorId = pick { it.creatorId },
            aiSortedAt = pick { it.aiSortedAt },
            tags = theirs.tags,
            kind = pick { it.kind },
            detail = pick { it.detail },
            favourite = pick { it.favourite },
            // The later time wins, except when the user marked the link as not watched meanwhile.
            seenAt = if (base.seenAt != null && theirs.seenAt == null) null else listOfNotNull(ours.seenAt, theirs.seenAt).maxOrNull(),
            durationSec = pick { it.durationSec },
            brand = pick { it.brand },
            creatorName = pick { it.creatorName },
        )
    }

    /**
     * True when an automatic reclassification must not turn this stored product into something
     * else: the user has it in the cart / orders or it carries a price (a page that could not be
     * read this time is no reason to drop it from Products).
     */
    fun mustStayProduct(existing: LinkItem, url: String): Boolean =
        existing.category == LinkCategory.PRODUCT && canBeProduct(url) &&
            (existing.inCart || existing.isOrder || !existing.price.isNullOrBlank())

    // shortcut: same rule as `Classifier.canBeProduct` (domain); one line, kept here so :core:model needs nothing else. Move when Classifier is ported.
    private fun canBeProduct(url: String): Boolean = UrlUtils.socialAppFor(url) == null && !UrlUtils.isImageUrl(url)

    /** [rows] share one canonical key: the oldest (then lowest ID) is kept and merged with the others, see the two-argument form. */
    fun mergeDuplicates(rows: List<LinkItem>): LinkItem {
        val sorted = rows.sortedWith(compareBy<LinkItem>({ it.createdAt }, { it.id }))
        return mergeDuplicates(sorted.first(), sorted.drop(1))
    }

    /**
     * PARITY B11 (v1.2 `StartupUpgrader.merge`): the result is [keep] (the oldest row) with what the copies [others] add.
     * Cart, order, price, tags, a locked title and the product type are not lost. The folder of each copy becomes a tag of
     * the kept row. Profile links and AI queue rows are moved by the repository, not here.
     */
    fun mergeDuplicates(keep: LinkItem, others: List<LinkItem>): LinkItem {
        val all = listOf(keep) + others
        val ordered = all.filter { it.isOrder }
        val userTitled = others.firstOrNull { it.titleLocked }
        val priced = all.firstOrNull { it.price != null }
        // The kept (oldest) row may be a WEBSITE while a newer copy is the product the user put
        // in the cart / ordered: keep it a product, otherwise cart, order and price are lost.
        val productCopy = others.firstOrNull { o ->
            o.category == LinkCategory.PRODUCT && (o.inCart || o.isOrder || o.price != null)
        }
        val category = if (keep.category != LinkCategory.PRODUCT && productCopy != null &&
            keep.category != LinkCategory.SOCIAL && canBeProduct(keep.url)
        ) {
            LinkCategory.PRODUCT
        } else {
            keep.category
        }
        val isProduct = category == LinkCategory.PRODUCT
        val merged = keep.copy(
            category = category,
            title = if (keep.titleLocked || userTitled == null) keep.title else userTitled.title,
            titleLocked = keep.titleLocked || userTitled != null,
            description = keep.description.ifBlank { others.firstOrNull { it.description.isNotBlank() }?.description.orEmpty() },
            imageUrl = keep.imageUrl ?: others.firstNotNullOfOrNull { it.imageUrl },
            faviconUrl = keep.faviconUrl ?: others.firstNotNullOfOrNull { it.faviconUrl },
            price = if (isProduct) keep.price ?: priced?.price else keep.price,
            originalPrice = if (!isProduct || keep.price != null) keep.originalPrice else priced?.originalPrice,
            soldOut = if (isProduct && keep.price == null && priced != null) priced.soldOut else keep.soldOut,
            priceApprox = if (isProduct && keep.price == null && priced != null) priced.priceApprox else keep.priceApprox, // change: new field
            inCart = isProduct && all.any { it.inCart } && ordered.isEmpty(),
            isOrder = ordered.isNotEmpty(),
            orderedAt = ordered.mapNotNull { it.orderedAt }.minOrNull() ?: keep.orderedAt,
            creatorId = keep.creatorId ?: others.firstNotNullOfOrNull { it.creatorId },
            userSorted = all.any { it.userSorted },
            aiSortedAt = all.mapNotNull { it.aiSortedAt }.maxOrNull(),
            categoryLocked = all.any { it.categoryLocked },
            canonicalKey = keep.canonicalKey.ifBlank { CanonicalKeys.keyOf(keep.url) },
            kind = all.firstOrNull { it.kind != LinkKind.LINK }?.kind ?: LinkKind.LINK, // a map link saved before kinds existed is LINK
            detail = keep.detail.ifBlank { others.firstOrNull { it.detail.isNotBlank() }?.detail.orEmpty() },
            favourite = all.any { it.favourite },
            seenAt = all.mapNotNull { it.seenAt }.maxOrNull(),
            durationSec = keep.durationSec ?: others.firstNotNullOfOrNull { it.durationSec },
            brand = keep.brand ?: others.firstNotNullOfOrNull { it.brand },
            creatorName = keep.creatorName ?: others.firstNotNullOfOrNull { it.creatorName },
        )
        return merged.copy(tags = merged.tags + newTags(merged, others))
    }

    /** Every folder a copy lived in becomes a tag of the kept row (nothing disappears from a folder the user chose). */
    private fun newTags(merged: LinkItem, others: List<LinkItem>): List<LinkTag> {
        val known = merged.allFolderPaths.mapTo(HashSet()) { it.lowercase() }
        val added = ArrayList<LinkTag>()
        for (other in others) {
            val otherTags = other.tags.associateBy { it.folderPath }
            for (path in other.allFolderPaths) {
                if (!known.add(path.lowercase())) continue
                val tag = otherTags[path]
                    ?: LinkTag(path, if (other.userSorted) TagSource.USER else TagSource.RULE, other.createdAt)
                added.add(tag)
            }
        }
        return added
    }
}
