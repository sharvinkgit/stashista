package com.stashista.core.model.fake

import com.stashista.core.model.AiJobs
import com.stashista.core.model.AiKeyRepository
import com.stashista.core.model.AiStore
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.BackupService
import com.stashista.core.model.CreatorRepository
import com.stashista.core.model.CreatorService
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSources
import com.stashista.core.model.HistoryRepository
import com.stashista.core.model.ImportInbox
import com.stashista.core.model.LinkOpener
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.LinkOrganizer
import com.stashista.core.model.LinkPayloadCodec
import com.stashista.core.model.LinkTools
import com.stashista.core.model.MainTab
import com.stashista.core.model.PendingRepository
import com.stashista.core.model.PersonalDetailsRepository
import com.stashista.core.model.PhotoSanitizer
import com.stashista.core.model.PlainLinks
import com.stashista.core.model.PriceService
import com.stashista.core.model.ProfileRepository
import com.stashista.core.model.SavePipeline
import com.stashista.core.model.SettingsGroup
import com.stashista.core.model.SettingsRepository
import com.stashista.core.model.SharePlanner
import com.stashista.core.model.ShareSender
import com.stashista.core.model.ShredService
import com.stashista.core.model.SitePriceRepository
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter

/**
 * Every service as a working in-memory fake, wired together like AppContainer. Override any part by name:
 * `FakeAppServices(settings = FakeSettingsRepository(null))`. The defaults share one library, so a link saved
 * through [links] shows up in [folderSources], [creators] counts and [profiles].
 */
class FakeAppServices(
    override val pending: PendingRepository = FakePendingRepository(),
    override val aiStore: AiStore = FakeAiStore(),
    override val links: LinkRepository = FakeLinkRepository(pending, aiStore),
    override val folders: FolderRepository = FakeFolderRepository(links as? FakeLinkRepository),
    override val creators: CreatorRepository = FakeCreatorRepository(links),
    override val sitePrices: SitePriceRepository = FakeSitePriceRepository(),
    override val history: HistoryRepository = FakeHistoryRepository(),
    override val personalDetails: PersonalDetailsRepository = FakePersonalDetailsRepository(),
    override val profiles: ProfileRepository = FakeProfileRepository(links),
    override val folderSources: FolderSources = FakeFolderSources(links, folders),
    override val settings: SettingsRepository = FakeSettingsRepository(),
    override val aiKeys: AiKeyRepository = FakeAiKeyRepository(),
    override val pipeline: SavePipeline = FakeSavePipeline(pending, links),
    override val organizer: LinkOrganizer = FakeLinkOrganizer(),
    override val prices: PriceService = FakePriceService(),
    override val creatorService: CreatorService = FakeCreatorService(),
    override val tools: LinkTools = FakeLinkTools(),
    override val ai: AiJobs = FakeAiJobs(),
    override val opener: LinkOpener = FakeLinkOpener(),
    override val linkCodec: LinkPayloadCodec = FakeLinkPayloadCodec(),
    override val sharing: SharePlanner = FakeSharePlanner(folderSources),
    override val imports: ImportInbox = FakeImportInbox(),
    override val backup: BackupService = FakeBackupService(),
    override val shred: ShredService = FakeShredService(),
    override val photos: PhotoSanitizer = FakePhotoSanitizer(),
    override val sender: ShareSender = FakeShareSender(),
    override val plainLinks: PlainLinks = FakePlainLinks(),
) : AppServices

/** Records every navigation call as text, for example `openCreator(instagram:ana)`. */
class FakeAppNavigator : AppNavigator {
    val calls = mutableListOf<String>()

    override fun back() {
        calls += "back"
    }
    override fun openTab(tab: MainTab) {
        calls += "openTab($tab)"
    }
    override fun openFolders(source: FolderSourceRef, path: String?) {
        calls += "openFolders($source, $path)"
    }
    override fun openCreators(platform: String) {
        calls += "openCreators($platform)"
    }
    override fun openCreator(creatorId: String) {
        calls += "openCreator($creatorId)"
    }
    override fun openCart() {
        calls += "openCart"
    }
    override fun openOrders() {
        calls += "openOrders"
    }
    override fun openBrowser(url: String?, showHistory: Boolean) {
        calls += "openBrowser($url, $showHistory)"
    }
    override fun openProfiles(saved: Boolean) {
        calls += "openProfiles($saved)"
    }
    override fun editProfile(id: Long?) {
        calls += "editProfile($id)"
    }
    override fun openShare(ref: FolderSourceRef) {
        calls += "openShare($ref)"
    }
    override fun openSettings(group: SettingsGroup?) {
        calls += "openSettings($group)"
    }
    override fun openAdd(text: String?) {
        calls += "openAdd($text)"
    }
    override fun editItem(id: Long) {
        calls += "editItem($id)"
    }
    override fun openShelf(shelf: Shelf, filter: ShelfFilter?, glowId: Long?) {
        calls += "openShelf($shelf, $filter, $glowId)"
    }
    override fun openProfilePage() {
        calls += "openProfilePage"
    }
    override fun openFavourites() {
        calls += "openFavourites"
    }
    override fun openRemoved() {
        calls += "openRemoved"
    }
    override fun openHowToSave() {
        calls += "openHowToSave"
    }
}
