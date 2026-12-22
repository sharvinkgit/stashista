package com.stashista.core.model.shelf

import com.stashista.core.model.LinkItem

object Shelves {
    /** Null = an ordered product: it is in no list. */
    fun of(link: LinkItem): Shelf? = TODO("T5-05a")

    /** The source chip: app, shop, or type name. */
    fun sourceOf(link: LinkItem): String = TODO("T5-05a")
}
