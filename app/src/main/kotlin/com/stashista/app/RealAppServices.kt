package com.stashista.app

import com.stashista.core.model.AiJobs
import com.stashista.core.model.AiKeyRepository
import com.stashista.core.model.AiStore
import com.stashista.core.model.AppServices
import com.stashista.core.model.BackupService
import com.stashista.core.model.CreatorRepository
import com.stashista.core.model.CreatorService
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.FolderSources
import com.stashista.core.model.HistoryRepository
import com.stashista.core.model.ImportInbox
import com.stashista.core.model.LinkOpener
import com.stashista.core.model.LinkOrganizer
import com.stashista.core.model.LinkPayloadCodec
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.LinkTools
import com.stashista.core.model.PendingRepository
import com.stashista.core.model.PersonalDetailsRepository
import com.stashista.core.model.PhotoSanitizer
import com.stashista.core.model.PlainLinks
import com.stashista.core.model.PriceService
import com.stashista.core.model.ProfileRepository
import com.stashista.core.model.SavePipeline
import com.stashista.core.model.SettingsRepository
import com.stashista.core.model.SharePlanner
import com.stashista.core.model.ShareSender
import com.stashista.core.model.ShredService
import com.stashista.core.model.SitePriceRepository

/** Only real services: none has a default, so none can be forgotten. */
class RealAppServices(
    override val pending: PendingRepository,
    override val aiStore: AiStore,
    override val links: LinkRepository,
    override val folders: FolderRepository,
    override val creators: CreatorRepository,
    override val sitePrices: SitePriceRepository,
    override val history: HistoryRepository,
    override val personalDetails: PersonalDetailsRepository,
    override val profiles: ProfileRepository,
    override val folderSources: FolderSources,
    override val settings: SettingsRepository,
    override val aiKeys: AiKeyRepository,
    override val pipeline: SavePipeline,
    override val organizer: LinkOrganizer,
    override val prices: PriceService,
    override val creatorService: CreatorService,
    override val tools: LinkTools,
    override val ai: AiJobs,
    override val opener: LinkOpener,
    override val linkCodec: LinkPayloadCodec,
    override val sharing: SharePlanner,
    override val imports: ImportInbox,
    override val backup: BackupService,
    override val shred: ShredService,
    override val photos: PhotoSanitizer,
    override val sender: ShareSender,
    override val plainLinks: PlainLinks,
) : AppServices
