package com.stashista.core.model.shelf

import com.stashista.core.model.LinkItem

/** The three kinds of lists: Videos, Shopping and Others. */
enum class Shelf { VIDEOS, SHOPPING, OTHERS }

/** One creator or joined person. [key] is "person:7", "youtube:handle" or "name:<lower case>". */
data class CreatorRef(val key: String, val name: String)

enum class ShelfSort { NEWEST, OLDEST, LONGEST, SHORTEST, PRICE_LOW, PRICE_HIGH, NAME, SITE }

enum class Facet { APP, CREATOR, TAGS, LENGTH, SHOP, TYPE, BRAND, OCCASION, MORE_TAGS, STOCK }

/** Inside one [Facet] any pick may match; different filters must all match. */
data class ShelfFilter(
    val query: String = "",
    val sort: ShelfSort = ShelfSort.NEWEST,
    val picks: Map<Facet, Set<String>> = emptyMap(),
    val favourites: Boolean = false,
    val unseen: Boolean = false,
    val short: Boolean = false,
    val minPrice: Double? = null, // null = the handle is at its end
    val maxPrice: Double? = null,
    val currency: String? = null,
)

/** [unknownFrom] = index of the first item whose length or price is not known, for the line above it. */
data class ShelfList(val items: List<LinkItem>, val unknownFrom: Int?, val hiddenOtherCurrency: Int)

data class Choice(val value: String, val count: Int)

/** [known] is false for "Creator not known", "Brand not known" and the like. */
data class Group(val name: String, val known: Boolean, val links: List<LinkItem>)
