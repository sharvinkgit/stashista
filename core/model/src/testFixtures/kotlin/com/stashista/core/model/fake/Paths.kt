package com.stashista.core.model.fake

import com.stashista.core.model.LinkItem

/** True if this folder path is [path], or below it when [withSubfolders]. Case is ignored, as in the database. */
internal fun String.isInside(path: String, withSubfolders: Boolean = true): Boolean =
    equals(path, ignoreCase = true) || withSubfolders && startsWith("$path/", ignoreCase = true)

internal fun LinkItem.isIn(path: String, withSubfolders: Boolean = true): Boolean =
    folderPath.isInside(path, withSubfolders) || tags.any { it.folderPath.isInside(path, withSubfolders) }

/** Drops duplicate tags and the tag equal to the main folder. */
internal fun LinkItem.cleanTags(): LinkItem =
    copy(tags = tags.filterNot { it.folderPath.equals(folderPath, true) }.distinctBy { it.folderPath.lowercase() })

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
