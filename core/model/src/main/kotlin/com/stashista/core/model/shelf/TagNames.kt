package com.stashista.core.model.shelf

import com.stashista.core.model.LinkItem

/** A tag is the last name of a folder the link is in (REDESIGN 3.8). */
object TagNames {
    /** Main folder last; folders the app makes for itself are left out. */
    fun of(link: LinkItem): List<String> = TODO("T5-05b")

    /** The folder that [tag] means for [link]: an existing one from [folders], else a new path in the link's own area. */
    fun pathFor(link: LinkItem, tag: String, folders: Collection<String>): String = TODO("T5-05b")
}
