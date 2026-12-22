package com.stashista.core.ui.shelf

import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.Creator
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.shelf.CreatorRef
import com.stashista.core.model.shelf.Facet
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter
import com.stashista.core.model.shelf.ShelfSort
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ShelfHolderTest {
    private fun product(n: Long, shop: String, price: String) = LinkItem(
        id = n, url = "https://$shop/$n", canonicalKey = "k$n", title = "Thing $n", domain = shop,
        category = LinkCategory.PRODUCT, folderPath = "Shopping/Products", price = price, createdAt = n, updatedAt = n,
    )

    private suspend fun services() = FakeAppServices(links = FakeLinkRepository()).also { s ->
        (s.links as FakeLinkRepository).update {
            listOf(product(1, "alpha.example", "₹90"), product(2, "beta.example", "₹400"), product(3, "beta.example", "$7"))
        }
    }

    private fun TestScope.holder(services: FakeAppServices, saved: SavedStateHandle) =
        ShelfHolder(services, Shelf.SHOPPING, saved, backgroundScope, UnconfinedTestDispatcher(testScheduler))

    /** What a new process gets: the same values after serialisation. */
    private fun SavedStateHandle.afterProcessDeath() = SavedStateHandle(
        keys().associateWith { key ->
            val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).writeObject(get<Any>(key)) }.toByteArray()
            ObjectInputStream(ByteArrayInputStream(bytes)).readObject()
        },
    )

    private suspend fun ShelfHolder.ids() = (list.first { it is Load.Ready } as Load.Ready).value.items.map { it.id }

    @Test fun listsFiltersAndComesBack() = runTest {
        val services = services()
        val saved = SavedStateHandle()
        val first = holder(services, saved)
        assertEquals(listOf(3L, 2L, 1L), first.ids())
        val shop = first.groups(Facet.SHOP).first().first().name // the fullest
        first.setSource(shop)
        first.update { it.copy(sort = ShelfSort.OLDEST, favourites = false, minPrice = 100.0, currency = "₹") }
        first.keepPlace(ScrollPlace(4, 20))

        val again = holder(services, saved.afterProcessDeath())
        assertEquals(first.filter.value, again.filter.value)
        assertEquals(shop, again.source)
        assertEquals(ScrollPlace(4, 20), again.place)
        assertEquals(listOf(2L), again.ids())
    }

    @Test fun aTagReplacesFiltersAndRemovingItReturnsToTheOldPlace() = runTest {
        val services = services()
        val saved = SavedStateHandle()
        val first = holder(services, saved)
        first.toggle(Facet.BRAND, "Brand not known")
        val old = first.filter.value
        first.pickTag("Lamp", ScrollPlace(2, 5))
        assertEquals(ShelfFilter(picks = mapOf(Facet.TAGS to setOf("Lamp"))), first.filter.value)
        assertEquals(ScrollPlace(), first.place)

        val again = holder(services, saved.afterProcessDeath())
        assertEquals("Lamp", again.tag.value)
        assertEquals(ScrollPlace(2, 5), again.removeTag())
        assertEquals(old, again.filter.value)
        assertNull(again.tag.value)
    }

    @Test fun theSwitchKeepsSourceAndSortAndClearAllKeepsSort() = runTest {
        val h = holder(services(), SavedStateHandle())
        h.setSource("Beta")
        h.update { it.copy(sort = ShelfSort.PRICE_LOW, favourites = true) }
        h.switched()
        assertEquals(ShelfFilter(sort = ShelfSort.PRICE_LOW, picks = mapOf(Facet.SHOP to setOf("Beta"))), h.filter.value)
        h.clearAll()
        assertEquals(ShelfFilter(sort = ShelfSort.PRICE_LOW), h.filter.value)
    }

    @Test fun priceStopsUseOneCurrency() = runTest {
        val prices = holder(services(), SavedStateHandle()).prices.first()
        assertEquals("₹", prices.currency)
        assertEquals(listOf("₹", "$"), prices.currencies)
        assertEquals(90.0, prices.stops.first(), 0.0)
        assertEquals(400.0, prices.stops.last(), 0.0)
    }

    @Test fun creators() {
        val of = creatorLookup(
            listOf(
                Creator("youtube:a", "YouTube", "a", "Ana", "https://y.example/a", personId = 7),
                Creator("instagram:b", "Instagram", "b", null, "https://i.example/b", personId = 7),
                Creator("instagram:c", "Instagram", "c", null, "https://i.example/c"),
            ),
        )
        val link = product(1, "alpha.example", "₹1")
        assertEquals(CreatorRef("person:7", "Ana"), of(link.copy(creatorId = "instagram:b")))
        assertEquals(CreatorRef("instagram:c", "c"), of(link.copy(creatorId = "instagram:c")))
        assertEquals(CreatorRef("name:zed", "Zed"), of(link.copy(creatorId = "youtube:a", creatorName = " Zed ")))
        assertNull(of(link))
    }
}
