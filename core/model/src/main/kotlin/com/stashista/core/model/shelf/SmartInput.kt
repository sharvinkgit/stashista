package com.stashista.core.model.shelf

import com.stashista.core.model.ItemDraft
import com.stashista.core.model.LinkKind

sealed interface Detected {
    data class Link(val url: String, val shelf: Shelf, val kind: LinkKind, val name: String) : Detected
    data class Item(val draft: ItemDraft) : Detected
    data class Unknown(val text: String) : Detected
}

/** Reads typed or pasted text, which is untrusted input. Order: email, links, phone, address, unknown. */
object SmartInput {
    fun detect(text: String): List<Detected> = TODO("T5-05b")
    fun nameFrom(url: String): String = TODO("T5-05b")
}
