package com.stashista.core.model.fake

import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.FolderDeleteMode
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Outcome
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveSource
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretRead
import com.stashista.core.model.SharedProfile
import com.stashista.core.model.TagSource
import com.stashista.core.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FakeAppServicesTest {
    private val services = FakeAppServices()
    private val links = services.links

    private fun TestScope.collect(flow: Flow<*>): List<Any?> {
        val values = mutableListOf<Any?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.toList(values) }
        return values
    }

    private suspend fun save(link: LinkItem) = links.save(link).id

    @Test
    fun `flows send the current value at once, then only real changes`() = runTest {
        val products = collect(links.observeProducts())
        assertEquals(listOf(emptyList<LinkItem>()), products)

        save(fakeLink("https://a.com"))
        assertEquals("a website is not a product: nothing new", 1, products.size)

        save(fakeLink("https://shop.com/p", category = LinkCategory.PRODUCT))
        assertEquals(2, products.size)
    }

    @Test
    fun `mutate is atomic`() = runTest {
        val id = save(fakeLink("https://a.com", title = "0"))

        withContext(Dispatchers.Default) {
            repeat(1000) { launch { links.mutate(id) { it.copy(title = (it.title.toInt() + 1).toString()) } } }
        }

        assertEquals("1000", links.get(id)?.title)
    }

    @Test
    fun `mutate keeps the address and returns null for a deleted link`() = runTest {
        val id = save(fakeLink("https://a.com"))

        val stored = links.mutate(id) { it.copy(id = 99, url = "https://b.com", canonicalKey = "b") }
        assertEquals(id to "https://a.com", stored?.id to stored?.url)

        links.delete(listOf(id))
        assertNull(links.mutate(id) { it.copy(title = "late") })
    }

    @Test
    fun `IDs are never reused`() = runTest {
        val first = save(fakeLink("https://a.com"))
        links.delete(listOf(first))

        assertTrue(save(fakeLink("https://b.com")) > first)
    }

    @Test
    fun `saving again keeps the ID, cart and locked title`() = runTest {
        val id = save(fakeLink("https://a.com"))
        links.setTitle(id, "Mine")
        links.setInCart(listOf(id), true)

        val again = links.save(fakeLink("https://a.com", title = "From the page"))

        assertEquals(id, again.id)
        assertEquals(false, again.isNew)
        assertEquals("Mine" to true, links.get(id)?.let { it.title to it.inCart })
    }

    @Test
    fun `save finishes the queue row and queues the AI item under the new ID`() = runTest {
        val pendingId = services.pending.add("https://a.com", null, null)
        val forAi = AiItem(0, "a", "https://a.com", "A", "", "", LinkCategory.WEBSITE, emptyList())

        val id = links.save(fakeLink("https://a.com"), finishedPendingId = pendingId, forAi = forAi).id

        assertEquals(0, services.pending.observeCount().first())
        assertEquals(listOf(id), services.aiStore.nextBatch(AiJob.SORT, 20, now = 0).map { it.item.linkId })
    }

    @Test
    fun `deleting sends the deleted keys`() = runTest {
        val keys = collect(links.deletedKeys)
        val id = save(fakeLink("https://a.com"))

        links.delete(listOf(id))

        assertEquals(listOf(setOf("https://a.com")), keys)
    }

    @Test
    fun `copying skips known links and returns the library IDs of both kinds`() = runTest {
        val known = save(fakeLink("https://a.com"))

        val result = links.addNew(listOf("https://a.com", "https://b.com", "https://b.com").map { fakeLink(it) })

        assertEquals(1 to 2, result.added to result.alreadySaved)
        assertEquals(known, result.linkIds.first())
        assertEquals(2, result.linkIds.size)
    }

    @Test
    fun `renaming a folder moves its links and merges into an existing folder`() = runTest {
        services.folders.ensure("Shopping/Shoes")
        services.folders.ensure("Shopping/Boots")
        val id = save(fakeLink("https://a.com", folderPath = "Shopping/Boots"))
        links.addTag(listOf(id), "Shopping/Shoes", TagSource.USER)

        val result = services.folders.rename("shopping/boots", "Shoes")

        assertEquals(Outcome.Ok("Shopping/Shoes"), result)
        assertEquals(listOf("Shopping", "Shopping/Shoes"), services.folders.paths())
        val link = links.get(id)
        assertEquals("Shopping/Shoes", link?.folderPath)
        assertEquals("the tag equal to the main folder is gone", emptyList<Any>(), link?.tags)
    }

    @Test
    fun `deleting a folder with its links keeps links only tagged there`() = runTest {
        services.folders.ensure("Old")
        val inside = save(fakeLink("https://a.com", folderPath = "Old"))
        val tagged = save(fakeLink("https://b.com", folderPath = "Websites"))
        links.addTag(listOf(tagged), "Old", TagSource.USER)

        assertEquals(1 to 1, services.folders.deleteImpact("Old").let { it.mainLinks to it.taggedOnlyLinks })
        services.folders.delete("Old", FolderDeleteMode.DELETE_LINKS)

        assertNull(links.get(inside))
        assertEquals(emptyList<Any>(), links.get(tagged)?.tags)
    }

    @Test
    fun `the library source counts each link once per folder`() = runTest {
        val id = save(fakeLink("https://a.com", folderPath = "A/B"))
        links.addTag(listOf(id), "A", TagSource.USER)

        val tree = services.folderSources.open(FolderSourceRef.Library).observeTree().first()

        assertEquals(listOf("A" to 1, "A/B" to 1), tree.nodes.map { it.path to it.totalLinks })
        assertNull(services.folderSources.open(FolderSourceRef.SavedProfile(5)).observeInfo().first())
    }

    @Test
    fun `a queued save is on disk when submit returns`() = runTest {
        val result = services.pipeline.submit(SaveRequest("https://a.com", SaveSource.SHARE))

        assertEquals(SaveResult.Queued, result)
        assertEquals(listOf("https://a.com"), services.pending.observeAll().first().map { it.url })
    }

    @Test
    fun `parts can be replaced by name`() = runTest {
        val loading = FakeAppServices(settings = FakeSettingsRepository(null))
        assertNull(loading.settings.settings.value)

        services.settings.update { it.copy(themeMode = ThemeMode.DARK) }
        assertEquals(ThemeMode.DARK, services.settings.settings.value?.themeMode)
    }

    @Test
    fun `my profiles count only links that still exist and stop at three`() = runTest {
        val profile = (services.profiles.create("Asha", "", null) as Outcome.Ok).value
        val id = save(fakeLink("https://a.com"))
        services.profiles.addLinks(profile, listOf(id, 999))
        services.profiles.create("Two", "", null)
        services.profiles.create("Three", "", null)

        assertEquals(1, services.profiles.observeMine().first().first().linkCount)
        assertTrue(services.profiles.create("Four", "", null) is Outcome.Failed)
    }

    @Test
    fun `a sealed secret opens only at its own place and not after destroy`() = runTest {
        val store = FakeSecretStore()
        val sealed = (store.seal(SecretPurpose.API_KEYS, "api_keys/1/secret", "gsk") as Outcome.Ok).value

        assertEquals(SecretRead.Ok("gsk"), store.open(SecretPurpose.API_KEYS, "api_keys/1/secret", sealed))
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, "api_keys/2/secret", sealed))
        store.destroy(SecretPurpose.API_KEYS)
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, "api_keys/1/secret", sealed))
    }

    @Test
    fun `snapshot titles follow the contract rule`() = runTest {
        fun staged(library: Boolean) = FakeStagedImport(
            SharedProfile(library, "ab".repeat(16), "asha", if (library) null else "Shoes", null, "2026-12-16", null),
        )
        val titles = List(3) { (services.profiles.saveSnapshot(staged(false)) as Outcome.Ok).value.title } +
            (services.profiles.saveSnapshot(staged(true)) as Outcome.Ok).value.title

        assertEquals(listOf("asha Shoes", "asha Shoes 2026-12-16", "asha Shoes 2026-12-16 (2)", "asha library"), titles)
        val saved = services.profiles.observeSaved().first().first()
        assertEquals("ab".repeat(16), saved.shareId)
        services.profiles.setSavedPhoto(saved.id, "p.jpg")
        assertEquals("p.jpg", services.profiles.saved(saved.id)?.photoFile)
    }

    @Test
    fun `profile link IDs come newest first`() = runTest {
        val profile = (services.profiles.create("Asha", "", null) as Outcome.Ok).value
        val old = save(fakeLink("https://a.com", createdAt = 1))
        val new = save(fakeLink("https://b.com", createdAt = 2))
        save(fakeLink("https://c.com", createdAt = 3))
        services.profiles.addLinks(profile, listOf(old, new))

        assertEquals(listOf(new, old), services.profiles.linkIds(profile))
        assertEquals(32, services.profiles.mine(profile)?.shareId?.length)
    }
}
