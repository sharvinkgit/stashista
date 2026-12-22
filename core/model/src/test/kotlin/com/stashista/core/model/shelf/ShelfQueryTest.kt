package com.stashista.core.model.shelf

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Design sections 4 to 9. */
class ShelfQueryTest {

    private var next = 0L

    private fun link(
        title: String,
        app: String? = null,
        price: String? = null,
        brand: String? = null,
        sec: Int? = null,
        favourite: Boolean = false,
        url: String = "https://shop.example.com/${title.length}",
    ) = LinkItem(
        id = ++next, url = url, canonicalKey = "key$next", title = title, domain = "shop.example.com",
        category = if (app != null) LinkCategory.SOCIAL else LinkCategory.PRODUCT, folderPath = "Shopping/Products",
        socialApp = app, price = price, brand = brand, durationSec = sec, favourite = favourite, createdAt = next, updatedAt = next,
    )

    private val noCreator: (LinkItem) -> CreatorRef? = { null }

    private fun titles(all: List<LinkItem>, shelf: Shelf, f: ShelfFilter) =
        ShelfQuery.list(all, shelf, f, noCreator).items.map { it.title }

    @Test
    fun searchFindsABuiltInTagByEitherWord() {
        val all = listOf(link("dress").copy(folderPath = "Shopping/Party"), link("mug"))
        TagNames.shownAs = { if (it == "Party") "पार्टी" else null }
        try {
            for (word in listOf("party", "पार्टी")) assertEquals(listOf("dress"), titles(all, Shelf.SHOPPING, ShelfFilter(query = word)), word)
        } finally {
            TagNames.shownAs = { null }
        }
    }

    @Test
    fun shelvesAndSources() {
        val video = link("v", app = "YouTube")
        listOf(
            Triple(video, Shelf.VIDEOS, "YouTube"),
            Triple(link("w", app = "WhatsApp"), Shelf.OTHERS, "Websites"),
            Triple(link("p"), Shelf.SHOPPING, "Example"),
            Triple(video.copy(kind = LinkKind.PHONE), Shelf.OTHERS, "Phone numbers"),
            Triple(link("o").copy(isOrder = true), null, "Example"),
        ).forEach { (link, shelf, source) ->
            assertEquals(shelf, Shelves.of(link), link.title)
            assertEquals(source, Shelves.sourceOf(link), link.title)
        }
    }

    private val videos = listOf(
        link("short", app = "YouTube", sec = 59, favourite = true),
        link("two", app = "YouTube", sec = 120),
        link("reel", app = "Instagram", sec = 600),
        link("shorts", app = "YouTube", url = "https://youtube.com/shorts/a"),
        link("long", app = "Facebook", sec = 1_200),
    )

    @Test
    fun anyPickInsideOneFilterAndAllFiltersTogether() {
        val apps = ShelfFilter(picks = mapOf(Facet.APP to setOf("Instagram", "Facebook")))
        assertEquals(listOf("long", "reel"), titles(videos, Shelf.VIDEOS, apps))
        assertEquals(emptyList(), titles(videos, Shelf.VIDEOS, apps.copy(favourites = true)))
        assertEquals(listOf("shorts", "reel", "short"), titles(videos, Shelf.VIDEOS, ShelfFilter(short = true)))
        // The counts of a filter ignore its own picks and keep the others.
        assertEquals(
            listOf(Choice("YouTube", 3), Choice("Facebook", 1), Choice("Instagram", 1)),
            ShelfQuery.choices(videos, Shelf.VIDEOS, apps, Facet.APP, noCreator),
        )
        assertEquals(
            listOf(Choice("5 to 20 minutes", 1), Choice("Over 20 minutes", 1)),
            ShelfQuery.choices(videos, Shelf.VIDEOS, apps, Facet.LENGTH, noCreator),
        )
    }

    @Test
    fun unknownLengthsComeLast() {
        val longest = ShelfQuery.list(videos, Shelf.VIDEOS, ShelfFilter(sort = ShelfSort.LONGEST), noCreator)
        assertEquals(listOf("long", "reel", "two", "short", "shorts"), longest.items.map { it.title })
        assertEquals(4, longest.unknownFrom)
        assertEquals(
            listOf("short", "two", "reel", "long", "shorts"),
            titles(videos, Shelf.VIDEOS, ShelfFilter(sort = ShelfSort.SHORTEST)),
        )
        assertNull(ShelfQuery.list(videos, Shelf.VIDEOS, ShelfFilter(), noCreator).unknownFrom)
    }

    private val goods = listOf(
        link("Kay Beauty kajal", price = "₹300"),
        link("Kay lipstick", price = "₹900", brand = "Kay"),
        link("Kay Beauty blush", price = "₹600", brand = "Kay Beauty"),
        link("Kayak paddle", price = "$5"),
        link("Lamp"),
    )

    @Test
    fun priceRangeSortAndCurrency() {
        val low = ShelfQuery.list(goods, Shelf.SHOPPING, ShelfFilter(sort = ShelfSort.PRICE_LOW), noCreator)
        assertEquals(listOf("Kay Beauty kajal", "Kay Beauty blush", "Kay lipstick", "Kayak paddle", "Lamp"), low.items.map { it.title })
        assertEquals(4, low.unknownFrom)
        val ranged = ShelfQuery.list(goods, Shelf.SHOPPING, ShelfFilter(maxPrice = 600.0), noCreator)
        assertEquals(listOf("Kay Beauty blush", "Kay Beauty kajal"), ranged.items.map { it.title })
        assertEquals(1, ranged.hiddenOtherCurrency)
    }

    @Test
    fun longestKnownBrandAndNotKnownLast() {
        assertEquals(
            listOf("Kay Beauty" to 2, "Kay" to 1, "Brand not known" to 2),
            ShelfQuery.groups(goods, Shelf.SHOPPING, Facet.BRAND, noCreator).map { it.name to it.links.size },
        )
        val maker = CreatorRef("youtube:a", "A")
        val groups = ShelfQuery.groups(videos, Shelf.VIDEOS, Facet.CREATOR) { if (it.title == "long") maker else null }
        assertEquals(listOf("A" to true, "Creator not known" to false), groups.map { it.name to it.known })
    }

    @Test
    fun textSearchElsewhereTagChoicesAndUnder() {
        val tagged = goods + link("Desk lamp", price = "₹500").copy(folderPath = "Home decor", brand = "Glow")
        assertEquals(listOf("Desk lamp", "Lamp"), titles(tagged, Shelf.SHOPPING, ShelfFilter(query = "lamps")))
        assertEquals(listOf("Desk lamp"), titles(tagged, Shelf.SHOPPING, ShelfFilter(query = "glo")))
        assertEquals(mapOf(Shelf.SHOPPING to 2), ShelfQuery.elsewhere(tagged + videos, Shelf.VIDEOS, "lamp", noCreator))
        val tags = ShelfQuery.choices(tagged, Shelf.SHOPPING, ShelfFilter(query = "desk"), Facet.TAGS, noCreator)
        assertEquals(TagNames.of(tagged.last()).map { Choice(it, 1) }.toSet(), tags.toSet())
        assertEquals(true, tags.isNotEmpty())
        val under = ShelfFilter(maxPrice = ShelfQuery.priceUnder(500.0))
        assertEquals(listOf("Kay Beauty kajal"), titles(tagged, Shelf.SHOPPING, under))
    }

    @Test
    fun priceSteps() {
        listOf(
            listOf(86.0, 210.0) to listOf(86.0, 100.0, 150.0, 200.0, 210.0),
            listOf(950.0, 2_300.0) to
                listOf(950.0, 1_000.0, 1_100.0, 1_200.0, 1_300.0, 1_400.0, 1_500.0, 1_600.0, 1_700.0, 1_800.0, 1_900.0, 2_000.0, 2_250.0, 2_300.0),
            listOf(9_000.0, 15_000.0) to listOf(9_000.0, 9_500.0, 10_000.0, 12_500.0, 15_000.0),
            listOf(500.0, 500.0) to listOf(500.0),
            emptyList<Double>() to emptyList<Double>(),
        ).forEach { (prices, stops) -> assertEquals(stops, ShelfQuery.priceStops(prices)) }
    }
}
