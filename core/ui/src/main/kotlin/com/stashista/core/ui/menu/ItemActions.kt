package com.stashista.core.ui.menu

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.database.sqlite.SQLiteFullException
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import com.stashista.core.model.ShareConfig
import com.stashista.core.model.ShareTarget
import com.stashista.core.model.TagSource
import com.stashista.core.ui.R
import com.stashista.core.ui.failureRes
import com.stashista.core.ui.shell.ToastMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Writes outlive the screen: leaving it right after a tap must not lose the change. */
private val writes = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** Runs what the sheet and the bar ask for and says what happened through [ItemMenuState.toast]. */
internal class ItemActions(
    private val services: AppServices,
    private val context: Context,
    private val state: ItemMenuState,
) {
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private fun say(message: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
        state.toast = ToastMessage(message, actionLabel, onAction)
    }

    private fun say(id: Int) = say(text(id))

    private fun write(block: suspend () -> Unit) {
        writes.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say(text(failureRes(if (e is SQLiteFullException) Failure.STORAGE_FULL else Failure.STORAGE)))
            }
        }
    }

    private fun report(result: Outcome<*>, done: Int? = null) {
        if (result is Outcome.Failed) say(text(failureRes(result.reason))) else if (done != null) say(done)
    }

    /** One row of the sheet or one button of the bar, for [links]. [tag] is used by "Remove from folder" only. */
    fun run(row: MenuRow, links: List<LinkItem>, tag: String? = null) {
        val ids = links.map { it.id }
        val one = links.firstOrNull() ?: return
        when (row) {
            MenuRow.COPY -> copy(one)
            MenuRow.SHARE -> share(links)
            MenuRow.REMOVE ->
                if (services.settings.settings.value?.askBeforeRemoving == false) remove(links) else state.ask = Ask.Remove(links)
            MenuRow.MOVE_FOLDER -> state.ask = Ask.Folders(links, multi = false)
            MenuRow.ADD_FOLDERS -> state.ask = Ask.Folders(links, multi = true)
            MenuRow.COLLECTION -> state.ask = Ask.Collection(links.filter { it.isWeb }.map { it.id }.toSet())
            MenuRow.BROWSER -> report(services.opener.open(one.url, OpenWith.EXTERNAL_BROWSER))
            MenuRow.SEND_TO_AI -> say(if (services.organizer.sendToAi(ids)) R.string.menu_sent_ai else R.string.menu_busy)
            MenuRow.REFRESH_PRICE -> say(if (services.prices.refresh(ids)) R.string.menu_price_looking else R.string.menu_busy)
            MenuRow.SELECT -> if (one.id !in state.selection.selectedIds) state.select(one.id)
            MenuRow.CART_ADD -> write {
                services.links.setInCart(links.filter { it.category == LinkCategory.PRODUCT && !it.isOrder }.map { it.id }, true)
                state.clearSelection()
                say(text(R.string.menu_cart_added), text(R.string.menu_view_cart), state.viewCart)
            }
            MenuRow.CART_REMOVE -> write { services.links.setInCart(ids, false); state.clearSelection(); say(R.string.menu_cart_removed) }
            MenuRow.SEEN -> write { services.links.setSeen(ids, System.currentTimeMillis()) }
            MenuRow.NOT_SEEN -> write { services.links.setSeen(ids, null) }
            MenuRow.REMOVE_TAG -> if (tag != null) write { services.links.removeTag(ids, tag) }
            MenuRow.TO_SHOPPING -> write { services.links.setCategory(ids, LinkCategory.PRODUCT); say(R.string.menu_moved) }
            MenuRow.TO_OTHERS -> write { services.links.setCategory(ids, LinkCategory.WEBSITE); say(R.string.menu_moved) }
            MenuRow.REPROCESS -> write { report(services.pipeline.reprocess(one.id), R.string.menu_reading) }
            MenuRow.ORDERED -> write { services.links.markOrdered(ids); state.clearSelection(); say(R.string.menu_ordered) }
            MenuRow.NOT_ORDERED -> write { services.links.unmarkOrdered(ids); state.clearSelection(); say(R.string.menu_not_ordered) }
            MenuRow.REMOVE_FROM_COLLECTION -> write {
                val source = state.source as? FolderSourceRef.MyProfile ?: return@write
                services.profiles.removeLinks(source.id, ids)
                state.clearSelection()
            }
            MenuRow.COPY_TO_LIBRARY -> write {
                services.pipeline.copyIntoLibrary(services.folderSources.open(state.source), ids.toSet(), null)
                state.clearSelection()
                say(R.string.menu_saved_to_links)
            }
            MenuRow.EDIT, MenuRow.MORE -> Unit // the host's own
        }
    }

    fun remove(links: List<LinkItem>) = write {
        val ids = links.map { it.id }
        services.links.delete(ids)
        state.clearSelection()
        say(
            if (ids.size == 1) text(R.string.menu_removed) else context.resources.getQuantityString(R.plurals.menu_removed_many, ids.size, ids.size),
            text(R.string.menu_undo),
        ) { write { services.links.restore(ids) } }
    }

    fun move(links: List<LinkItem>, paths: Set<String>, multi: Boolean) = write {
        val ids = links.map { it.id }
        val results = if (multi) paths.map { services.links.addTag(ids, it, TagSource.USER) } else listOf(services.links.moveToFolder(ids, paths.first()))
        state.clearSelection()
        report(results.firstOrNull { it is Outcome.Failed } ?: results.first(), if (multi) R.string.menu_added_folders else R.string.menu_moved)
    }

    fun createFolder(path: String) = write { services.folders.ensure(path, FolderOrigin.USER) }

    /** A link's address; for a place, number or email what it says. */
    private fun shown(link: LinkItem): String = if (link.isWeb) link.url else link.detail.ifBlank { link.title }

    private fun copy(link: LinkItem) {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(link.title, shown(link)))
        say(R.string.menu_copied)
    }

    /** One web link gets the share sheet; one kept file goes as a file; everything else goes out as plain text, at most 50 items (PHASE4_DESIGN 7). */
    private fun share(links: List<LinkItem>) {
        links.singleOrNull()?.takeIf { it.kind == LinkKind.FILE }?.let { file ->
            write { report(services.sender.sendKept(file.url.removePrefix("kept:"))) }
            return
        }
        val sendable = links.filter { it.kind != LinkKind.FILE }.take(ShareConfig.MAX_SELECTION_SHARE)
        val only = sendable.singleOrNull()
        if (only != null && only.isWeb) {
            state.ask = Ask.Share(only)
            return
        }
        val text = sendable.joinToString("\n\n") { it.title + "\n" + shown(it) }
        if (sendable.isEmpty() || services.sender.sendText(text, null, ShareTarget.ANY_APP) !is Outcome.Ok) say(R.string.share_no_app)
    }
}
