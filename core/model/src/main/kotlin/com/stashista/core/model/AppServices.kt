// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.core.model

import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter

/** Implemented in :app. Features never know another feature's route. */
interface AppNavigator {
    fun back()
    fun openTab(tab: MainTab)
    fun openFolders(source: FolderSourceRef, path: String? = null)
    fun openCreators(platform: String)
    fun openCreator(creatorId: String)
    fun openCart()
    fun openOrders()
    fun openBrowser(url: String? = null, showHistory: Boolean = false)
    fun openProfiles(saved: Boolean = false)
    fun editProfile(id: Long? = null) // null = create
    fun openShare(ref: FolderSourceRef)
    fun openSettings(group: SettingsGroup? = null)

    fun openAdd(text: String? = null)
    fun editItem(id: Long)
    fun openShelf(shelf: Shelf, filter: ShelfFilter? = null, glowId: Long? = null) // null filter = as the user left it
    fun openProfilePage()
    fun openFavourites()
    fun openRemoved()
    fun openHowToSave()
}

/** The old tabs PRODUCTS, WEBSITES, FOLDERS and SETTINGS go in T5-27. */
enum class MainTab { HOME, PRODUCTS, WEBSITES, FOLDERS, SETTINGS, VIDEOS, OTHERS, SHOPPING }

enum class SettingsGroup { PROFILE, APPEARANCE, AI, LINKS, PRIVACY, PERSONAL_DETAILS, BACKUP, SHRED, ABOUT }

/** Built once by AppContainer in :app, handed to the UI as LocalAppServices (:core:ui). Tests use FakeAppServices. */
interface AppServices {
    val links: LinkRepository
    val folders: FolderRepository
    val pending: PendingRepository
    val creators: CreatorRepository
    val sitePrices: SitePriceRepository
    val history: HistoryRepository
    val personalDetails: PersonalDetailsRepository
    val profiles: ProfileRepository
    val folderSources: FolderSources
    val settings: SettingsRepository
    val aiKeys: AiKeyRepository
    val aiStore: AiStore
    val pipeline: SavePipeline
    val organizer: LinkOrganizer
    val prices: PriceService
    val creatorService: CreatorService
    val tools: LinkTools
    val ai: AiJobs
    val opener: LinkOpener
    val linkCodec: LinkPayloadCodec
    val sharing: SharePlanner
    val imports: ImportInbox
    val backup: BackupService
    val shred: ShredService
    val photos: PhotoSanitizer
    val sender: ShareSender
    val plainLinks: PlainLinks
}
