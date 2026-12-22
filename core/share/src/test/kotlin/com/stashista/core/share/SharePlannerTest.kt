package com.stashista.core.share

import com.stashista.core.model.AppSettings
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkTag
import com.stashista.core.model.Outcome
import com.stashista.core.model.PrivacyWarning
import com.stashista.core.model.SavedProfile
import com.stashista.core.model.StagedImport
import com.stashista.core.model.TagSource
import com.stashista.core.model.fake.FakeFolderSource
import com.stashista.core.model.fake.FakeFolderSources
import com.stashista.core.model.fake.FakeProfileRepository
import com.stashista.core.model.fake.FakeSettingsRepository
import com.stashista.core.model.fake.FakeStagedImport
import com.stashista.core.model.fake.fakeLink
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SharePlannerTest {

    private val out = Files.createTempDirectory("out").toFile()
    private val photos = Files.createTempDirectory("photos").toFile()
    private val sources = FakeFolderSources()
    private val profiles = FakeProfileRepository()
    private val settings = FakeSettingsRepository(AppSettings(username = "asha"))
    private var now = System.currentTimeMillis()
    private val planner = DefaultSharePlanner(sources, profiles, settings, { out }, { it.path }, { photos }, { now })
    private val bench = ReadBench()

    private fun item(id: Long, url: String, folder: String, vararg tags: String, kind: LinkKind = LinkKind.LINK): LinkItem =
        fakeLink(url, folderPath = folder).copy(id = id, kind = kind, tags = tags.map { LinkTag(it, TagSource.USER, 0) })

    private fun source(ref: FolderSourceRef, vararg links: LinkItem) {
        sources.sources[ref] = FakeFolderSource(ref, emptySet(), flowOf(null), flowOf(links.toList()))
    }

    private suspend fun send(ref: FolderSourceRef, folders: Set<String>, ids: Set<Long>, photo: Boolean = false): StagedImport =
        bench.ok(File((planner.createFile(planner.plan(ref), folders, ids, photo) as Outcome.Ok).value).readBytes())

    private suspend fun urls(staged: StagedImport) = staged.links().toList().map { it.url }

    @Test
    fun thingsThatAreNotWebLinksAreLeftOutAndCounted() = runBlocking {
        source(
            FolderSourceRef.Library,
            item(1, "https://a.example/1", "Web"),
            item(2, "tel:+10000000000", "Numbers", kind = LinkKind.PHONE), item(3, "mailto:a@b.example", "Web", kind = LinkKind.EMAIL),
            item(4, "geo:0,0?q=x", "Web", kind = LinkKind.MAP), item(5, "kept:ab", "Web", kind = LinkKind.FILE),
            item(6, "https://maps.example/x", "Web", kind = LinkKind.MAP),
        )
        val plan = planner.plan(FolderSourceRef.Library)
        assertEquals(4, plan.leftOut)
        assertEquals(listOf(1L, 6L), plan.links.map { it.id })
        assertEquals(listOf("Web" to 2), plan.tree.nodes.map { it.path to it.totalLinks }) // "Numbers" is not named
        val staged = send(FolderSourceRef.Library, setOf("Web", "Numbers"), (1L..6L).toSet())
        assertEquals(listOf("https://a.example/1", "https://maps.example/x"), urls(staged))
        assertEquals(listOf("Web"), staged.folders())
    }

    @Test
    fun untickedFoldersStayHome() = runBlocking {
        source(
            FolderSourceRef.Library,
            item(1, "https://a.example/1", "Shop"), item(2, "https://a.example/2", "Shop/Gifts"),
            item(3, "https://a.example/3", "Shop/Gifts", "Ideas"), item(4, "https://a.example/4", "Shop"),
        )
        val staged = send(FolderSourceRef.Library, setOf("Shop", "Ideas"), setOf(1, 2, 3))
        // 2: its folder is unticked, though the parent is ticked. 3 stays through its tag. 4 was unticked itself.
        assertEquals(listOf("https://a.example/1", "https://a.example/3"), urls(staged))
        assertEquals(listOf("Ideas", "Shop"), staged.folders())
        assertEquals(listOf("Ideas"), staged.links().toList()[1].folders)
        val plan = planner.plan(FolderSourceRef.Library)
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), planner.createFile(plan, emptySet(), setOf(1), false))
    }

    @Test
    fun privateLinksAreListed() = runBlocking {
        source(FolderSourceRef.Library, item(1, "https://a.example/?token=x", "A"), item(2, "http://192.168.1.4/", "A"), item(3, "https://a.example/?utm_source=x", "A"))
        assertEquals(
            mapOf(1L to PrivacyWarning.SECRET_IN_URL, 2L to PrivacyWarning.LOCAL_ADDRESS),
            planner.plan(FolderSourceRef.Library).warnings,
        )
    }

    @Test
    fun aNameIsNeededAndALibraryGetsANewIdEachTime() = runBlocking {
        source(FolderSourceRef.Library, item(1, "https://a.example/1", "A"))
        val first = send(FolderSourceRef.Library, setOf("A"), setOf(1)).profile
        assertEquals(listOf(true, "asha", null), listOf(first.library, first.owner, first.name))
        assertNotEquals(first.id, send(FolderSourceRef.Library, setOf("A"), setOf(1)).profile.id)

        settings.update { it.copy(username = null) }
        assertEquals(
            Outcome.Failed(Failure.EMPTY_NAME),
            planner.createFile(planner.plan(FolderSourceRef.Library), setOf("A"), setOf(1), false),
        )
        now += 25 * 60 * 60_000
        planner.deleteOldFiles()
        assertEquals("files older than a day are gone", 0, out.list()!!.size)
    }

    @Test
    fun theOwnerAndIdOfAReceivedCollectionStay() = runBlocking {
        val received = FakeStagedImport(profile().copy(owner = "sana"), listOf(link()))
        val saved: SavedProfile = (profiles.saveSnapshot(received) as Outcome.Ok).value
        val ref = FolderSourceRef.SavedProfile(saved.id)
        source(ref, item(-1, "https://a.example/1", "A"))
        settings.update { it.copy(username = null) } // not needed: it is not shared under my name
        val again = send(ref, setOf("A"), setOf(-1)).profile
        assertEquals(listOf("sana", "Skincare", "ab".repeat(16)), listOf(again.owner, again.name, again.id))
    }

    @Test
    fun thePhotoGoesOnlyWhenAsked() = runBlocking {
        val picture = jpeg(512)
        File(photos, "p.jpg").writeBytes(picture)
        File(photos.parentFile, "outside.jpg").writeBytes(picture)
        val id = (profiles.create("My / शॉप", "", "p.jpg") as Outcome.Ok).value
        val ref = FolderSourceRef.MyProfile(id)
        source(ref, item(1, "https://a.example/1", "A"))
        assertNull(send(ref, setOf("A"), setOf(1)).profile.photoJpeg)
        assertArrayEquals(picture, send(ref, setOf("A"), setOf(1), photo = true).profile.photoJpeg)
        assertTrue(out.walk().filter { it.isFile }.all { it.name.matches(Regex("[A-Za-z0-9_-]+\\.stashista")) })
        profiles.update(id, "Mine", "", "../outside.jpg")
        assertNull("only from the photo folder", send(ref, setOf("A"), setOf(1), photo = true).profile.photoJpeg)
        assertEquals(1, profiles.observeMine().first().size)
    }
}
