package com.stashista.core.data

import com.stashista.core.model.FolderSource
import com.stashista.core.model.SharedLink
import com.stashista.core.model.SharedPrice
import com.stashista.core.model.SharedProfile
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.TagSource
import com.stashista.core.model.Outcome
import com.stashista.core.model.fake.FakeStagedImport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

fun sharedLink(url: String, vararg folders: String, price: SharedPrice? = null) = SharedLink(
    url = url, title = "T $url", description = "", category = LinkCategory.WEBSITE, folders = folders.toList(),
    siteName = null, price = price, creator = null, imageUrl = null,
)

fun sharedProfile(owner: String = "asha", name: String? = "Skincare", library: Boolean = false, date: String = "2026-12-15") =
    SharedProfile(library, "ab".repeat(16), owner, name, "about it", date, null)

@RunWith(RobolectricTestRunner::class)
class MyProfileFolderSourceContractTest : FolderSourceContract() {
    private lateinit var env: Env
    private var profileId = 0L

    override suspend fun source(): FolderSource {
        env = Env(CoroutineScope(Dispatchers.Unconfined))
        val a = env.links.save(link("https://a.test/1", folder = "Social/Instagram")).id
        env.links.addTag(listOf(a), "Shopping/Products", TagSource.USER)
        env.links.save(link("https://a.test/not-in-profile", folder = "Other"))
        profileId = (env.profiles.create("Mine", "", null) as Outcome.Ok).value
        env.profiles.addLinks(profileId, listOf(a))
        return MyProfileFolderSource(env.db, env.links, profileId)
    }

    override val expectedAbilities = setOf(
        SourceAbility.EDIT_LINKS, SourceAbility.SHARE, SourceAbility.REMOVE_FROM_PROFILE, SourceAbility.PICTURES_AT_ONCE,
    )

    override fun noise() = env.db.notifyChanged("my_profile_links", "folders", "my_profiles")
    override suspend fun change() {
        val id = env.links.save(link("https://a.test/${System.nanoTime()}", folder = "Other")).id
        env.profiles.addLinks(profileId, listOf(id))
    }
    override suspend fun removeSource(): Boolean { env.profiles.delete(profileId); return true }

    @Test
    fun onlyTheProfilesLinksAndTheirFoldersAreShown() = runTest {
        val s = source()
        assertEquals(listOf("https://a.test/1"), s.observeLinks(null).first().map { it.url })
        val paths = s.observeTree().first().nodes.map { it.path }
        assertTrue("Social" in paths && "Social/Instagram" in paths && "Shopping/Products" in paths)
        assertFalse("Other" in paths)
        assertTrue(SourceAbility.REMOVE_FROM_PROFILE in s.abilities)
    }
}

@RunWith(RobolectricTestRunner::class)
class SavedProfileFolderSourceContractTest : FolderSourceContract() {
    private lateinit var env: Env
    private var savedId = 0L

    override suspend fun source(): FolderSource {
        env = Env(CoroutineScope(Dispatchers.Unconfined))
        val staged = FakeStagedImport(
            sharedProfile(),
            listOf(sharedLink("https://a.test/1", "Social/Instagram", "Shopping/Products"), sharedLink("https://a.test/2", "Other")),
            folders = listOf("Social/Instagram", "Shopping/Products", "Other", "Empty/Folder"),
        )
        savedId = (env.profiles.saveSnapshot(staged) as Outcome.Ok).value.id
        return SavedProfileFolderSource(env.db, savedId, picturesAtOnce = false)
    }

    override val expectedAbilities = setOf(SourceAbility.COPY_OUT, SourceAbility.SHARE)

    override fun noise() = env.db.notifyChanged("saved_links", "saved_folders", "saved_profiles")
    override suspend fun change() {
        env.db.write("saved_links") { d ->
            d.execSQL(
                "INSERT INTO saved_links(profile_id, url, title, category, folders) VALUES(?, ?, 't', 'WEBSITE', '[\"Other\"]')",
                arrayOf<Any>(savedId, "https://a.test/${System.nanoTime()}"),
            )
        }
    }
    override suspend fun removeSource(): Boolean { env.profiles.deleteSaved(savedId); return true }

    @Test
    fun emptyFoldersAreShownAndRowsAreNegativeAndPricesAreText() = runTest {
        val s = source()
        assertTrue("Empty/Folder" in s.observeTree().first().nodes.map { it.path })
        assertEquals(0, s.observeTree().first().nodes.first { it.path == "Empty/Folder" }.totalLinks)
        val links = s.observeLinks(null).first()
        assertTrue(links.all { it.id < 0 && it.createdAt == it.updatedAt })
        val first = links.first { it.url.endsWith("/1") }
        assertEquals("Social/Instagram", first.folderPath)
        assertEquals(listOf("Shopping/Products"), first.tags.map { it.folderPath })
        assertTrue(first.tags.all { it.source == TagSource.USER })
        assertFalse(SourceAbility.PICTURES_AT_ONCE in s.abilities)
    }

    @Test
    fun priceBecomesDisplayText() = runTest {
        val e = Env(CoroutineScope(Dispatchers.Unconfined))
        val price = SharedPrice("1299", "1999", "INR", sold = true, approx = true)
        val id = (e.profiles.saveSnapshot(FakeStagedImport(sharedProfile(), listOf(sharedLink("https://s.test/p", "Shop", price = price)))) as Outcome.Ok).value.id
        val item = SavedProfileFolderSource(e.db, id, false).observeLinks(null).first().single()
        assertEquals("₹1,299", item.price)
        assertEquals("₹1,999", item.originalPrice)
        assertTrue(item.soldOut && item.priceApprox)
    }
}
