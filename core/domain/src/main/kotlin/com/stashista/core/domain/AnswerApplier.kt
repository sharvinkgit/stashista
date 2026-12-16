package com.stashista.core.domain

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.PriceText
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.TagSource

/** Puts one AI answer on a link, additively (PARITY J03): tags are added, folders are never moved or removed. */
internal class AnswerApplier(
    private val links: LinkRepository,
    private val tagger: FolderTagger,
    private val folders: FolderRepository,
    private val now: () -> Long,
) {
    /** True when the link got a new tag or text. */
    suspend fun apply(link: LinkItem, answer: AiAnswer, known: MutableSet<String>, fresh: Boolean): Boolean {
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
        return changed
    }

    /**
     * The answer of the AI queue for a new link (PARITY J03, J09b; v1.2 LinkProcessor.kt:304-369; user decision 16 Dec 2026).
     * "isProduct" turns the link into a product (type and main folder) only when the user has not sorted or edited it;
     * otherwise only folders are added. Title, description and price fill gaps and never replace the user's choices.
     */
    suspend fun applyQueued(link: LinkItem, answer: AiAnswer, known: MutableSet<String>): Boolean {
        val untouched = !link.userSorted && !link.categoryLocked && !link.titleLocked
        val makeProduct = answer.isProduct == true && untouched && link.category != LinkCategory.PRODUCT &&
            Classifier.classify(link.url, link.price, true) == LinkCategory.PRODUCT
        val target = if (makeProduct) folders.ensure(FolderNormalizer.SHOPPING_PRODUCTS) else null
        var current = link
        if (target != null) {
            links.mutate(link.id) { it.copy(category = LinkCategory.PRODUCT, folderPath = target, socialApp = null, updatedAt = now()) }
            current = links.get(link.id) ?: return false
        }
        val tagged = tagger.addTags(current, answer.folders, known, TagSource.AI).added.isNotEmpty()
        var changed = target != null || tagged
        val stamp = now()
        links.mutate(link.id) { c ->
            val aiTitle = answer.title?.trim()?.takeIf {
                it.isNotEmpty() && !c.titleLocked && (c.title.isBlank() || c.title == c.domain || LinkDetails.isPlaceholder(c.title))
            }
            val description = answer.description?.trim()?.takeIf {
                it.isNotEmpty() && it != c.description && (c.description.isBlank() || !c.titleLocked)
            }
            val price = answer.price?.trim()?.takeIf { it.isNotEmpty() && c.category == LinkCategory.PRODUCT && c.price == null && Classifier.canBeProduct(c.url) }
            val original = if (price != null) answer.originalPrice?.takeIf { PriceText.isHigher(it, price) } else null
            if (aiTitle != null || description != null || price != null) changed = true
            c.copy(
                title = aiTitle ?: c.title,
                description = description ?: c.description,
                price = price ?: c.price,
                originalPrice = original ?: c.originalPrice,
                priceApprox = if (price != null) answer.priceApprox else c.priceApprox,
                soldOut = c.soldOut || (price != null && answer.soldOut == true),
                aiSortedAt = stamp,
                updatedAt = if (aiTitle != null || description != null || price != null) stamp else c.updatedAt,
            )
        }
        return changed
    }
}
