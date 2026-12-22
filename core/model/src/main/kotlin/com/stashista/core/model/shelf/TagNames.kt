package com.stashista.core.model.shelf

import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.UrlUtils

/** A tag is the last name of a folder the link is in (REDESIGN 3.8). */
object TagNames {
    private val APP_ROOTS = setOf("social", "shopping", "shopping/products", "websites", "maps", "phone numbers", "emails", "files")
    private val APP_SUBFOLDERS = setOf("reels", "users", "channels")

    /** The word a built-in tag is shown as, so that search finds it too. :app sets it; nothing is stored. */
    @Volatile
    var shownAs: (String) -> String? = { null }

    /** Main folder last; folders the app makes for itself are left out. */
    fun of(link: LinkItem): List<String> {
        val paths = link.tags.map { it.folderPath } + link.folderPath
        // Reversed, so that of two equal names the one nearest the main folder stays.
        return paths.filterNot(::isAppFolder).map(FolderNormalizer::nameOf).asReversed()
            .distinctBy { it.lowercase() }.asReversed()
    }

    /** The folder that [tag] means for [link]: an existing one from [folders], else a new path in the link's own area. */
    fun pathFor(link: LinkItem, tag: String, folders: Collection<String>): String {
        val reel = UrlUtils.isInstagramReel(link.url)
        val base = when {
            link.kind == LinkKind.MAP -> "Maps"
            link.kind == LinkKind.PHONE -> "Phone numbers"
            link.kind == LinkKind.EMAIL -> "Emails"
            link.kind == LinkKind.FILE -> "Files"
            link.category == LinkCategory.SOCIAL && reel -> FolderNormalizer.INSTAGRAM_REELS
            else -> FolderNormalizer.categoryDefault(link.category, link.socialApp)
        }
        val name = FolderNormalizer.normalizeSegment(tag.take(FolderNormalizer.MAX_SEGMENT_LENGTH))
        if (name.isEmpty()) return base
        val existing = folders.filter {
            FolderNormalizer.isSameOrDescendant(it, base) && !isAppFolder(it) &&
                FolderNormalizer.nameOf(it).equals(name, ignoreCase = true) &&
                (reel || !FolderNormalizer.isSameOrDescendant(it, FolderNormalizer.INSTAGRAM_REELS))
        }.minWithOrNull(compareBy<String> { path -> path.count { it == '/' } }.thenBy { it })
        return existing ?: "$base/$name"
    }

    private fun isAppFolder(path: String): Boolean {
        val p = path.lowercase()
        if (p in APP_ROOTS) return true
        val parts = p.split('/')
        return when (parts[0]) {
            "social" -> FolderNormalizer.SOCIAL_APPS.any { it.equals(parts[1], ignoreCase = true) } &&
                (parts.size == 2 || (parts.size == 3 && parts[2] in APP_SUBFOLDERS))
            // A site folder looks like a domain; "Websites/Recipes" is a tag.
            "websites" -> parts.size == 2 && '.' in parts[1] && ' ' !in parts[1]
            else -> false
        }
    }
}
