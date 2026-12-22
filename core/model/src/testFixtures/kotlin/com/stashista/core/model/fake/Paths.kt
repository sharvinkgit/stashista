package com.stashista.core.model.fake

import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkTag
import com.stashista.core.model.SaveExtras
import com.stashista.core.model.TagSource
import com.stashista.core.model.shelf.TagNames

/** True if this folder path is [path], or below it when [withSubfolders]. Case is ignored, as in the database. */
internal fun String.isInside(path: String, withSubfolders: Boolean = true): Boolean =
    equals(path, ignoreCase = true) || withSubfolders && startsWith("$path/", ignoreCase = true)

internal fun LinkItem.isIn(path: String, withSubfolders: Boolean = true): Boolean =
    folderPath.isInside(path, withSubfolders) || tags.any { it.folderPath.isInside(path, withSubfolders) }

/** Drops duplicate tags and the tag equal to the main folder. */
internal fun LinkItem.cleanTags(): LinkItem =
    copy(tags = tags.filterNot { it.folderPath.equals(folderPath, true) }.distinctBy { it.folderPath.lowercase() })

/** What the user chose while saving. The tags do not set `userSorted`: AI may still add to such a link. */
internal fun LinkItem.withExtras(extras: SaveExtras, folders: Collection<String>, now: Long): LinkItem {
    val newCategory = extras.category ?: category
    val placed = copy(
        creatorName = extras.creatorName ?: creatorName,
        price = extras.price ?: price,
        priceApprox = priceApprox && extras.price == null,
        brand = extras.brand ?: brand,
        category = newCategory,
        categoryLocked = categoryLocked || extras.category != null,
        folderPath = if (newCategory == category || userSorted) folderPath else FolderNormalizer.categoryDefault(newCategory, socialApp),
    )
    return placed.copy(
        tags = placed.tags + extras.tags.map { LinkTag(TagNames.pathFor(placed, it, folders), TagSource.USER, now) },
    )
}

/** Makes [names] the tags of this link (REDESIGN 3.8). */
internal fun LinkItem.withTagNames(names: Set<String>, folders: Collection<String>, now: Long): LinkItem {
    val have = TagNames.of(this)
    val off = have.filter { tag -> names.none { it.equals(tag, ignoreCase = true) } }
    val on = names.filter { name -> have.none { it.equals(name, ignoreCase = true) } }
    if (off.isEmpty() && on.isEmpty()) return this
    fun gone(path: String) = off.any { it.equals(path.substringAfterLast('/'), ignoreCase = true) }
    val kept = copy(
        folderPath = if (gone(folderPath)) FolderNormalizer.categoryDefault(category, socialApp) else folderPath,
        tags = tags.filterNot { gone(it.folderPath) },
        userSorted = true,
    )
    return kept.copy(tags = kept.tags + on.map { LinkTag(TagNames.pathFor(kept, it, folders), TagSource.USER, now) })
}

/** Replaces the [from] part of [path] with [to], keeping what is below it. */
internal fun String.moved(from: String, to: String): String = if (isInside(from)) to + substring(from.length) else this

/** A library link with sensible defaults, for tests. */
fun fakeLink(
    url: String,
    title: String = url,
    folderPath: String = "Websites",
    category: com.stashista.core.model.LinkCategory = com.stashista.core.model.LinkCategory.WEBSITE,
    createdAt: Long = 1_000,
): LinkItem = LinkItem(
    url = url,
    canonicalKey = url.lowercase().removeSuffix("/"),
    title = title,
    domain = url.substringAfter("://").substringBefore('/'),
    category = category,
    folderPath = folderPath,
    createdAt = createdAt,
    updatedAt = createdAt,
)
