package com.stashista.core.domain

import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.UrlUtils
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.TagSource
import kotlinx.coroutines.CancellationException

/** Category rules shared by the organizer, the tagger and the re-check tool (PARITY J06). Ported from v1.2. */
object FolderRules {

    fun socialBase(social: String?, isReel: Boolean): String = when {
        isReel -> FolderNormalizer.INSTAGRAM_REELS
        social != null -> FolderNormalizer.normalizePath("${FolderNormalizer.ROOT_SOCIAL}/$social")
            .ifBlank { FolderNormalizer.ROOT_SOCIAL }
        else -> FolderNormalizer.ROOT_SOCIAL
    }

    /**
     * The folder must match the link's category: SOCIAL under "Social/<App>" (reels under "Social/Instagram/Reels"),
     * PRODUCT under "Shopping/", WEBSITE outside "Social" and "Shopping/Products".
     */
    fun isConsistent(category: LinkCategory, social: String?, isReel: Boolean, path: String): Boolean =
        when (category) {
            LinkCategory.SOCIAL -> FolderNormalizer.isSameOrDescendant(path, socialBase(social, isReel))
            LinkCategory.PRODUCT -> path.startsWith("${FolderNormalizer.ROOT_SHOPPING}/", ignoreCase = true)
            LinkCategory.WEBSITE -> !FolderNormalizer.isSameOrDescendant(path, FolderNormalizer.ROOT_SOCIAL) &&
                !FolderNormalizer.isSameOrDescendant(path, FolderNormalizer.SHOPPING_PRODUCTS)
        }

    /** Social app of a stored link (URL first, then the stored name). */
    fun socialOf(link: LinkItem): String? =
        UrlUtils.socialAppFor(link.url) ?: FolderNormalizer.canonicalSocialApp(link.socialApp)

    /** "Social/<platform>/Users" or ".../Channels": the creators view, never a topic folder. */
    fun isCreatorsFolder(path: String): Boolean {
        val segs = path.split('/')
        return segs.size == 3 && segs[0].equals(FolderNormalizer.ROOT_SOCIAL, true) &&
            FolderNormalizer.CREATOR_PLATFORMS.any { it.equals(segs[1], true) } &&
            (segs[2].equals("Users", true) || segs[2].equals("Channels", true))
    }

    /** Outside the Social / Shopping / Websites trees = chosen by the user: never moved. */
    fun isCustomFolder(path: String): Boolean {
        val p = path.trim()
        if (p.isEmpty()) return false
        return listOf(FolderNormalizer.ROOT_SOCIAL, FolderNormalizer.ROOT_SHOPPING, FolderNormalizer.ROOT_WEBSITES)
            .none { FolderNormalizer.isSameOrDescendant(p, it) }
    }
}

/**
 * Adds folder suggestions (rules or AI) to a link additively, as tags (PARITY J03, J04, J05, J06):
 * - never touches the main folder or the tags already there; at most [MAX_TAGS_PER_LINK] new ones;
 * - skips suggestions the link is already in (or below), bare roots, creators folders and folders of the wrong type;
 * - reuses an existing folder when the name is the same or similar ([FolderSimilarity.match]);
 * - a match that is still unsure reuses the closest existing folder for AI suggestions (FIX-06: the model has already
 *   seen the folder list) and creates the folder for rule suggestions;
 * - only otherwise creates a new AUTO folder.
 */
class FolderTagger(private val links: LinkRepository, private val folders: FolderRepository) {

    companion object {
        const val MAX_TAGS_PER_LINK = 2
    }

    /** Folders tagged, and how many of them were newly created. */
    data class Result(val added: List<String>, val created: Int)

    /** [knownFolders] (all folder paths) is updated with created folders. */
    suspend fun addTags(
        link: LinkItem,
        suggestions: List<String>,
        knownFolders: MutableSet<String>,
        source: TagSource,
    ): Result {
        val social = FolderRules.socialOf(link)
        val isReel = UrlUtils.isInstagramReel(link.url)
        val current = (listOf(link.folderPath) + link.tags.map { it.folderPath }).toMutableList()
        val added = ArrayList<String>()
        var created = 0
        for (raw in suggestions) {
            if (added.size >= MAX_TAGS_PER_LINK) break
            val candidate = FolderNormalizer.normalizePath(raw)
            if (candidate.isEmpty()) continue
            if (!FolderRules.isConsistent(link.category, social, isReel, candidate)) continue
            if (FolderRules.isCreatorsFolder(candidate)) continue
            if (isCovered(candidate, current)) continue
            if (isBareRoot(candidate, link.category, social, isReel)) continue

            val match = FolderSimilarity.match(candidate, knownFolders)
            val reused = match.reuse ?: if (source == TagSource.AI) match.unsure.firstOrNull() else null
            val path = reused ?: candidate
            if (!FolderRules.isConsistent(link.category, social, isReel, path)) continue
            if (FolderRules.isCreatorsFolder(path) || isCovered(path, current)) continue
            val stored = try {
                folders.ensure(path, FolderOrigin.AUTO)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            if (isCovered(stored, current)) continue
            val existed = knownFolders.any { it.equals(stored, ignoreCase = true) }
            links.addTag(listOf(link.id), stored, source)
            knownFolders.add(stored)
            current.add(stored)
            added.add(stored)
            if (!existed) created++
        }
        return Result(added, created)
    }

    /** The link is already in [path] or in a folder below it. */
    private fun isCovered(path: String, current: List<String>): Boolean =
        current.any { FolderNormalizer.isSameOrDescendant(it, path) }

    /** "Websites", "Shopping/Products", "Social/<App>", "Social/Instagram/Reels" are not topics. */
    private fun isBareRoot(path: String, category: LinkCategory, social: String?, isReel: Boolean): Boolean =
        listOf(
            FolderNormalizer.ROOT_WEBSITES,
            FolderNormalizer.ROOT_SHOPPING,
            FolderNormalizer.SHOPPING_PRODUCTS,
            FolderNormalizer.ROOT_SOCIAL,
            FolderRules.socialBase(social, isReel),
            FolderNormalizer.categoryDefault(category, social),
        ).any { it.equals(path, ignoreCase = true) }
}
