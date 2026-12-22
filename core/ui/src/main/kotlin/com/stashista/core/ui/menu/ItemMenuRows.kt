package com.stashista.core.ui.menu

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.Shelves

/** A row of the three-dot sheet or a button of the selection bar. */
internal enum class MenuRow {
    EDIT, COPY, CART_ADD, CART_REMOVE, SHARE, REMOVE_FROM_COLLECTION, COPY_TO_LIBRARY, MORE, REMOVE,

    // Second page
    SEEN, NOT_SEEN, BROWSER, COLLECTION, MOVE_FOLDER, ADD_FOLDERS, REMOVE_TAG, SEND_TO_AI, TO_SHOPPING, TO_OTHERS,
    REPROCESS, REFRESH_PRICE, ORDERED, NOT_ORDERED, SELECT,
}

internal data class MenuRows(val first: List<MenuRow>, val more: List<MenuRow>)

/** A page on the internet. Everything else is never fetched, sent to AI or opened in the browser. */
internal val LinkItem.isWeb: Boolean
    get() = (kind == LinkKind.LINK || kind == LinkKind.MAP) && url.startsWith("http", ignoreCase = true)

private val LinkItem.isProduct: Boolean get() = kind == LinkKind.LINK && category == LinkCategory.PRODUCT

/** What is already in the library is not offered "Add to my links". */
internal fun Set<SourceAbility>.forMenu(source: FolderSourceRef) =
    if (source == FolderSourceRef.Library) this - SourceAbility.COPY_OUT else this

/** REDESIGN 3.6. [tag] is the folder the item is listed under when that is only a tag. */
internal fun menuRows(link: LinkItem, abilities: Set<SourceAbility>, tag: String? = null): MenuRows {
    val edit = SourceAbility.EDIT_LINKS in abilities
    val organize = SourceAbility.ORGANIZE in abilities
    val first = buildList {
        if (edit) add(MenuRow.EDIT)
        // Others only; a kept file has no address to copy.
        if (Shelves.of(link) == Shelf.OTHERS && link.kind != LinkKind.FILE) add(MenuRow.COPY)
        if (edit && link.isProduct && !link.isOrder) add(if (link.inCart) MenuRow.CART_REMOVE else MenuRow.CART_ADD)
        if (SourceAbility.SHARE in abilities) add(MenuRow.SHARE)
        if (SourceAbility.REMOVE_FROM_PROFILE in abilities) add(MenuRow.REMOVE_FROM_COLLECTION)
        if (SourceAbility.COPY_OUT in abilities) add(MenuRow.COPY_TO_LIBRARY)
    }
    val more = buildList {
        if (edit && link.kind == LinkKind.LINK && link.category != LinkCategory.PRODUCT) {
            add(if (link.seenAt == null) MenuRow.SEEN else MenuRow.NOT_SEEN)
        }
        if (link.isWeb) add(MenuRow.BROWSER)
        if (edit && link.isWeb) add(MenuRow.COLLECTION)
        if (organize) {
            add(MenuRow.MOVE_FOLDER)
            add(MenuRow.ADD_FOLDERS)
            if (tag != null) add(MenuRow.REMOVE_TAG)
        }
        if (link.isWeb) add(MenuRow.SEND_TO_AI)
        if (edit && link.kind == LinkKind.LINK) {
            if (link.category != LinkCategory.PRODUCT && link.category != LinkCategory.SOCIAL && !link.isImage) add(MenuRow.TO_SHOPPING)
            if (link.category != LinkCategory.WEBSITE) add(MenuRow.TO_OTHERS)
        }
        if (edit && link.isWeb) add(MenuRow.REPROCESS)
        if (edit && link.isProduct) {
            add(MenuRow.REFRESH_PRICE)
            add(if (link.isOrder) MenuRow.NOT_ORDERED else MenuRow.ORDERED)
        }
        if (selectionRows(listOf(link), abilities).isNotEmpty()) add(MenuRow.SELECT)
    }
    return MenuRows(
        first + listOfNotNull(MenuRow.MORE.takeIf { more.isNotEmpty() }, MenuRow.REMOVE.takeIf { edit }),
        more,
    )
}

/** What the selection bar offers for the ticked [links]; each action skips the items it does not fit. */
internal fun selectionRows(links: List<LinkItem>, abilities: Set<SourceAbility>): List<MenuRow> = buildList {
    val edit = SourceAbility.EDIT_LINKS in abilities
    // Files go one at a time; among other things they are left out.
    if (SourceAbility.SHARE in abilities && (links.size == 1 || links.any { it.kind != LinkKind.FILE })) add(MenuRow.SHARE)
    if (SourceAbility.ORGANIZE in abilities) {
        add(MenuRow.ADD_FOLDERS)
        add(MenuRow.MOVE_FOLDER)
    }
    if (edit && links.any { it.isWeb }) add(MenuRow.COLLECTION)
    if (edit && links.any { it.isProduct && !it.isOrder && !it.inCart }) add(MenuRow.CART_ADD)
    if (SourceAbility.REMOVE_FROM_PROFILE in abilities) add(MenuRow.REMOVE_FROM_COLLECTION)
    if (SourceAbility.COPY_OUT in abilities) add(MenuRow.COPY_TO_LIBRARY)
    if (edit) add(MenuRow.REMOVE)
}

/** The bar's extra buttons on the Cart and the Orders page. */
internal fun listRows(inCart: Boolean, ordered: Boolean, abilities: Set<SourceAbility>): List<MenuRow> = when {
    SourceAbility.EDIT_LINKS !in abilities -> emptyList()
    inCart -> listOf(MenuRow.CART_REMOVE, MenuRow.ORDERED)
    ordered -> listOf(MenuRow.NOT_ORDERED)
    else -> emptyList()
}
