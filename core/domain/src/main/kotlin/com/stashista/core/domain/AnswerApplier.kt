package com.stashista.core.domain

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AiItem
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.PriceText
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.TagSource

/** Puts one AI answer on a link, additively (PARITY J03): tags are added, folders are never moved or removed. */
internal class AnswerApplier(
    private val links: LinkRepository,
    private val tagger: FolderTagger,
    private val now: () -> Long,
    private val extras: AiExtras,
) {
    /** True when the link got a new tag or text. */
    suspend fun apply(link: LinkItem, answer: AiAnswer, known: MutableSet<String>, fresh: Boolean, asked: AiItem? = null): Boolean {
        val result = tagger.addTags(link, answer.folders, known, TagSource.AI)
        var changed = result.added.isNotEmpty()
        val stamp = now()
        links.mutate(link.id) { current ->
            // The user's own title and description win (PARITY J03). Text is filled only on "Send to AI".
            val title = answer.title?.trim()?.takeIf { fresh && it.isNotEmpty() && !current.titleLocked && it != current.title }
            val description = answer.description?.trim()?.takeIf {
                fresh && it.isNotEmpty() && it != current.description && (current.description.isBlank() || !current.titleLocked)
            }
            if (title != null || description != null) changed = true
            current.copy(
                title = title ?: current.title,
                description = description ?: current.description,
                aiSortedAt = stamp,
                updatedAt = if (title != null || description != null) stamp else current.updatedAt,
            )
        }
        if (asked != null) extras.apply(link.id, answer, asked)
        return changed
    }

    /**
     * The answer of the AI queue for a new link (PARITY J03, J09b; v1.2 LinkProcessor.kt:304-369; user decision 16 Dec 2026).
     * Everything is decided on the stored row inside one `mutate`, so an edit made while the AI was thinking is never lost.
     * "isProduct" turns the link into a product (type and main folder) only when the user has not sorted or edited it;
     * otherwise only folders are added. Title order for a new link (v1.2 350-360): the user's own title, then the AI title,
     * then the page title; the AI title replaces the page title only while the title is still the queued one. Description
     * and price fill gaps and never replace the user's choices. [queued] is the item as it was sent.
     */
    suspend fun applyQueued(link: LinkItem, answer: AiAnswer, known: MutableSet<String>, queued: AiItem): Boolean {
        var changed = false
        val stamp = now()
        val stored = links.mutate(link.id) { c ->
            val product = answer.isProduct == true && !c.userSorted && !c.categoryLocked && !c.titleLocked &&
                c.category != LinkCategory.PRODUCT && Classifier.classify(c.url, c.price, true) == LinkCategory.PRODUCT
            val category = if (product) LinkCategory.PRODUCT else c.category
            val aiTitle = answer.title?.trim()?.takeIf {
                it.isNotEmpty() && !c.titleLocked && it != c.title &&
                    ((!queued.userTitle && c.title == queued.title) || c.title.isBlank() || c.title == c.domain || LinkDetails.isPlaceholder(c.title))
            }
            val description = answer.description?.trim()?.takeIf {
                it.isNotEmpty() && it != c.description && (c.description.isBlank() || !c.titleLocked)
            }
            val price = answer.price?.trim()?.takeIf { it.isNotEmpty() && category == LinkCategory.PRODUCT && c.price == null && Classifier.canBeProduct(c.url) }
            val original = if (price != null) answer.originalPrice?.takeIf { PriceText.isHigher(it, price) } else null
            val text = aiTitle != null || description != null || price != null
            changed = product || text
            c.copy(
                category = category,
                folderPath = if (product) FolderNormalizer.SHOPPING_PRODUCTS else c.folderPath,
                socialApp = if (product) null else c.socialApp,
                title = aiTitle ?: c.title,
                description = description ?: c.description,
                price = price ?: c.price,
                originalPrice = original ?: c.originalPrice,
                priceApprox = if (price != null) answer.priceApprox else c.priceApprox,
                soldOut = c.soldOut || (price != null && answer.soldOut == true),
                aiSortedAt = stamp,
                updatedAt = if (product || text) stamp else c.updatedAt,
            )
        } ?: return false
        val tagged = tagger.addTags(stored, answer.folders, known, TagSource.AI).added.isNotEmpty()
        extras.apply(link.id, answer, queued)
        return tagged || changed
    }
}
