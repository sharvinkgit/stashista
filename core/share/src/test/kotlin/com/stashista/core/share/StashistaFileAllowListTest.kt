package com.stashista.core.share

import com.stashista.core.model.AppSettings
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkTag
import com.stashista.core.model.Outcome
import com.stashista.core.model.TagSource
import com.stashista.core.model.fake.FakeFolderSource
import com.stashista.core.model.fake.FakeFolderSources
import com.stashista.core.model.fake.FakeProfileRepository
import com.stashista.core.model.fake.FakeSettingsRepository
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Canary: every text and number the planner can reach has its own marker; only the markers of shared fields may be in the file.
 * Keys, personal details and history cannot be reached at all: the planner gets no repository that has them.
 */
@RunWith(RobolectricTestRunner::class)
class StashistaFileAllowListTest {

    private val item = LinkItem(
        id = 7_000_001, url = "https://a.example/MARK-url", canonicalKey = "MARK-canonicalKey", title = "MARK-title", description = "MARK-description",
        imageUrl = "https://a.example/MARK-imageUrl", faviconUrl = "https://a.example/MARK-faviconUrl", domain = "mark-domain.example",
        category = LinkCategory.PRODUCT, folderPath = "MARK-folderPath", tags = listOf(LinkTag("MARK-tag", TagSource.AI, 7_000_002)),
        socialApp = "MARK-socialApp", creatorId = "instagram:MARK-creatorId", isImage = true, price = "₹7,000,003", originalPrice = "₹7,000,004",
        priceApprox = true, soldOut = true, inCart = true, isOrder = true, orderedAt = 7_000_005, categoryLocked = true, titleLocked = true,
        userSorted = true, aiSortedAt = 7_000_006, createdAt = 7_000_007, updatedAt = 7_000_008, detail = "MARK-detail", favourite = true,
        seenAt = 7_000_009, durationSec = 7_000_010, brand = "MARK-brand", creatorName = "MARK-creatorName",
    )

    @Test
    fun onlySharedFieldsAreInTheFile() = runBlocking {
        val out = Files.createTempDirectory("out").toFile()
        val profiles = FakeProfileRepository()
        val id = (profiles.create("MARK-name", "MARK-about", "MARK-photoFile") as Outcome.Ok).value
        val sources = FakeFolderSources()
        val settings = AppSettings(
            username = "MARK_username", photoFile = "MARK-settingsPhoto", avatar = "MARK-avatar", paletteId = "MARK-paletteId", accent = 7_000_011,
            aiProvider = "MARK-aiProvider", aiDailyLimit = 7_000_012, videoApps = setOf("MARK-videoApps"), language = "MARK-language",
            aiCompanies = setOf("MARK-aiCompanies"),
        )
        val planner = DefaultSharePlanner(sources, profiles, FakeSettingsRepository(settings), { out }, { it.path }, { out })
        val link = setOf("MARK-url", "MARK-title", "MARK-description", "MARK-imageUrl", "MARK-folderPath", "MARK-tag", "MARK-creatorId", "7000003", "7000004", "Mark-Domain")

        for ((ref, header) in mapOf(FolderSourceRef.Library to setOf("MARK_username"), FolderSourceRef.MyProfile(id) to setOf("MARK_username", "MARK-name", "MARK-about"))) {
            sources.sources[ref] = FakeFolderSource(ref, emptySet(), flowOf(null), flowOf(listOf(item)))
            val file = planner.createFile(planner.plan(ref), setOf("MARK-folderPath", "MARK-tag"), setOf(item.id), withPhoto = true)
            val json = jsonIn(File((file as Outcome.Ok).value).readBytes())
            val found = Regex("(?i)MARK[-_][A-Za-z]+|70000\\d\\d").findAll(json).map { it.value }.toSet()
            assertEquals(json, link + header, found)
        }
    }
}
