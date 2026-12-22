package com.stashista.core.ui.menu

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.SourceAbility
import com.stashista.core.ui.sampleLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Which rows for which item (REDESIGN 3.6). */
class ItemMenuTest {
    private val library = SourceAbility.entries.toSet() - SourceAbility.REMOVE_FROM_PROFILE - SourceAbility.COPY_OUT
    private val video = sampleLink()
    private val product = sampleLink(2, "Cooker", "https://shop.example/p/1", "shop.example", LinkCategory.PRODUCT, "Shopping")
    private fun item(kind: LinkKind, url: String) =
        sampleLink(3, "Thing", url, "", LinkCategory.WEBSITE, "Websites").copy(kind = kind, detail = "what it says")

    private fun first(link: LinkItem) = menuRows(link, library).first
    private val others = listOf(MenuRow.EDIT, MenuRow.COPY, MenuRow.SHARE, MenuRow.MORE, MenuRow.REMOVE)

    @Test fun videoProductAndOthersHaveTheirOwnFirstPage() {
        assertEquals(listOf(MenuRow.EDIT, MenuRow.SHARE, MenuRow.MORE, MenuRow.REMOVE), first(video))
        assertEquals(listOf(MenuRow.EDIT, MenuRow.CART_ADD, MenuRow.SHARE, MenuRow.MORE, MenuRow.REMOVE), first(product))
        assertEquals(MenuRow.CART_REMOVE, first(product.copy(inCart = true))[1])
        assertEquals(others, first(item(LinkKind.PHONE, "tel:000")))
        assertEquals(listOf(MenuRow.EDIT, MenuRow.SHARE, MenuRow.MORE, MenuRow.REMOVE), first(item(LinkKind.FILE, "kept:abc")))
    }

    @Test fun whatIsNotAWebPageIsNeverReadSentOrOpenedInTheBrowser() {
        val folderRows = listOf(MenuRow.MOVE_FOLDER, MenuRow.ADD_FOLDERS, MenuRow.SELECT)
        listOf(
            item(LinkKind.PHONE, "tel:000"), item(LinkKind.EMAIL, "mailto:a@b.example"),
            item(LinkKind.MAP, "geo:0,0?q=park"), item(LinkKind.FILE, "kept:abc"),
        ).forEach { assertEquals(it.kind.name, folderRows, menuRows(it, library).more) }
        val web = menuRows(item(LinkKind.MAP, "https://maps.example/park"), library).more
        assertEquals(
            listOf(
                MenuRow.BROWSER, MenuRow.COLLECTION, MenuRow.MOVE_FOLDER, MenuRow.ADD_FOLDERS,
                MenuRow.SEND_TO_AI, MenuRow.REPROCESS, MenuRow.SELECT,
            ),
            web,
        )
    }

    @Test fun secondPageFollowsTheOldRules() {
        assertEquals(
            listOf(
                MenuRow.BROWSER, MenuRow.COLLECTION, MenuRow.MOVE_FOLDER, MenuRow.ADD_FOLDERS, MenuRow.REMOVE_TAG,
                MenuRow.SEND_TO_AI, MenuRow.TO_OTHERS, MenuRow.REPROCESS, MenuRow.REFRESH_PRICE, MenuRow.ORDERED, MenuRow.SELECT,
            ),
            menuRows(product, library, tag = "Cooking").more,
        )
        assertEquals(MenuRow.SEEN, menuRows(video, library).more.first())
        assertFalse(MenuRow.TO_SHOPPING in menuRows(video, library).more)
    }

    @Test fun aReceivedListOnlyOffersWhatItAllows() {
        val rows = menuRows(video, setOf(SourceAbility.COPY_OUT))
        assertEquals(listOf(MenuRow.COPY_TO_LIBRARY, MenuRow.MORE), rows.first)
        assertEquals(listOf(MenuRow.BROWSER, MenuRow.SEND_TO_AI, MenuRow.SELECT), rows.more)
    }

    @Test fun theBarOffersWhatFitsTheTickedItems() {
        assertEquals(
            listOf(MenuRow.SHARE, MenuRow.ADD_FOLDERS, MenuRow.MOVE_FOLDER, MenuRow.COLLECTION, MenuRow.CART_ADD, MenuRow.REMOVE),
            selectionRows(listOf(video, product), library),
        )
        assertEquals(
            listOf(MenuRow.SHARE, MenuRow.ADD_FOLDERS, MenuRow.MOVE_FOLDER, MenuRow.REMOVE),
            selectionRows(listOf(item(LinkKind.FILE, "kept:abc")), library),
        )
    }
}
