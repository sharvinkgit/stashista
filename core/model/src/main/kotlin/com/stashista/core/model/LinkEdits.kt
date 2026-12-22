package com.stashista.core.model

import com.stashista.core.model.shelf.TagNames
import java.net.URLEncoder

/*
 * What a user's choice does to a link. Pure: the repositories run these inside one transaction. [folders] are the paths of all
 * folders, for `TagNames.pathFor`.
 */

/** What the user chose while saving. The tags do not set `userSorted`: AI may still add to such a link. */
fun LinkItem.withExtras(extras: SaveExtras, folders: Collection<String>, now: Long): LinkItem {
    // A social link or a picture is never a product (same rule as LinkRepository.setCategory).
    val chosen = extras.category?.takeUnless {
        it == LinkCategory.PRODUCT && (category == LinkCategory.SOCIAL || socialApp != null || isImage)
    }
    val newCategory = chosen ?: category
    val leavesShop = chosen != null && chosen != LinkCategory.PRODUCT
    val price = extras.price.orNull()
    val placed = copy(
        creatorName = extras.creatorName.orNull() ?: creatorName,
        price = price ?: this.price,
        priceApprox = priceApprox && price == null,
        brand = extras.brand.orNull() ?: brand,
        category = newCategory,
        categoryLocked = categoryLocked || chosen != null,
        inCart = inCart && !leavesShop,
        isOrder = isOrder && !leavesShop,
        orderedAt = orderedAt.takeUnless { leavesShop },
        folderPath = if (newCategory == category || userSorted) folderPath else FolderNormalizer.categoryDefault(newCategory, socialApp),
    )
    return placed.withNewTags(extras.tags, folders, now)
}

/** The Edit sheet. Null = the new number, email or place is not usable. */
fun LinkItem.withEdit(edit: LinkEdit, folders: Collection<String>, now: Long): LinkItem? {
    val newDetail = edit.detail.trim()
    // The address of these is made from the detail: otherwise a corrected number would still dial the old one.
    val fromDetail = kind == LinkKind.PHONE || kind == LinkKind.EMAIL || kind == LinkKind.MAP && url.startsWith("geo:")
    val addressed = if (newDetail == detail || !fromDetail) {
        this
    } else {
        ItemAddress.of(kind, newDetail)?.let { copy(url = it.url, canonicalKey = it.key) } ?: return null
    }
    val newTitle = edit.title.trim().ifEmpty { title }
    val newPrice = edit.price.orNull()
    return addressed.copy(
        title = newTitle,
        titleLocked = titleLocked || newTitle != title,
        detail = newDetail,
        creatorName = edit.creatorName.orNull(),
        price = newPrice,
        originalPrice = originalPrice.takeIf { newPrice != null },
        priceApprox = priceApprox && newPrice == price,
        brand = edit.brand.orNull(),
    ).withTagNames(edit.tags, folders, now)
}

/** Makes [names] the tags of this link (REDESIGN 3.8). */
fun LinkItem.withTagNames(names: Set<String>, folders: Collection<String>, now: Long): LinkItem {
    val wanted = names.map { it.trim() }
    val have = TagNames.of(this)
    val off = have.filter { tag -> wanted.none { it.equals(tag, ignoreCase = true) } }
    val on = wanted.filter { name -> name.isNotEmpty() && have.none { it.equals(name, ignoreCase = true) } }
    if (off.isEmpty() && on.isEmpty()) return this
    // TagNames.of leaves out the app's own folders, so those are never taken off.
    fun gone(path: String) = TagNames.of(copy(folderPath = path, tags = emptyList())).any { name -> off.any { it.equals(name, ignoreCase = true) } }
    val kept = copy(
        folderPath = if (gone(folderPath)) TagNames.pathFor(this, "", emptyList()) else folderPath, // "" = the standard folder
        tags = tags.filterNot { gone(it.folderPath) },
        userSorted = true,
    )
    return kept.withNewTags(on, folders, now)
}

private fun LinkItem.withNewTags(names: Collection<String>, folders: Collection<String>, now: Long): LinkItem {
    val usable = names.filter { FolderNormalizer.normalizeSegment(it).isNotEmpty() }
    return copy(tags = tags + usable.map { LinkTag(TagNames.pathFor(this, it, folders), TagSource.USER, now) })
}

private fun String?.orNull(): String? = this?.trim()?.ifEmpty { null }

/** Address and key of a saved phone number, email or typed place (REDESIGN 5.1). */
data class ItemAddress(val url: String, val key: String) {
    companion object {
        /** Null when [detail] is not a number, an email or a place, or [kind] has no such address. */
        fun of(kind: LinkKind, detail: String): ItemAddress? {
            val text = detail.trim().replace(SPACES, " ")
            if (text.isEmpty()) return null
            return when (kind) {
                LinkKind.PHONE -> {
                    val digits = text.filter { it in '0'..'9' }
                    if (digits.isEmpty() || text.any { it.isLetter() }) return null
                    val short = listOf("0", "91").firstOrNull { digits.startsWith(it) && digits.length - it.length == 10 }
                    ItemAddress("tel:" + (if (text.startsWith("+")) "+" else "") + digits, "tel:" + digits.removePrefix(short.orEmpty()))
                }
                LinkKind.EMAIL -> {
                    if (' ' in text || text.indexOf('@') !in 1 until text.lastIndex) return null
                    ItemAddress("mailto:" + encode(text).replace("%40", "@"), "mailto:" + text.lowercase())
                }
                LinkKind.MAP -> ItemAddress("geo:0,0?q=" + encode(text), "geo:" + text.lowercase())
                LinkKind.LINK, LinkKind.FILE -> null
            }
        }

        private val SPACES = Regex("\\s+")
        private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    }
}
