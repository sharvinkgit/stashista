package com.stashista.core.model.shelf

import com.stashista.core.model.LinkItem

object ShelfQuery {
    fun list(all: List<LinkItem>, shelf: Shelf, f: ShelfFilter, creatorOf: (LinkItem) -> CreatorRef?): ShelfList =
        TODO("T5-05a")

    /** The counts ignore the picks of [facet] itself. */
    fun choices(
        all: List<LinkItem>,
        shelf: Shelf,
        f: ShelfFilter,
        facet: Facet,
        creatorOf: (LinkItem) -> CreatorRef?,
    ): List<Choice> = TODO("T5-05a")

    /** Fullest first, "not known" last. */
    fun groups(all: List<LinkItem>, shelf: Shelf, by: Facet, creatorOf: (LinkItem) -> CreatorRef?): List<Group> =
        TODO("T5-05a")

    /** How many links in the other lists match [query]. */
    fun elsewhere(all: List<LinkItem>, not: Shelf, query: String, creatorOf: (LinkItem) -> CreatorRef?): Map<Shelf, Int> =
        TODO("T5-05a")

    /** Cheapest to dearest, in the steps of REDESIGN 5.2. */
    fun priceStops(prices: List<Double>): List<Double> = TODO("T5-05a")
}
