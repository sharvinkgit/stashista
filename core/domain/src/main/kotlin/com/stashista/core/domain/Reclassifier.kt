package com.stashista.core.domain

import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.UrlUtils
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.LinkTools
import com.stashista.core.model.Outcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * The "Re-check classification" tool (PARITY C09). Repairs links stored with an impossible classification, for
 * example an Instagram reel saved as a product. Six rules, ported from v1.2. Hard rules win over a locked category:
 * social links are always SOCIAL and direct image links are never products.
 *
 * Each repair is written with `mutate` on a fresh copy of the row (FIX-03).
 */
class Reclassifier(
    private val links: LinkRepository,
    private val folders: FolderRepository,
    private val now: () -> Long = System::currentTimeMillis,
) : LinkTools {

    override suspend fun recheckCategories(): Outcome<Int> = try {
        Outcome.Ok(fixMisclassified())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Outcome.Failed(com.stashista.core.model.Failure.STORAGE)
    }

    /** Fixes every misclassified link and returns how many were changed. */
    suspend fun fixMisclassified(): Int {
        var fixed = 0
        for (link in links.observeAll().first()) {
            try {
                if (fixOne(link)) fixed++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Skip this link; the others can still be repaired.
            }
        }
        return fixed
    }

    private suspend fun write(link: LinkItem, change: (LinkItem) -> LinkItem) {
        links.mutate(link.id, change)
    }

    private fun isUnder(path: String, base: String) = FolderNormalizer.isSameOrDescendant(path, base)

    private fun websitesFolder(link: LinkItem) = Classifier.defaultFolder(LinkCategory.WEBSITE, link.url)

    private suspend fun fixOne(link: LinkItem): Boolean {
        if (link.kind != LinkKind.LINK) return false // a place, number, email or file has no web type
        val social = UrlUtils.socialAppFor(link.url)
        val folder = link.folderPath.trim()
        val stamp = now()

        // 1. Social links: always SOCIAL, under "Social/<App>".
        if (social != null) {
            val isReel = UrlUtils.isInstagramReel(link.url)
            val appBase = FolderRules.socialBase(social, false)
            val target = if (isReel) FolderNormalizer.INSTAGRAM_REELS else appBase
            val wrongCategory = link.category != LinkCategory.SOCIAL
            // A folder is acceptable when it is under the right app; custom folders outside the system roots
            // (chosen by the user) are kept unless the category itself was wrong.
            val inSystemRoot = isUnder(folder, FolderNormalizer.ROOT_SOCIAL) ||
                isUnder(folder, FolderNormalizer.ROOT_SHOPPING) || isUnder(folder, FolderNormalizer.ROOT_WEBSITES)
            val keepsChoice = !wrongCategory && (!inSystemRoot || link.userSorted)
            val folderOk = when {
                folder.isBlank() -> false
                isReel -> isUnder(folder, FolderNormalizer.INSTAGRAM_REELS) || keepsChoice
                else -> isUnder(folder, appBase) || keepsChoice
            }
            val newFolder = if (folderOk) folder else folders.ensure(target)
            val needsFix = wrongCategory || link.socialApp != social || !folderOk ||
                link.inCart || link.isOrder || link.price != null || link.soldOut
            if (!needsFix) return false
            write(link) {
                it.copy(
                    category = LinkCategory.SOCIAL,
                    socialApp = social,
                    folderPath = newFolder,
                    inCart = false,
                    isOrder = false,
                    orderedAt = null,
                    price = null,
                    soldOut = false,
                    categoryLocked = link.categoryLocked && !wrongCategory,
                    updatedAt = stamp,
                )
            }
            return true
        }

        // 2. Direct images are never products.
        if ((link.isImage || UrlUtils.isImageUrl(link.url)) && link.category == LinkCategory.PRODUCT) {
            val target = folders.ensure(websitesFolder(link))
            write(link) {
                it.copy(
                    category = LinkCategory.WEBSITE,
                    folderPath = target,
                    isImage = true,
                    inCart = false,
                    isOrder = false,
                    orderedAt = null,
                    price = null,
                    soldOut = false,
                    socialApp = null,
                    categoryLocked = false,
                    updatedAt = stamp,
                )
            }
            return true
        }

        // 3. A non-social link stored as SOCIAL (address edited, or old data).
        if (link.category == LinkCategory.SOCIAL) {
            val target = if (folder.isBlank() || (isUnder(folder, FolderNormalizer.ROOT_SOCIAL) && !link.userSorted)) {
                folders.ensure(websitesFolder(link))
            } else {
                folder
            }
            write(link) {
                it.copy(category = LinkCategory.WEBSITE, socialApp = null, folderPath = target, inCart = false, updatedAt = stamp)
            }
            return true
        }

        // 4. Products filed under Social.
        if (link.category == LinkCategory.PRODUCT &&
            (folder.isBlank() || (isUnder(folder, FolderNormalizer.ROOT_SOCIAL) && !link.userSorted))
        ) {
            val target = folders.ensure(FolderNormalizer.SHOPPING_PRODUCTS)
            write(link) { it.copy(folderPath = target, socialApp = null, updatedAt = stamp) }
            return true
        }

        // 5. Websites filed under Shopping/Products (or Social).
        if (link.category == LinkCategory.WEBSITE && !link.categoryLocked && !link.userSorted &&
            (isUnder(folder, FolderNormalizer.SHOPPING_PRODUCTS) || isUnder(folder, FolderNormalizer.ROOT_SOCIAL))
        ) {
            val target = folders.ensure(websitesFolder(link))
            write(link) { it.copy(folderPath = target, inCart = false, socialApp = null, updatedAt = stamp) }
            return true
        }

        // 6. Non-products can't be in the cart.
        if (link.category != LinkCategory.PRODUCT && link.inCart) {
            links.setInCart(listOf(link.id), false)
            return true
        }
        return false
    }
}
