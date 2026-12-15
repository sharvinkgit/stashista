package com.stashista.feature.folders

import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import com.stashista.core.model.TagSource
import com.stashista.core.ui.LinkAction

/** What a link menu or the multi-select bar does, once for the folder page and the creator page. */
internal class LinkOps(private val services: AppServices, private val fail: (Failure) -> Unit) {

    /** [tag] is the folder a link is listed under when that folder is only a tag (Remove from tag). */
    suspend fun perform(action: LinkAction, ids: Set<Long>, tag: String? = null) {
        val links = services.links
        when (action) {
            LinkAction.OPEN -> open(ids, OpenWith.AUTO)
            LinkAction.OPEN_EXTERNAL -> open(ids, OpenWith.EXTERNAL_BROWSER)
            LinkAction.SHARE -> ids.firstOrNull()?.let { links.get(it) }?.let { check(services.opener.sharePlain(it.url, it.title)) }
            LinkAction.SEND_TO_AI -> services.organizer.sendToAi(ids)
            LinkAction.REMOVE_TAG -> if (tag != null) links.removeTag(ids, tag)
            LinkAction.MOVE_TO_PRODUCTS -> links.setCategory(ids, LinkCategory.PRODUCT)
            LinkAction.MOVE_TO_WEBSITES -> links.setCategory(ids, LinkCategory.WEBSITE)
            LinkAction.REPROCESS -> ids.forEach { check(services.pipeline.reprocess(it)) }
            LinkAction.REFRESH_PRICE -> services.prices.refresh(ids)
            LinkAction.ADD_TO_CART -> links.setInCart(ids, true)
            LinkAction.REMOVE_FROM_CART -> links.setInCart(ids, false)
            LinkAction.MARK_ORDERED -> links.markOrdered(ids)
            LinkAction.REMOVE_FROM_ORDERS -> links.unmarkOrdered(ids)
            LinkAction.DELETE -> links.delete(ids)
            // The screen asks for a folder first (MOVE, ADD_TO_FOLDERS) or edits the title in the sheet. The rest
            // (profile actions) do not exist in the library.
            else -> Unit
        }
    }

    suspend fun move(ids: Set<Long>, path: String) {
        check(services.links.moveToFolder(ids, path))
    }

    suspend fun addToFolders(ids: Set<Long>, paths: Set<String>) {
        for (path in paths) if (!check(services.links.addTag(ids, path, TagSource.USER))) return
    }

    suspend fun editTitle(id: Long, title: String) = services.links.setTitle(id, title)

    private suspend fun open(ids: Set<Long>, with: OpenWith) {
        val link = ids.firstOrNull()?.let { services.links.get(it) } ?: return
        check(services.opener.open(link.url, with))
    }

    fun <T> check(outcome: Outcome<T>): Boolean {
        if (outcome is Outcome.Failed) fail(outcome.reason)
        return outcome is Outcome.Ok
    }
}

/** MOVE and ADD_TO_FOLDERS first need the user to pick a folder. */
internal fun LinkAction.needsFolder() = this == LinkAction.MOVE || this == LinkAction.ADD_TO_FOLDERS

/**
 * A stable list key. Links that were never saved have id 0 (and snapshot rows are negative), so the ID alone can
 * collide; the canonical key never is blank (PLAN section 4.2).
 */
internal fun keyOf(id: Long, canonicalKey: String): String = if (id > 0) "i$id" else "k$canonicalKey"
