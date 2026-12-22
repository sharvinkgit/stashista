package com.stashista.core.model.shelf

/** General words, written by us, that suggest at most 2 tags for a text. */
object TagHints {
    val types: Set<String> get() = TODO("T5-05b")
    val occasions: Set<String> get() = TODO("T5-05b")

    fun forText(shelf: Shelf, text: String): List<String> = TODO("T5-05b")
}
