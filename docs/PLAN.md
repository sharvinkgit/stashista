# Stashista build plan

Requirements: [MASTER_PROMPT.md](MASTER_PROMPT.md). Old behaviour to keep: [PARITY.md](PARITY.md).
File formats, encryption, shred and attack tests: [SECURITY_PLAN.md](SECURITY_PLAN.md). Look and mockups:
[design/DESIGN.md](design/DESIGN.md). If this plan and the master prompt disagree, the master prompt wins.

## 1. Summary for the owner

We build the app as many small boxes ("modules"). One box stores data, one reads web pages, one talks to the AI,
one per tab draws the screen. A change in one tab then cannot quietly break another, and several helpers can work at once.

The old app already does the hard parts well: spotting duplicates, reading prices, sorting into folders. We **copy that
logic with tests** and rebuild the screens. While reading the old code we found 22 problems (section 8). The three
that matter most:

1. A shared link could be lost if Android closed the app at the wrong moment.
2. AI was sometimes used although AI was switched off.
3. A short phone error could delete your saved AI key.

The work has six phases. After each one you get an app file to try and a short report.

| Phase | You can then… |
|---|---|
| 1 Foundation | open the app and see empty tabs in the new look |
| 2 Save and browse | save, find, sort and open links; use the cart, creators and browser |
| 3 AI | add Groq keys and let AI sort |
| 4 Sharing and profiles | send a link, a profile or everything to another person |
| 5 Settings, backup, shred, themes | protect, back up, erase and restyle |
| 6 Release | install the signed app |

You will be asked for: approval of this plan and the look, four answers (section 12), your website, a phone with a
cable, a Groq test key, and the password for the signing key, which only you type. The signing key is needed early, before the
Phase 2 app: Android only updates an app signed with the same key, so a late change would wipe the links you saved while testing.

## 2. Modules

```
:core:model         types, interfaces, pure rules. Plain Kotlin, no Android
:core:security      → model      SecretStore, BackupService, ShredService, PhotoSanitizer
:core:data          → model      SQLite, repositories, settings, folder sources
:core:domain        → model      GuardedHttp, scraper, save pipeline, prices, creators, LinkOpener
:core:ai            → model      Groq, key pool, cache use, prompts
:core:share         → model      LinkPayloadCodec, StashistaFileReader/Writer (LinkPrivacyScanner moved to :core:model, P4-02a)
:core:designsystem  → model      theme, palettes, icons, motion
:core:ui            → model, designsystem      shared composables, folder browser, sliders
:feature:*          → model, designsystem, ui  one per area
:app                → everything               AppContainer, navigation, intents, manifest
:benchmark          → app          speed tests and baseline profile (a test module; shares no code)
```

**The one rule:** a core module depends only on `:core:model` (`:core:ui` also on `:core:designsystem`). A feature never
depends on another feature, nor on `data`, `domain`, `ai`, `share` or `security`. They meet only in `:app`, through
interfaces. So two builders never wait for each other.

**The check:** a convention plugin `stashista.module-rules` in `build-logic/` holds the table above as an allow-list. Task
`checkModuleRules` reads every project dependency of every configuration (tests too) and fails with
"`:feature:home` may not use `:feature:folders`". It is wired into `check` and runs first in CI. Its own test adds a
forbidden dependency to a small sample build and expects the failure.

Other build parts: `build-logic/` with `stashista.jvm-library`, `stashista.android-library`, `stashista.android-feature`,
`stashista.android-app`; `gradle/libs.versions.toml`; test fakes as `testFixtures` of `:core:model`.

`:core:model` uses OkHttp for `HttpUrl` only. Another URL parser would give other duplicate keys than v1.2.

### What moves where

| Old file | New home |
|---|---|
| `model/Models.kt`, interfaces in `data/Repositories.kt` | model (changed as in section 4) |
| `UrlUtils`, `DuplicateGuard.keyOf` (as `CanonicalKeys`), `FolderNormalizer`, `LinkMerge`, `PriceText`, `StepScale`, merge rule of `StartupUpgrader`, `siteNameOf` | model |
| `VaultDatabase`, `Sqlite*Repository`, `SettingsStore`, JSON mapping and merge rules of `BackupManager`, `FolderLinkStats` | data |
| `SecureKeyStore` | security (rewritten) |
| `LinkProcessor`, `DuplicateGuard` (memory set), `Scraper`, `Classifier`, `PriceRefresher`, `SitePriceService`, `CreatorResolver`, `HostThrottle`, `Reclassifier`, `FolderSimilarity`, `FolderTagger`, `AiOrganizer`, `LinkOpener` | domain |
| `AiClient` | ai (split: provider, key pool, jobs, prompts, answer checks) |
| `theme/*` | designsystem (becomes Girly) |
| `LinkActions`, `LinkComponents`, `StepSlider`, `SubfolderMenu`, `FolderDialogs`, `FoldersScreen`, `FolderDetailScreen` | ui |
| `HomeScreen` · `ProductsScreen` · `WebsitesScreen` | feature home · products · websites |
| `CreatorsScreen`, `CreatorDetailScreen` | feature folders |
| `CartScreen`, `OrdersScreen` | feature cart |
| `ui/browser/*` | feature browser |
| `SettingsScreen`, `PersonalDataScreen` | feature settings |
| `MainActivity`, `AppNavigation`, `AppContainer`, `LinkVaultApp` | app |

## 3. Rules that hold everywhere

**Errors.** Expected problems are values (`Outcome.Failed(Failure…)`), never exceptions or finished sentences: Regular and Girly
need different words, so `:core:ui` turns a `Failure` into text. Always rethrow `CancellationException`. No `!!`.

**Flows.** Emit the current value at once, then on every change, only when the value differs. An unexpected storage error
ends a flow; screens collect through `asLoad()`, which turns it into `Load.Failed` with a Retry button. One broken source
therefore cannot close another tab.

**Threads.** Every `suspend` function may be called from the main thread and moves its own work to IO or Default. No
`runBlocking`, no latches, no class with its own hidden `CoroutineScope`: scopes come from `AppContainer`, so Shred can stop them.

**Lost updates (important).**
1. There is no public "write the whole row". Slow work ends with `links.mutate(id) { fresh -> … }`, which reads and writes in
   **one** transaction. The block must be quick and pure: no network, no database, no suspend calls.
2. Slow work keeps the row it started from (`base`) and ends with `LinkMerge.threeWay(base, ours, fresh)`. A value changed
   meanwhile wins.
3. Small edits (cart, tag, title, move) are single SQL updates of only their own columns.
4. A change and its clean-up (empty AUTO folders, tags, counts) are one transaction. Screens are told after commit.
5. IDs are never reused (`AUTOINCREMENT`), so late work on a deleted link finds nothing instead of another link.
6. One writer at a time: SQLite write transactions are immediate. No network inside a transaction.
7. Queue rows are deleted in the same transaction that saves the link. A crash in between repeats work; it never loses a link.

**Network.** Pages, shops, creators and pictures go only through `GuardedHttp` ([SECURITY_PLAN section 9](SECURITY_PLAN.md)). Only
`:core:ai` talks to the AI provider.

**AI.** Only `AiJobs` may call a provider, and it alone checks the switch, keys, daily limit and cache. Never called from startup, a
screen opening or scrolling.

## 4. Contracts

Package `com.stashista.core.model`. Section 4 is the truth for task P1-02; later changes need a pull request that also
changes this file. `LinkCategory`, `FolderOrigin`, `TagSource`, `FieldType`, `ThemeMode`, `FolderDeleteMode` and `HistoryEntry`
keep their v1.2 form (`Models.kt`) and are not repeated.

The Kotlin blocks below compile together as written (Kotlin 2.5.0, Java 17; checked again in P1-02 after the review changes). The schema in section 5 was run on a
computer with SQLite 3.49, not yet on Android 8.

### 4.1 Results and loading

```kotlin
enum class Failure {
    EMPTY_NAME, NAME_TOO_LONG, INVALID_NAME, INVALID_PARENT, TOO_DEEP, ALREADY_EXISTS, NOT_FOUND, INSIDE_ITSELF,
    PROFILE_LIMIT, INVALID_LINK, OFFLINE, TIMEOUT, SITE_BLOCKED, SECRET_BUSY, SECRET_LOST, STORAGE_FULL, STORAGE,
    TOO_LARGE, UNSUPPORTED,                                     // photo too big / not JPEG, PNG or WebP (P4-00)
}
sealed interface Outcome<out T> {
    data class Ok<out T>(val value: T) : Outcome<T>
    data class Failed(val reason: Failure) : Outcome<Nothing>
}
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<out T>(val value: T) : Load<T>      // "empty" is Ready with an empty list
    data class Failed(val reason: Failure) : Load<Nothing>
}
```

### 4.2 Links and folders

```kotlin
data class LinkTag(val folderPath: String, val source: TagSource, val createdAt: Long)

data class LinkItem(
    val id: Long = 0,                       // library > 0; snapshot and preview rows are negative (section 4.6)
    val url: String,
    val canonicalKey: String,               // never blank
    val title: String,
    val description: String = "",
    val imageUrl: String? = null,
    val faviconUrl: String? = null,
    val domain: String,                     // the real host, shown as a site name by SiteNames
    val category: LinkCategory,
    val folderPath: String,                 // main folder
    val tags: List<LinkTag> = emptyList(),  // never contains the main folder
    val socialApp: String? = null,
    val creatorId: String? = null,
    val isImage: Boolean = false,
    val price: String? = null,              // display text as in v1.2, for example "₹1,299"
    val originalPrice: String? = null,
    val priceApprox: Boolean = false,       // new: AI value not found in the page, shown with "~"
    val soldOut: Boolean = false,
    val inCart: Boolean = false,
    val isOrder: Boolean = false,
    val orderedAt: Long? = null,
    val categoryLocked: Boolean = false,
    val titleLocked: Boolean = false,
    val userSorted: Boolean = false,
    val aiSortedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

interface LinkRepository {
    /** Newest first. All other lists are filtered from this one shared list: one query per change, not one per tab. */
    fun observeAll(): Flow<List<LinkItem>>
    fun observeProducts(): Flow<List<LinkItem>>                 // PRODUCT and not ordered
    fun observeNonProducts(): Flow<List<LinkItem>>
    fun observeCart(): Flow<List<LinkItem>>
    fun observeOrders(): Flow<List<LinkItem>>                   // newest order first
    fun observeByFolder(path: String, withSubfolders: Boolean = true): Flow<List<LinkItem>>
    fun observeByCreators(creatorIds: Set<String>): Flow<List<LinkItem>>
    /** Keys of deleted links, sent after commit. Feeds DuplicateGuard. */
    val deletedKeys: Flow<Set<String>>

    suspend fun get(id: Long): LinkItem?
    suspend fun findByKey(key: String): LinkItem?
    suspend fun findByUrl(url: String): LinkItem?
    suspend fun keys(): Map<String, Long>                       // canonical key to ID, for warm-up
    suspend fun unsortedIds(folderPath: String? = null): List<Long>

    /** v1.2 `upsert` (PARITY E09). In the same transaction: deletes queue row [finishedPendingId] and queues [forAi] under the new ID. */
    suspend fun save(link: LinkItem, finishedPendingId: Long? = null, forAi: AiItem? = null): SavedLink
    /** Copying many links: skips known keys, one transaction. Call with at most 500 at a time. */
    suspend fun addNew(links: List<LinkItem>): CopyResult
    /** Reads, changes and writes in one transaction. Null from [change] = no change. Returns the stored row, or null if gone. */
    suspend fun mutate(id: Long, change: (LinkItem) -> LinkItem?): LinkItem?
    /** Gives a link a new URL and key. If the key belongs to another link, both are merged (PARITY B11):
     *  profile links and AI queue rows are moved to the ID that stays, in the same transaction. Returns that ID. */
    suspend fun rekey(id: Long, url: String, key: String): Long?

    // User edits. They work on several links at once, for multi-select.
    suspend fun delete(ids: Collection<Long>)
    suspend fun moveToFolder(ids: Collection<Long>, path: String): Outcome<String>
    suspend fun addTag(ids: Collection<Long>, path: String, source: TagSource): Outcome<String>
    suspend fun removeTag(ids: Collection<Long>, path: String)
    suspend fun setTitle(id: Long, title: String)               // locks the title; blank = ignored
    suspend fun setCategory(ids: Collection<Long>, category: LinkCategory)   // locks; leaves cart and orders if not a product
    suspend fun setInCart(ids: Collection<Long>, inCart: Boolean)
    suspend fun markOrdered(ids: Collection<Long>)
    suspend fun unmarkOrdered(ids: Collection<Long>)
}
data class SavedLink(val id: Long, val isNew: Boolean)

data class Folder(val id: Long, val path: String, val origin: FolderOrigin, val createdAt: Long) {
    val name: String get() = path.substringAfterLast('/')
    val parentPath: String? get() = path.substringBeforeLast('/', "").ifEmpty { null }
}

interface FolderRepository {
    fun observeAll(): Flow<List<Folder>>                        // ordered by path
    suspend fun paths(): List<String>
    suspend fun ensure(rawPath: String, origin: FolderOrigin = FolderOrigin.AUTO): String    // stored spelling
    suspend fun create(parentPath: String?, name: String): Outcome<String>
    suspend fun rename(path: String, newName: String): Outcome<String>       // existing name = merge
    suspend fun move(path: String, newParentPath: String?): Outcome<String>  // new; same merge rule
    suspend fun delete(path: String, mode: FolderDeleteMode): Outcome<Unit>
    /** Numbers for the delete dialog: distinct links whose main folder is inside, and links only tagged there. */
    suspend fun deleteImpact(path: String): FolderDeleteImpact
}
data class FolderDeleteImpact(val subfolders: Int, val mainLinks: Int, val taggedOnlyLinks: Int)
```

### 4.3 Saving

```kotlin
enum class SaveSource { SHARE, OPEN_WITH, ADD_DIALOG, BROWSER, RECEIVED_LINK }
data class SaveRequest(
    val url: String,                        // may be free text; the pipeline extracts the link
    val source: SaveSource,
    val title: String? = null,
    val folderPath: String? = null,         // chosen by the user: the link gets userSorted = true
)
sealed interface SaveResult {
    data object Queued : SaveResult         // the row is already on disk when this is returned
    data class AlreadySaved(val linkId: Long, val title: String) : SaveResult
    data object AlreadyWaiting : SaveResult
    data object NotALink : SaveResult
    data class Failed(val reason: Failure) : SaveResult
}
data class ProcessingState(val running: Boolean = false, val current: Int = 0, val total: Int = 0, val notice: ProcessingNotice? = null)
sealed interface ProcessingNotice {         // shown once; [id] makes two equal notices different
    val id: Long
    data class Done(override val id: Long, val saved: Int, val stillWaiting: Int) : ProcessingNotice
    data class AlreadySaved(override val id: Long, val title: String) : ProcessingNotice
    data class Stopped(override val id: Long, val reason: Failure) : ProcessingNotice
}
interface SavePipeline {
    val state: StateFlow<ProcessingState>
    suspend fun submit(request: SaveRequest): SaveResult
    fun processNow(): Boolean               // Sync button; false when running or tapped again within 800 ms
    suspend fun reprocess(id: Long): Outcome<Unit>
    /** Copies rows that already have their details (saved profile, import preview). Duplicate check, no page reads, no AI. */
    suspend fun copyIntoLibrary(source: FolderSource, linkIds: Set<Long>, folderPath: String?): CopyResult
    /** Undo of a save started at [since]: removes the waiting row for [url] (normalised the same way as submit), or deletes
     *  the link with that key if it was created at or after [since]. An older link is never deleted. True = something removed. */
    suspend fun cancel(url: String, since: Long): Boolean                           // P4-00; built by P4-11a
}
data class CopyResult(val added: Int, val alreadySaved: Int, val linkIds: List<Long>)   // library IDs of both kinds, for "add to a profile"

data class PendingLink(val id: Long, val url: String, val title: String?, val folderPath: String?, val addedAt: Long, val attempts: Int, val lastError: Failure?)
interface PendingRepository {
    fun observeAll(): Flow<List<PendingLink>>
    fun observeCount(): Flow<Int>
    suspend fun next(excluding: Set<Long>): PendingLink?        // oldest first
    suspend fun add(url: String, title: String?, folderPath: String?): Long
    suspend fun remove(id: Long)
    suspend fun markFailed(id: Long, error: Failure)
}
```

**How a link is saved.** `submit`: normalise → key → memory set → database check → write queue row → start the unique worker →
return. The worker (network needed, one at a time, `APPEND_OR_REPLACE`): take the oldest row → resolve short and `/share/` links → key
again → read the page → rules → `links.save(link, pendingId, forAi)`; `forAi` is set only if rules left a gap and AI is allowed. When the queue is empty or 20 links wait, one AI request sorts up to 20 of them. The link is
visible before AI answers.

**Retry.** The worker tries each waiting row once and always ends as finished, so new links never wait behind an old failure. If rows
are left, a second unique work (`save-retry`) starts it again after 1 min, 10 min, 1 h, then every 6 h with a network. Sync and a new
saved link also start it. Failed rows are never deleted by themselves.

A "memory set" hit is confirmed with one database read by ID, so a deleted link can never be reported as saved.

### 4.4 Creators, prices, history, personal details

```kotlin
data class Creator(
    val id: String,                         // "platform:handle", lower case
    val platform: String, val handle: String, val displayName: String? = null, val profileUrl: String,
    val avatarUrl: String? = null, val followers: Long? = null,
    val bioLinks: List<String> = emptyList(),
    val personId: Long? = null,             // same number = joined as one person
    val updatedAt: Long = 0,
)
enum class MatchStrength { STRONG, NAME }   // STRONG: one public profile links to the other
data class CreatorMatch(val a: Creator, val b: Creator, val strength: MatchStrength)
enum class SiteKind { SHOP, POPULAR }
data class CreatorSite(val id: Long, val creatorId: String, val url: String, val domain: String, val kind: SiteKind, val addedByUser: Boolean)

interface CreatorRepository {
    fun observeAll(): Flow<List<Creator>>
    fun observeSavedCounts(): Flow<Map<String, Int>>            // creator ID to number of links
    suspend fun get(id: String): Creator?
    suspend fun upsert(creator: Creator)                        // unknown never replaces a known value
    suspend fun needingRefresh(olderThan: Long, limit: Int): List<Creator>
    fun observeOpenMatches(): Flow<List<CreatorMatch>>          // not answered yet
    suspend fun suggestMatch(a: String, b: String, strength: MatchStrength)  // ignored after any answer
    suspend fun answerMatch(a: String, b: String, same: Boolean)             // "No" is remembered
    suspend fun join(a: String, b: String)
    suspend fun separate(id: String)                            // also remembered as "No" for the others
    fun observeSites(creatorIds: Set<String>): Flow<List<CreatorSite>>
    suspend fun putSites(creatorId: String, sites: List<CreatorSite>)
    suspend fun deleteSite(id: Long)
}
interface CreatorService {
    fun refreshSoon(creatorIds: Collection<String>? = null)     // throttled, background, no AI
    suspend fun addSite(creatorId: String, url: String): Outcome<Unit>       // checked; adult or unclear = SITE_BLOCKED
    suspend fun fetchProfilePhoto(profileUrl: String): Outcome<String>       // temporary file for PhotoSanitizer; often SITE_BLOCKED
}

enum class RangeSource { LOCAL, SHOPIFY, WOOCOMMERCE, JSONLD, AI }
data class SitePriceRange(val domain: String, val min: Double, val max: Double, val currency: String?, val source: RangeSource, val approximate: Boolean, val updatedAt: Long)
interface SitePriceRepository {
    fun observeAll(): Flow<Map<String, SitePriceRange>>         // key: domain without www.
    suspend fun put(range: SitePriceRange)
    suspend fun isDue(domain: String, now: Long): Boolean
    suspend fun recordFailure(domain: String, now: Long)        // wait 1, 2, 4, then 7 days
    /** One transaction: true and records [now] as site_checks.ai_checked_at when [domain] was not AI-checked in the last
     *  30 days and fewer than [dailyLimit] domains have ai_checked_at >= [dayStart]. Counted before sending, like tryUseRequest. */
    suspend fun tryReserveAiCheck(domain: String, now: Long, dayStart: Long, dailyLimit: Int = 10): Boolean   // P4-00; built by P4-13a
}
data class RefreshState(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val updated: Int = 0)
interface PriceService {
    val state: StateFlow<RefreshState>
    fun refresh(linkIds: Collection<Long>? = null): Boolean     // null = all products without a price; false = already running
    fun refreshShopRangesSoon(domains: Collection<String>)      // background, no AI
}

interface HistoryRepository {
    fun observeRecent(limit: Int = 500): Flow<List<HistoryEntry>>
    suspend fun record(url: String, title: String?)
    suspend fun delete(id: Long)
    suspend fun clear()
}
data class PersonalField(val id: Long = 0, val label: String, val value: String, val type: FieldType)
data class PersonalDetails(val fields: List<PersonalField>, val unreadable: Int)    // unreadable rows are kept, never deleted
interface PersonalDetailsRepository {
    fun observe(): Flow<PersonalDetails>
    suspend fun save(field: PersonalField): Outcome<Long>
    suspend fun delete(id: Long)
}
interface LinkTools {                       // Settings tools
    suspend fun recheckCategories(): Outcome<Int>
}
enum class OpenWith { AUTO, EXTERNAL_BROWSER }
interface LinkOpener {                      // refuses anything UrlSafety does not accept
    fun open(url: String, with: OpenWith = OpenWith.AUTO): Outcome<Unit>
    fun sharePlain(url: String, title: String?): Outcome<Unit>
}
```

### 4.5 AI

```kotlin
// --- Provider: the only thing to add for a new service. Lives in :core:ai. ---
data class AiRequest(val model: String, val system: String, val user: String, val maxTokens: Int, val json: Boolean, val temperature: Double)
data class AiText(val text: String, val tokens: Int)
/** Read from the headers of every answer. */
data class AiLimits(val requestsLeft: Int? = null, val tokensLeft: Int? = null, val resetAt: Long? = null)
sealed interface AiReply<out T> {
    data class Ok<out T>(val value: T, val limits: AiLimits) : AiReply<T>
    data class RateLimited(val until: Long) : AiReply<Nothing>              // 429: header time, else 60 s
    data object KeyRejected : AiReply<Nothing>                             // 401, and 403 with code invalid_api_key
    data object ModelUnavailable : AiReply<Nothing>                        // 404, or 403/400 with a model error code
    data object ServerError : AiReply<Nothing>                             // 5xx, timeouts, other 403
    data object Offline : AiReply<Nothing>
    data object BadAnswer : AiReply<Nothing>
}
interface AiProvider {
    val id: String                          // "groq"
    val keyPageUrl: String
    suspend fun listModels(key: String): AiReply<List<String>>
    suspend fun complete(key: String, request: AiRequest, mayRepeat: suspend () -> Boolean = { true }): AiReply<AiText>
}

// --- Jobs: what the rest of the app uses. ---
enum class AiJob { SORT, PRICE, TEST }
data class AiItem(
    val linkId: Long, val canonicalKey: String, val url: String,            // url without query and fragment
    val title: String, val description: String, val text: String, val category: LinkCategory,
    val folders: List<String>, val isReel: Boolean = false, val wantsShopRange: Boolean = false, val wantsCreator: Boolean = false,
)
data class AiAnswer(                        // already checked: known values, cut to size, price found in the text
    val title: String? = null, val description: String? = null, val folders: List<String> = emptyList(),
    val isProduct: Boolean? = null, val price: String? = null, val originalPrice: String? = null, val soldOut: Boolean? = null,
    val priceApprox: Boolean = false, val shopMin: Double? = null, val shopMax: Double? = null, val shopCurrency: String? = null,
    val creatorHandle: String? = null, val creatorName: String? = null,
)
sealed interface AiStop {
    data object SwitchedOff : AiStop
    data object NoKey : AiStop
    data object DailyLimit : AiStop
    data class Resting(val until: Long) : AiStop
    data object Offline : AiStop
    data object ProviderProblem : AiStop
}
data class AiBatch(val answers: Map<Long, AiAnswer>, val stop: AiStop? = null)   // links without an answer stay queued
interface AiJobs {
    val ready: Flow<Boolean>                // switched on and at least one usable key
    /** At most 20 items = at most one answered request. [fresh] skips the cache: Reprocess and "Send to AI" only. */
    suspend fun run(job: AiJob, items: List<AiItem>, knownFolders: List<String>, fresh: Boolean = false): AiBatch
    suspend fun testKey(keyId: Long): KeyTest
    suspend fun refreshModels(): Outcome<List<String>>
}
sealed interface KeyTest {
    data class Works(val model: String, val reply: String) : KeyTest
    data class Failed(val stop: AiStop?) : KeyTest                          // null = the key was rejected
}
data class OrganizeState(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val usedAi: Boolean = false, val placed: Int = 0, val stop: AiStop? = null)
interface LinkOrganizer {                   // implemented in :core:domain; rules when AI is not ready
    val state: StateFlow<OrganizeState>
    fun organizeNew(folderPath: String? = null): Boolean        // never-sorted links only; false = already running
    fun sendToAi(linkIds: Collection<Long>): Boolean            // also sorted links; batches of 20
}

// --- Storage for the above, implemented in :core:data. ---
enum class KeyState { OK, NOT_WORKING, UNREADABLE }
data class AiKeyInfo(val id: Long, val provider: String, val nickname: String, val last4: String, val enabled: Boolean, val state: KeyState, val restingUntil: Long?)
interface AiKeyRepository {
    fun observeAll(): Flow<List<AiKeyInfo>>                     // in the user's order
    suspend fun add(provider: String, nickname: String, secret: String): Outcome<Long>
    suspend fun rename(id: Long, nickname: String)
    suspend fun setEnabled(id: Long, enabled: Boolean)          // also clears NOT_WORKING
    suspend fun reorder(ids: List<Long>)
    suspend fun delete(id: Long)
    suspend fun usable(provider: String, model: String, now: Long): List<Long>
    suspend fun secret(id: Long): Outcome<String>
    suspend fun rest(id: Long, model: String, until: Long)
    suspend fun markNotWorking(id: Long)
}
data class ModelList(val models: List<String>, val checkedAt: Long)
data class QueuedAi(val item: AiItem, val job: AiJob, val attempts: Int)
interface AiStore {
    /** Looks for an answer from any of [models], so a fallback answer is reused too. */
    suspend fun cached(key: String, job: AiJob, promptVersion: Int, models: List<String>): String?
    suspend fun putCached(key: String, job: AiJob, promptVersion: Int, model: String, answer: String)
    suspend fun tryUseRequest(day: String, provider: String, limit: Int): Boolean       // counted before sending
    suspend fun addTokens(day: String, provider: String, tokens: Int)
    fun observeRequests(day: String): Flow<Int>
    suspend fun models(provider: String): ModelList?
    suspend fun putModels(provider: String, list: ModelList)
    suspend fun enqueue(item: AiItem, job: AiJob)               // one row per link and job
    suspend fun nextBatch(job: AiJob, limit: Int, now: Long): List<QueuedAi>
    suspend fun finish(linkIds: Collection<Long>, job: AiJob)
    suspend fun retryAfter(linkIds: Collection<Long>, job: AiJob, until: Long, countsAsAttempt: Boolean)
    suspend fun nextDue(): Long?                                // earliest not_before, to plan the next run
}
```

**Key switching.** For the first model of the job, try the usable keys in order. `RateLimited` → `rest(key, model)`, next key.
`KeyRejected` → `markNotWorking`, next key, tell the user. `ServerError` → one retry after 2 s. `ModelUnavailable`, or every key
resting → next model. Nothing left → `stop`, links stay queued with `retryAfter`, and delayed
work is planned for `nextDue()`. A missing or unusable answer counts as an attempt; a resting key, daily limit or no internet does not.
After 3 attempts the link leaves the queue and keeps its rule-based folders.
A repeat with a rejected parameter removed (v1.2) counts as a request too: `AiJobs` passes `mayRepeat = { store.tryUseRequest(day, provider, limit) }` to `complete`, which asks it right before the second request.

**Batch size.** At most 20 links **and** 12,000 characters of page text per request, so 600 to 1,500 characters per link. Twenty
links therefore need one request, two if the model cuts its answer short. Free Groq plans also limit tokens per minute: measure
this with a real key in P3-06 before fixing the numbers.

**Measured 16 Dec 2026 (P3-06, free key, GroqLiveTest).** Models listed: allam-2-7b, openai/gpt-oss-120b, openai/gpt-oss-20b, qwen/qwen3.8-27b (all v1.2 ids exist). Limits seen: 8,000 tokens per minute and 100 requests per **day** (corrected 22 Dec 2026: this line first said 100 per minute. Groq's page: 10 requests a minute, 100 a day, 8,000 tokens a minute, 200,000 tokens a day, per model, counted per organisation, not per key; effects in [REDESIGN.md](REDESIGN.md) section 7). One request of 5 links used about 2,000 tokens, of 20 links about 5,200 (about 260 per link, page text of about 800 characters each), one price call about 460. So one batch of 20 fits one minute; a second batch in the same minute is refused (429): the key rests and the next model is tried, as designed. Batch size stays 20.

**Queued answer rule (user decision 16 Dec 2026).** When the queued answer says isProduct, the link IS changed to a product (type and main folder, v1.2 LinkProcessor.kt:304) only if the user has not sorted or edited that link (not userSorted, category and title not locked, URL not a listing page or social link); otherwise only folders are added. Title, description and price from the same answer follow v1.2 LinkProcessor.kt:304-369 (title only with no user or real title, description first choice, price only when the page had none) and never override user edits.

### 4.6 Folder browser and profiles

```kotlin
sealed interface FolderSourceRef {
    data object Library : FolderSourceRef
    data class MyProfile(val id: Long) : FolderSourceRef
    data class SavedProfile(val id: Long) : FolderSourceRef
    data class ImportPreview(val token: String) : FolderSourceRef
}
enum class SourceAbility { EDIT_FOLDERS, EDIT_LINKS, ORGANIZE, REMOVE_FROM_PROFILE, COPY_OUT, SHARE, PICTURES_AT_ONCE }
data class SourceInfo(val title: String, val fromName: String?, val about: String?, val date: Long?)
data class FolderNode(
    val path: String, val origin: FolderOrigin, val directLinks: Int, val totalLinks: Int,     // distinct links
    val creatorPlatform: String? = null, val creatorCount: Int = 0,                            // "Users" folders
)
data class FolderTree(val nodes: List<FolderNode>, val linkCount: Int)
interface FolderSource {
    val ref: FolderSourceRef
    val abilities: Set<SourceAbility>
    fun observeInfo(): Flow<SourceInfo?>                        // null = it was deleted: leave the screen
    fun observeTree(): Flow<FolderTree>
    fun observeLinks(path: String?): Flow<List<LinkItem>>       // whole subtree; null = everything
}
interface FolderSources { fun open(ref: FolderSourceRef): FolderSource }

data class MyProfile(val id: Long, val name: String, val about: String, val photoFile: String?, val linkCount: Int,
                     val shareId: String = "")                  // 32 lower-case hex, from my_profiles.share_id
data class SavedProfile(val id: Long, val title: String, val ownerName: String, val sharedOn: String, val photoFile: String?,
                        val linkCount: Int, val shareId: String = "", val library: Boolean = false,
                        val name: String? = null, val about: String? = null)
interface ProfileRepository {
    fun observeMine(): Flow<List<MyProfile>>
    suspend fun create(name: String, about: String, photoFile: String?): Outcome<Long>         // 4th = PROFILE_LIMIT
    suspend fun update(id: Long, name: String, about: String, photoFile: String?): Outcome<Unit>
    suspend fun delete(id: Long)                                // links stay in the library
    suspend fun addLinks(id: Long, linkIds: Collection<Long>)
    suspend fun removeLinks(id: Long, linkIds: Collection<Long>)
    fun observeSaved(): Flow<List<SavedProfile>>
    /** One transaction. Title: "<owner> <name>" for a profile, "<owner> library" for a library; if taken
     *  "<base> <date>", then "<base> <date> (2)", "(3)" … */
    suspend fun saveSnapshot(staged: StagedImport): Outcome<SavedProfile>
    suspend fun deleteSaved(id: Long)
    suspend fun mine(id: Long): MyProfile?
    suspend fun saved(id: Long): SavedProfile?
    suspend fun linkIds(id: Long): List<Long>                   // library links in profile [id], newest first
    suspend fun setSavedPhoto(id: Long, photoFile: String?)     // after the photo was cleaned
}
/** Navigation keys: "lib", "my:<id>", "saved:<id>", "preview:<token>"; decode returns null on anything else. */
object FolderSourceRefs { fun encode(ref: FolderSourceRef): String; fun decode(key: String): FolderSourceRef? }
```

- **My profile** stores link IDs only. Its folders are the folders those links have in the library. Links that are deleted leave it.
- **Snapshot and preview rows have negative IDs.** If one ever reaches `LinkRepository` by mistake, nothing is found, instead of the
  wrong link being changed. A test covers this.
- A snapshot may have 10 folder levels. The library keeps 5, as in v1.2: deeper levels are joined to level 5 when copied, and
  the copy dialog shows the target folder first.
- Preview pictures load only after the user asks (`PICTURES_AT_ONCE` is missing there).
- `:core:data` builds the first three sources, `:core:share` the preview. `AppContainer` joins them into `FolderSources`.

### 4.7 Sharing, secrets, backup, shred

Formats, limits and messages are in [SECURITY_PLAN.md](SECURITY_PLAN.md). These are only the surfaces.

```kotlin
// :core:share
data class SharedPrice(val now: String?, val was: String?, val currency: String?, val sold: Boolean, val approx: Boolean)
data class SharedCreator(val site: String, val handle: String)
data class SharedLink(
    val url: String, val title: String, val description: String, val category: LinkCategory, val folders: List<String>,
    val siteName: String?, val price: SharedPrice?, val creator: SharedCreator?, val imageUrl: String?,
)
data class SharedProfile(val library: Boolean, val id: String, val owner: String, val name: String?, val about: String?, val date: String, val photoJpeg: ByteArray?)
enum class ImportError { NOT_OURS, IS_A_BACKUP, NEWER_VERSION, TOO_LARGE, DAMAGED, NOTHING_USABLE, BAD_ADDRESS }
sealed interface Decoded<out T> {
    data class Ok<out T>(val value: T) : Decoded<T>
    data class Failed(val error: ImportError) : Decoded<Nothing>
}
interface LinkPayloadCodec {
    fun encode(link: SharedLink): String?                       // null = too long, share the plain link
    fun decode(payload: String): Decoded<SharedLink>
}
interface StashistaFileWriter { suspend fun write(profile: SharedProfile, folders: List<String>, links: Flow<SharedLink>, out: OutputStream) }
interface StashistaFileReader { suspend fun read(input: InputStream): Decoded<StagedImport> }
/** Holds open previews by token, so a screen only needs the token. Null = gone (app restarted): ask to open the file again. */
interface ImportInbox {
    suspend fun open(source: String): Decoded<StagedImport>     // content:// address
    fun find(token: String): StagedImport?
}
interface StagedImport {                    // rows are in a temporary database, not in memory
    val token: String
    val profile: SharedProfile
    val linkCount: Int
    val folderCount: Int
    val skipped: Int
    suspend fun folders(): List<String>     // also the empty ones
    fun links(): Flow<SharedLink>
    suspend fun discard()
}
enum class PrivacyWarning { SECRET_IN_URL, LOCAL_ADDRESS }
interface SharePlanner {                    // what would be sent, before anything is written
    suspend fun plan(ref: FolderSourceRef): SharePlan
    suspend fun createFile(plan: SharePlan, folders: Set<String>, includeLinks: Set<Long>, withPhoto: Boolean): Outcome<String>   // content:// address
}
data class SharePlan(
    val ref: FolderSourceRef, val tree: FolderTree, val warnings: Map<Long, PrivacyWarning>,   // warned links start unticked
    val links: List<LinkItem> = emptyList(),   // all that can be sent; createFile sends from this list
    val leftOut: Int = 0,                      // phone numbers, emails, typed places, kept files: never sent
) { fun chosen(folders: Set<String>, includeLinks: Set<Long>): List<LinkItem> }   // a link goes when one of its own folders is ticked

// Added by P4-00 / P4-02a (PHASE4_DESIGN 2 and 3). LinkPrivacyScanner and SharedLinks live in :core:model, not :core:share:
// both are pure and :core:ui needs them for one link as well.
/** The user's GitHub Pages site. Changing it breaks every link already sent. */
object ShareConfig {
    const val SITE_HOST = "sharvinkgit.github.io"
    const val LINK_PREFIX = "https://$SITE_HOST/l#"
    const val APP_SCHEME = "stashista"                          // stashista://l/<payload>
    const val MAX_SELECTION_SHARE = 50
    fun isOwnLink(url: String): Boolean                         // https, exact host, port 443, path "/l", no query, fragment
    fun payloadOf(url: String): String?
}
enum class ShareTarget { WHATSAPP, ANY_APP }
/** Implemented in :app. Starts the system share; never takes an Intent from outside. */
interface ShareSender {
    val hasWhatsApp: Boolean                                    // com.whatsapp or com.whatsapp.w4b installed (<queries>)
    fun sendText(text: String, subject: String?, target: ShareTarget): Outcome<Unit>      // NOT_FOUND = no app
    fun sendFile(contentUri: String, target: ShareTarget): Outcome<Unit>  // a SharePlanner.createFile address; read-only grant
    suspend fun sendKept(id: String): Outcome<Unit>  // a kept file ("kept:<id>"), through the list of apps; NOT_FOUND = gone
}
object LinkPrivacyScanner {
    fun scan(url: String): PrivacyWarning?                      // pure; never fetches
    fun cleanForSharing(url: String): String                    // UrlUtils.stripTrackers: trackers only, no redirect unwrapping
}
object SharedLinks { fun from(link: LinkItem): SharedLink }     // the allow-list for one link (SECURITY_PLAN 3.4)
object Usernames { fun isValid(name: String): Boolean; fun clean(raw: String): String }   // ^[A-Za-z0-9._]{3,20}$

// :core:security
enum class SecretPurpose { API_KEYS, PERSONAL_DETAILS }         // one Keystore key each, so Shred can destroy one
sealed interface SecretRead {
    data class Ok(val plain: String) : SecretRead
    data object TryAgain : SecretRead                           // temporary error: nothing is deleted
    data object Lost : SecretRead                               // key gone or value changed: the row is kept and marked
}
interface SecretStore {
    /** [place] is "table/secretId/column". It is bound to the value, so rows cannot be swapped. Call before opening a transaction. */
    suspend fun seal(purpose: SecretPurpose, place: String, plain: String): Outcome<ByteArray>
    suspend fun open(purpose: SecretPurpose, place: String, sealed: ByteArray): SecretRead
    suspend fun destroy(purpose: SecretPurpose)
}

data class DataCounts(val links: Int = 0, val folders: Int = 0, val profiles: Int = 0, val savedProfiles: Int = 0, val personalDetails: Int = 0, val apiKeys: Int = 0, val history: Int = 0, val waiting: Int = 0)
enum class BackupError { NOT_A_BACKUP, NEWER_VERSION, DAMAGED, OTHER_PHONE, WRONG_PASSWORD, WEAK_PASSWORD, NO_DEVICE_ID, TOO_LARGE, STORAGE }
sealed interface BackupResult<out T> {
    data class Ok<out T>(val value: T) : BackupResult<T>
    data class Failed(val error: BackupError) : BackupResult<Nothing>
}
object BackupPassword { const val MIN_LENGTH = 10; fun isWeak(password: CharArray): Boolean }     // for the screen, before the file picker
interface BackupService {                   // addresses are content:// strings from the system file picker; passwords are overwritten
    suspend fun export(target: String, password: CharArray): BackupResult<DataCounts>   // Ok = read back and checked; sets AppSettings.lastBackupAt
    suspend fun check(source: String): BackupResult<String>                           // before the password; returns a token
    suspend fun preview(token: String, password: CharArray): BackupResult<DataCounts>   // what would be added
    suspend fun import(token: String): BackupResult<DataCounts>                       // after a preview; merges
    suspend fun discard(token: String)                                                // left before importing
}
class BackupContentException(val error: BackupError) : IOException(error.name)   // nothing was changed
/** Implemented in :core:data, used by BackupService. Plain JSON, streamed; [read] and [replace] are one transaction each. */
interface BackupContent {
    suspend fun write(out: OutputStream): DataCounts
    suspend fun count(input: InputStream): DataCounts
    suspend fun read(input: InputStream): DataCounts
    suspend fun replace(input: InputStream): DataCounts
}

enum class ShredPart { LINKS, PROFILES, API_KEYS, PERSONAL_DETAILS, HISTORY, IMAGE_CACHE }
sealed interface ShredResult {
    data object Done : ShredResult
    data object AppWillClose : ShredResult
    data class Incomplete(val parts: Set<ShredPart>) : ShredResult
}
interface ShredService {
    suspend fun shredEverything(): ShredResult
    suspend fun shred(parts: Set<ShredPart>): ShredResult
    suspend fun finishInterrupted(): ShredResult?               // at start, before anything uses the data; null = nothing to finish
}
/** In :core:model, so data, domain, share and :app can each register what they own. Must be safe to run twice. */
interface ShredTarget {
    val parts: Set<ShredPart>
    suspend fun stop()
    suspend fun erase(parts: Set<ShredPart>)
    suspend fun resume()                                        // after a partial shred: open the write gate, restart work
}
interface PhotoSanitizer { suspend fun clean(source: String): Outcome<String> }       // new 512 px file name, no metadata
```

### 4.8 Settings, navigation, services

```kotlin
enum class ThemeStyle { REGULAR, GIRLY }
enum class GridDensity { COMFORTABLE, COMPACT }
data class AppSettings(
    val username: String? = null, val photoFile: String? = null, val avatar: String? = null,  // avatar = drawing recipe, JSON
    val themeMode: ThemeMode = ThemeMode.SYSTEM, val style: ThemeStyle = ThemeStyle.REGULAR, val paletteId: String = "default",
    val accent: Int? = null, val textScale: Float = 1f, val gridDensity: GridDensity = GridDensity.COMFORTABLE, val reduceMotion: Boolean = false,
    val aiOn: Boolean = false, val aiAutoSort: Boolean = true, val aiSortReels: Boolean = true, val aiProvider: String = "groq",
    val aiDailyLimit: Int = 100, val aiModels: Map<AiJob, String> = emptyMap(),               // no entry = automatic choice
    val openLinksInApps: Boolean = true, val appLock: Boolean = false, val hideInRecents: Boolean = false,
)
interface SettingsRepository {
    val settings: StateFlow<AppSettings?>                       // null until the first read; the splash screen waits for it
    suspend fun update(change: (AppSettings) -> AppSettings)    // one transaction
}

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
    fun editProfile(id: Long? = null)                           // null = create
    fun openShare(ref: FolderSourceRef)
    fun openSettings(group: SettingsGroup? = null)
}
enum class MainTab { HOME, PRODUCTS, WEBSITES, FOLDERS, SETTINGS }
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
    val sender: ShareSender                                     // P4-00
}
```

Each feature exposes one function, called only by `:app`: `fun NavGraphBuilder.homeGraph(services: AppServices, nav: AppNavigator)`.
Received links and files are opened by `:app` itself (`PreviewLink`, `PreviewFile`); feature profiles draws the preview.

### 4.9 State of each screen

Every screen has one `ViewModel` with `val state: StateFlow<XState>` and plain functions for actions. Filtering and sorting run on
`Dispatchers.Default`. Search text, sort, chosen category and slider values survive process death (`SavedStateHandle`).
Every list of links supports multi-select (prompt section 7) through one shared `SelectionState` (a type in `:core:model`, drawn by `:core:ui`).

```kotlin
data class SelectionState(val selectedIds: Set<Long> = emptySet())   // held next to the state of every list: Home, Products, Websites, folder, creator
enum class LinkSort { NEWEST, OLDEST, TITLE, DOMAIN, PRICE_LOW, PRICE_HIGH }
enum class StockFilter { ALL, IN_STOCK, SOLD_OUT, NO_PRICE }
/** One row of the list button at the top right. */
data class CategoryOption(val key: String, val label: String, val count: Int, val folderPath: String? = null, val indent: Int = 0)
data class CategoryMenu(val options: List<CategoryOption>, val selectedKey: String = "all")
data class RangeFilter(val scale: StepRange, val currency: String? = null, val currencies: List<String> = emptyList())

data class HomeState(val links: Load<List<LinkItem>> = Load.Loading, val totalLinks: Int = 0, val query: String = "", val sort: LinkSort = LinkSort.NEWEST,
    val menu: CategoryMenu = CategoryMenu(emptyList()), val waiting: Int = 0, val processing: ProcessingState = ProcessingState())
data class ProductsState(val products: Load<List<LinkItem>> = Load.Loading, val totalProducts: Int = 0, val query: String = "", val sort: LinkSort = LinkSort.NEWEST,
    val stock: StockFilter = StockFilter.ALL, val menu: CategoryMenu = CategoryMenu(emptyList()), val price: RangeFilter? = null,   // null = no prices yet
    val cartCount: Int = 0, val refresh: RefreshState = RefreshState())
data class WebsitesState(val sites: Load<List<LinkItem>> = Load.Loading, val query: String = "", val sort: LinkSort = LinkSort.NEWEST, val menu: CategoryMenu = CategoryMenu(emptyList()),
    val ranges: Map<String, SitePriceRange> = emptyMap(), val price: RangeFilter? = null)
data class FolderTreeState(val info: SourceInfo? = null, val tree: Load<FolderTree> = Load.Loading, val expanded: Set<String> = emptySet(),
    val query: String = "", val showEmpty: Boolean = false, val organize: OrganizeState = OrganizeState(), val aiReady: Boolean = false)
data class FolderPageState(val path: String, val links: Load<List<LinkItem>> = Load.Loading, val totalLinks: Int = 0, val sort: LinkSort = LinkSort.NEWEST,
    val menu: CategoryMenu = CategoryMenu(emptyList()), val price: RangeFilter? = null)
data class CreatorRow(val creator: Creator, val saved: Int)
enum class CreatorSort { FOLLOWERS, SAVED, NAME }
data class CreatorsState(val platform: String, val rows: Load<List<CreatorRow>> = Load.Loading, val query: String = "", val sort: CreatorSort = CreatorSort.FOLLOWERS, val followers: RangeFilter? = null)
data class CreatorState(val creator: Load<Creator> = Load.Loading, val samePerson: List<Creator> = emptyList(), val posts: Load<List<LinkItem>> = Load.Loading,
    val sites: List<CreatorSite> = emptyList(), val question: CreatorMatch? = null)
data class CartState(val items: Load<List<LinkItem>> = Load.Loading, val pricedCount: Int = 0, val total: String? = null, val mixedCurrencies: Boolean = false)
data class ProfilesState(val mine: Load<List<MyProfile>> = Load.Loading, val saved: Load<List<SavedProfile>> = Load.Loading, val canCreate: Boolean = true)
sealed interface ImportState {
    data object Reading : ImportState
    data class Failed(val error: ImportError) : ImportState
    data class LinkReady(val link: SharedLink, val realHost: String, val folderMissing: String?) : ImportState
    data class FileReady(val token: String, val profile: SharedProfile, val links: Int, val folders: Int, val skipped: Int) : ImportState
}
data class AiSettingsState(val settings: AppSettings = AppSettings(), val keys: List<AiKeyInfo> = emptyList(), val usedToday: Int = 0, val models: ModelList? = null,
    val modelsOpen: Boolean = false, val testingKey: Long? = null, val testResult: KeyTest? = null)
```

Browser state stays as in v1.2 (`BrowserPageState`). Backup and Shred are step-by-step screens; their steps are in
SECURITY_PLAN sections 5 and 6.

### 4.10 Pure rules

```kotlin
interface UrlRules {                        // implemented as the v1.2 `object UrlUtils`
    fun extractUrl(text: String?): String?
    fun normalizeUrl(raw: String): String?
    fun domainOf(url: String): String
    fun socialAppFor(url: String): String?
}
interface KeyRules { fun keyOf(url: String): String }           // `object CanonicalKeys`; "" = not a web address
interface SiteNameRules { fun nameOf(domain: String): String }  // `object SiteNames`, section 7
interface MergeRules {                      // `object LinkMerge`
    fun threeWay(base: LinkItem, ours: LinkItem, theirs: LinkItem): LinkItem
    fun mergeDuplicates(keep: LinkItem, others: List<LinkItem>): LinkItem
}
data class StepRange(val stops: List<Double>, val low: Int = 0, val high: Int = stops.lastIndex) {   // section 6
    init { require(stops.size >= 2 && low in stops.indices && high in stops.indices && low < high) }
}
```

The interfaces in this block only document the function shapes. Write them as `object`s, without interfaces.

### 4.11 Theva additions (T5-01)

They come on top of 4.2 to 4.10; where both name a member, this section wins. What each part means is in
[REDESIGN.md](REDESIGN.md) sections 3.8, 5.1, 5.2 and 5.3. Until the named task builds it, a new interface member or pure rule throws
`TODO("T5-xx")`, so nothing can look finished by mistake; the fakes work, but tag names in them need T5-05b.

```kotlin
enum class LinkKind { LINK, MAP, PHONE, EMAIL, FILE }
// LinkItem gains, all with defaults:
//   kind = LinkKind.LINK, detail = "", favourite = false, seenAt: Long? = null, durationSec: Int? = null, brand: String? = null, creatorName: String? = null
data class LinkEdit(val title: String, val detail: String, val creatorName: String?, val price: String?, val brand: String?, val tags: Set<String>)
data class RemovedLink(val link: LinkItem, val removedAt: Long)
interface LinkRepository {                                          // added members
    suspend fun setFavourite(ids: Collection<Long>, on: Boolean)    // sets updatedAt
    suspend fun setSeen(ids: Collection<Long>, at: Long?)           // does not set updatedAt
    suspend fun edit(id: Long, edit: LinkEdit): Outcome<Unit>       // one transaction; a changed title is locked; tags by TagNames
    fun observeRemoved(): Flow<List<RemovedLink>>                   // newest first
    suspend fun restore(ids: Collection<Long>): Int
    suspend fun purgeRemoved(ids: Collection<Long>? = null)         // null = all; for ever
    // delete() keeps its shape and meaning for callers, but moves the rows to removed_links in its transaction.
    // FolderRepository.delete(WITH_LINKS) does the same. rekey() and duplicate merges still delete for real.
}
data class SaveExtras(val tags: List<String> = emptyList(), val creatorName: String? = null, val price: String? = null,
                      val brand: String? = null, val category: LinkCategory? = null)   // category = "Change" in the Add sheet: locked
//   plus(later): tags joined, other values replaced when later has one
// SaveRequest gains: extras = SaveExtras().  SaveResult gains: data class Saved(val linkId: Long).
// PendingLink gains: extras = SaveExtras().
interface PendingRepository {                                       // added member
    suspend fun addExtras(url: String, extras: SaveExtras): Boolean // one transaction, SaveExtras.plus; false = no waiting row
}
data class LinkPeek(val title: String?, val imageUrl: String?, val creatorName: String?, val price: String?, val brand: String?, val durationSec: Int?)
data class ItemDraft(val kind: LinkKind, val title: String, val detail: String, val tags: List<String>, val fileSource: String? = null)   // content:// for FILE
interface SavePipeline {                                            // added members
    suspend fun peek(url: String): Outcome<LinkPeek>                // user asked; GuardedHttp, one page, at most 10 s; kept 10 min so the worker does not read it again
    suspend fun addExtras(url: String, since: Long, extras: SaveExtras): Boolean   // waiting row, or the link created at or after since
    suspend fun saveItem(draft: ItemDraft): SaveResult              // phone, email, place, file: Saved or AlreadySaved, no queue
}
interface LinkOpener { fun openItem(link: LinkItem): Outcome<Unit> }   // added: page, map, dialler (ACTION_DIAL), email (SENDTO), file
interface FileKeeper {                                              // :core:data; files in filesDir/saved_files/<random>/<name>
    suspend fun keep(source: String): Outcome<KeptFile>             // TOO_LARGE above 25 MB, counted while copying
    suspend fun delete(id: String)                                  // called by purgeRemoved, after commit
    fun find(id: String): KeptFileRef?                              // null = gone; id = the part after "kept:"
}
data class KeptFileRef(val name: String, val mime: String, val uri: String)   // content:// address, needs a read grant
// LinkEdits.kt: LinkItem.withExtras, withEdit, withTagNames and ItemAddress.of(kind, detail) = address and key of a number, email or place
data class KeptFile(val id: String, val name: String, val mime: String, val size: Long, val sha256: String)
```

`threeWay` for `seenAt`: the later time, except that "not watched" set meanwhile wins. `FileKeeper` is wired by `AppContainer` and is not in
`AppServices`.

```kotlin
// Pure rules, :core:model, package shelf
enum class Shelf { VIDEOS, SHOPPING, OTHERS }
object Shelves { fun of(link: LinkItem): Shelf?; fun sourceOf(link: LinkItem): String }      // null = ordered product; source = app, shop, or type name
data class CreatorRef(val key: String, val name: String)                                     // "person:7", "youtube:handle" or "name:<lower case>"
object TagNames { fun of(link: LinkItem): List<String>; fun pathFor(link: LinkItem, tag: String, folders: Collection<String>): String }
object TagHints { fun forText(shelf: Shelf, text: String): List<String>; val types: Set<String>; val occasions: Set<String> }
object WordSearch { fun of(query: String): (List<String>) -> Boolean }                       // words from their start, any order, all needed; "sarees" finds "saree"
enum class ShelfSort { NEWEST, OLDEST, LONGEST, SHORTEST, PRICE_LOW, PRICE_HIGH, NAME, SITE }
enum class Facet { APP, CREATOR, TAGS, LENGTH, SHOP, TYPE, BRAND, OCCASION, MORE_TAGS, STOCK }
data class ShelfFilter(val query: String = "", val sort: ShelfSort = ShelfSort.NEWEST, val picks: Map<Facet, Set<String>> = emptyMap(),
    val favourites: Boolean = false, val unseen: Boolean = false, val short: Boolean = false,
    val minPrice: Double? = null, val maxPrice: Double? = null, val currency: String? = null)  // null price = handle at its end
data class ShelfList(val items: List<LinkItem>, val unknownFrom: Int?, val hiddenOtherCurrency: Int)
data class Choice(val value: String, val count: Int)
data class Group(val name: String, val known: Boolean, val links: List<LinkItem>)
object ShelfQuery {
    fun list(all: List<LinkItem>, shelf: Shelf, f: ShelfFilter, creatorOf: (LinkItem) -> CreatorRef?): ShelfList
    fun choices(all: List<LinkItem>, shelf: Shelf, f: ShelfFilter, facet: Facet, creatorOf: (LinkItem) -> CreatorRef?): List<Choice>
    fun groups(all: List<LinkItem>, shelf: Shelf, by: Facet, creatorOf: (LinkItem) -> CreatorRef?): List<Group>   // fullest first, "not known" last
    fun elsewhere(all: List<LinkItem>, not: Shelf, query: String, creatorOf: (LinkItem) -> CreatorRef?): Map<Shelf, Int>
    fun priceStops(prices: List<Double>): List<Double>    // cheapest to dearest; steps 50 <1,000, 100 <2,000, 250 <5,000, 500 <10,000, 2,500 <50,000, then 10,000
}
sealed interface Detected { data class Link(val url: String, val shelf: Shelf, val kind: LinkKind, val name: String) : Detected
    data class Item(val draft: ItemDraft) : Detected; data class Unknown(val text: String) : Detected }
object SmartInput { fun detect(text: String): List<Detected>; fun nameFrom(url: String): String }   // order: email, links, phone, address, unknown
```

```kotlin
enum class MainTab { HOME, VIDEOS, OTHERS, SHOPPING }   // PRODUCTS, WEBSITES, FOLDERS and SETTINGS also stay until T5-27
// AppSettings gains: itemsPerRow = 3, startTab = MainTab.HOME, askBeforeRemoving = true, videoApps: Set<String> = emptySet(),
//   videoSort = ShelfSort.NEWEST, language: String? = null (null = same as the phone). style, paletteId, accent, gridDensity go in T5-27
interface AppNavigator {   // openCreators(platform) and openCreator(id) stay and go to :feature:videos; added:
    fun openAdd(text: String? = null); fun editItem(id: Long); fun openShelf(shelf: Shelf, filter: ShelfFilter? = null, glowId: Long? = null)
    fun openProfilePage(); fun openFavourites(); fun openRemoved(); fun openHowToSave()
}
```

## 5. Database

File `stashista.db`, version 1. Plain SQLite through `SQLiteOpenHelper`, write-ahead logging on, foreign keys on (new), table
change messages as in v1.2 `VaultDatabase`. The **whole** schema below is created in Phase 1, so later phases need no
upgrade. Android 8 has SQLite 3.18: do not use `ON CONFLICT … DO UPDATE` (3.24), window functions (3.25) or `RETURNING` (3.35).

```sql
CREATE TABLE links(
  id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL UNIQUE, canonical_key TEXT NOT NULL UNIQUE CHECK(canonical_key <> ''),
  title TEXT NOT NULL DEFAULT '', description TEXT NOT NULL DEFAULT '', image_url TEXT, favicon_url TEXT,
  domain TEXT NOT NULL DEFAULT '', category TEXT NOT NULL, folder_path TEXT NOT NULL COLLATE NOCASE, social_app TEXT,
  creator_id TEXT, is_image INTEGER NOT NULL DEFAULT 0, price TEXT, original_price TEXT,
  price_approx INTEGER NOT NULL DEFAULT 0, sold_out INTEGER NOT NULL DEFAULT 0, in_cart INTEGER NOT NULL DEFAULT 0,
  is_order INTEGER NOT NULL DEFAULT 0, ordered_at INTEGER, category_locked INTEGER NOT NULL DEFAULT 0,
  title_locked INTEGER NOT NULL DEFAULT 0, user_sorted INTEGER NOT NULL DEFAULT 0, ai_sorted_at INTEGER,
  created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL);
CREATE INDEX idx_links_folder ON links(folder_path);
CREATE INDEX idx_links_creator ON links(creator_id);
CREATE INDEX idx_links_created ON links(created_at);
CREATE TABLE link_tags(
  link_id INTEGER NOT NULL REFERENCES links(id) ON DELETE CASCADE, folder_path TEXT NOT NULL COLLATE NOCASE,
  source TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY(link_id, folder_path));
CREATE INDEX idx_tags_folder ON link_tags(folder_path);
CREATE TABLE folders(
  id INTEGER PRIMARY KEY AUTOINCREMENT, path TEXT NOT NULL COLLATE NOCASE UNIQUE, parent_path TEXT COLLATE NOCASE,
  origin TEXT NOT NULL, created_at INTEGER NOT NULL);
CREATE INDEX idx_folders_parent ON folders(parent_path);
CREATE TABLE pending(
  id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL UNIQUE, title TEXT, folder_path TEXT, added_at INTEGER NOT NULL,
  attempts INTEGER NOT NULL DEFAULT 0, last_error TEXT);

-- creators
CREATE TABLE creators(
  id TEXT PRIMARY KEY, platform TEXT NOT NULL COLLATE NOCASE, handle TEXT NOT NULL, display_name TEXT, profile_url TEXT NOT NULL,
  avatar_url TEXT, followers INTEGER, bio_links TEXT NOT NULL DEFAULT '[]', person_id INTEGER, updated_at INTEGER NOT NULL DEFAULT 0);
CREATE INDEX idx_creators_platform ON creators(platform);
CREATE INDEX idx_creators_person ON creators(person_id);
CREATE TABLE creator_matches(                        -- question and remembered answer
  a_id TEXT NOT NULL, b_id TEXT NOT NULL, strength TEXT NOT NULL, answer TEXT,   -- NULL = not asked, YES, NO
  updated_at INTEGER NOT NULL, PRIMARY KEY(a_id, b_id), CHECK(a_id < b_id));
CREATE TABLE creator_sites(
  id INTEGER PRIMARY KEY AUTOINCREMENT, creator_id TEXT NOT NULL REFERENCES creators(id) ON DELETE CASCADE, url TEXT NOT NULL,
  domain TEXT NOT NULL, kind TEXT NOT NULL, added_by_user INTEGER NOT NULL DEFAULT 0, checked_at INTEGER NOT NULL,
  UNIQUE(creator_id, domain));
CREATE TABLE site_prices(
  domain TEXT PRIMARY KEY, min_price REAL NOT NULL, max_price REAL NOT NULL, currency TEXT, source TEXT NOT NULL,
  approximate INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL);
CREATE TABLE site_checks(domain TEXT PRIMARY KEY, failures INTEGER NOT NULL DEFAULT 0, last_failed_at INTEGER, ai_checked_at INTEGER);

-- profiles
CREATE TABLE my_profiles(
  id INTEGER PRIMARY KEY AUTOINCREMENT, share_id TEXT NOT NULL UNIQUE, name TEXT NOT NULL, about TEXT NOT NULL DEFAULT '',
  photo_file TEXT, created_at INTEGER NOT NULL);     -- at most 3, checked inside the insert transaction
CREATE TABLE my_profile_links(
  profile_id INTEGER NOT NULL REFERENCES my_profiles(id) ON DELETE CASCADE,
  link_id INTEGER NOT NULL REFERENCES links(id) ON DELETE CASCADE, added_at INTEGER NOT NULL, PRIMARY KEY(profile_id, link_id));
CREATE INDEX idx_profile_links_link ON my_profile_links(link_id);
CREATE TABLE saved_profiles(                         -- read-only snapshots
  id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, share_id TEXT NOT NULL, owner_name TEXT NOT NULL, name TEXT,
  about TEXT, title TEXT NOT NULL UNIQUE, shared_on TEXT NOT NULL, received_at INTEGER NOT NULL, photo_file TEXT);
CREATE TABLE saved_folders(
  profile_id INTEGER NOT NULL REFERENCES saved_profiles(id) ON DELETE CASCADE, path TEXT NOT NULL, PRIMARY KEY(profile_id, path));
CREATE TABLE saved_links(
  id INTEGER PRIMARY KEY AUTOINCREMENT, profile_id INTEGER NOT NULL REFERENCES saved_profiles(id) ON DELETE CASCADE,
  url TEXT NOT NULL, title TEXT NOT NULL, description TEXT NOT NULL DEFAULT '', category TEXT NOT NULL, folders TEXT NOT NULL,  -- JSON list
  site_name TEXT, price_now TEXT, price_was TEXT, price_currency TEXT, sold_out INTEGER NOT NULL DEFAULT 0,
  price_approx INTEGER NOT NULL DEFAULT 0, creator_site TEXT, creator_handle TEXT, image_url TEXT);
CREATE INDEX idx_saved_links_profile ON saved_links(profile_id);

-- AI
CREATE TABLE api_keys(
  id INTEGER PRIMARY KEY AUTOINCREMENT, provider TEXT NOT NULL, nickname TEXT NOT NULL, last4 TEXT NOT NULL,
  secret_id TEXT NOT NULL UNIQUE, secret BLOB NOT NULL,
  enabled INTEGER NOT NULL DEFAULT 1, sort_order INTEGER NOT NULL, state TEXT NOT NULL DEFAULT 'OK', created_at INTEGER NOT NULL);
CREATE TABLE api_key_rests(
  key_id INTEGER NOT NULL REFERENCES api_keys(id) ON DELETE CASCADE, model TEXT NOT NULL, until INTEGER NOT NULL, PRIMARY KEY(key_id, model));
CREATE TABLE ai_models(provider TEXT PRIMARY KEY, models TEXT NOT NULL, checked_at INTEGER NOT NULL);
CREATE TABLE ai_cache(                               -- newest 10,000 answers are kept
  canonical_key TEXT NOT NULL, job TEXT NOT NULL, prompt_version INTEGER NOT NULL, model TEXT NOT NULL, answer TEXT NOT NULL,
  created_at INTEGER NOT NULL, PRIMARY KEY(canonical_key, job, prompt_version, model));
CREATE TABLE ai_usage(day TEXT NOT NULL, provider TEXT NOT NULL, requests INTEGER NOT NULL DEFAULT 0, tokens INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(day, provider));
CREATE TABLE ai_queue(                               -- saved links waiting for AI
  link_id INTEGER NOT NULL REFERENCES links(id) ON DELETE CASCADE, job TEXT NOT NULL, input TEXT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
  not_before INTEGER NOT NULL DEFAULT 0, added_at INTEGER NOT NULL, PRIMARY KEY(link_id, job));

-- personal, browser, app
CREATE TABLE personal_details(id INTEGER PRIMARY KEY AUTOINCREMENT, secret_id TEXT NOT NULL UNIQUE, secret BLOB NOT NULL, sort_order INTEGER NOT NULL);   -- label, value, type
CREATE TABLE history(id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL, title TEXT NOT NULL DEFAULT '', visited_at INTEGER NOT NULL);
CREATE INDEX idx_history_visited ON history(visited_at);
CREATE TABLE settings(name TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE import_journal(id INTEGER PRIMARY KEY, step TEXT NOT NULL, files TEXT NOT NULL);
```

Notes:
- Settings are in the database, not in SharedPreferences: no read on the main thread, and backup, import and shred treat them in
  the same transaction. The journal in SECURITY_PLAN 5.4 is then only needed for photo files.
- A sealed value is bound to `secret_id`, a random ID made first. So `seal` (which suspends) runs **before** the transaction, never
  inside it. Import also seals all secrets before its one transaction starts.
- `creator_id` has no foreign key: a creator may be unknown when the link is saved.
- Backup import and the newer tables: `person_id` gets new numbers, so people are never mixed up. A profile with the same `share_id` is
  merged. If that would make more than 3 profiles, the extra ones become Saved profiles and the preview says so; nothing is lost.
- Staging data of an import is a separate file in `cache/import/`, never this database.

### Upgrades

There is no older Stashista database yet, so "tested against a real older database" works like this:
1. **P1-05** writes a filled version 1 file with the real app code and made-up data, and commits it as
   `core/data/src/test/resources/db/v1.db`, together with a text dump of the schema.
2. Until the first APK the user keeps data in (end of Phase 2) the file may be made again. **After that it is frozen.**
3. Any schema change raises the version, adds one `migrateNtoN+1` that only adds tables, columns or indexes, and commits the file of
   the version before it.
4. `MigrationTest` opens **every** stored file with the new code and checks: same schema as a fresh install, same rows, and a
   normal save works. A build check fails if the version is higher than the number of stored files.
5. A newer file opened by an older app is refused with a clear message. Never delete the database on an error.

The way v1.2 did its 1 → 2 upgrade (`VaultDatabase.kt:140-248`) is the model to copy.

## 6. Two-way slider

Values, `:core:model`, no Android:
- Stops: `StepScale.steps(max)` from v1.2, always from 0 to exactly the largest known value. Evenly spaced on screen.
- `StepRange(stops, low, high)` starts at `0 … lastIndex` = full range. Handles stay at least one stop apart. With no known value above zero
  there is no slider.
- **Remember values, not positions.** When links change, an end position stays at the end; other handles go to the nearest stop.
- Filter for a value `v`: known → `stops[low] <= v`, and `v <= stops[high]` unless the handle is at the end (then there is no
  upper limit). Unknown → kept only while `low == 0`, listed after all known ones in the chosen sort order.
- A shop has a range, not a price: keep it when the two ranges overlap.
- **Currency:** the most common one is used; a small switch shows the others. Links in another currency are listed before
  the unknown ones at full range, and hidden and counted in a note once either handle moves. (v1.2 compared all currencies with one limit: FIX-15.)
- Folders: only products have a price. Other links count as unknown.

Labels: full range → "All, ₹0 – ₹64,990" / "Any number of followers". Otherwise "₹500 – ₹2,000", "10K – 1M followers". One formatter for
everything (`PriceDisplay`).

Control, `:core:ui` (`StepRangeSlider(range, label, onChange, onReset)`): Material 3 `RangeSlider` with the stop index as its value; try this before
drawing our own. Light haptic tick when a handle reaches a new stop, at most one per 40 ms. Reset is always
visible, but disabled at full range. TalkBack: each handle has its own name ("Lowest price"), spoken value, and up/down steps by one stop. Filtering runs
150 ms after the last move; labels follow at once.

**Larger steps above 1M (Q1, approved).** Reason: with the v1.2 steps, one creator with 100 million followers gives 2,036 stops, and 10K–1M covers only 1.3% of the line.
With 650 million the v1.2 limit of 5,000 stops is reached at 248 million. Prices are fine (₹150,000 gives 39 stops). Steps above 1M: 500K to 10M, 5M to 100M,
then 50M. Prices and values up to 1M keep the v1.2 steps.

## 7. Site names

`SiteNames.nameOf(domain)` is for display only. Folders keep `Websites/<domain>`.
1. Lower case, remove `www.` `m.` `mobile.` and a final dot. IP address or `localhost`: unchanged.
2. Known brand, also for sub-domains: YouTube (youtu.be), X (x.com, twitter.com), Telegram (t.me), WhatsApp (wa.me), Amazon (all
   countries, amzn.*), BBC, IKEA, H&M, eBay, GitHub and so on. Start from `KNOWN_SITE_NAMES` (`Classifier.kt:109-118`).
3. Hosting services where the sub-domain is the site: `myshopify.com`, `blogspot.*`, `wordpress.com`, `github.io`,
   `substack.com`, `tumblr.com`, `wixsite.com` → `shop.myshopify.com` is "Shop".
4. v1.2 `registrableBase` (`Classifier.kt:445-457`): `amazon.co.in` → `amazon`. First letter large, also after `-`.

Two sites with the same name but different domains in one list: show both domains. **Received links and files, and the browser's address
bar, always show the real host**: `paypal.example` must never look like "PayPal". Folders tab shows no site name at all.

## 8. Problems found in v1.2: fix while porting

Files are in `reference/LinkVault/app/src/main/java/com/linkvault/app/`. Security details: SECURITY_PLAN section 12.

| ID | Problem | Where | Fix |
|---|---|---|---|
| FIX-01 | "Added" is reported before the queue row is written. If Android stops the app, the link is lost | LinkProcessor.kt:107-133 | `submit` returns after commit |
| FIX-02 | Sharing can block the main thread for up to 250 ms | LinkProcessor.kt:100, DuplicateGuard.kt:320-328 | Suspend; ask the database while the set loads |
| FIX-03 | Read, merge and write are three separate steps, and `update` writes every column. An edit in between is lost | LinkProcessor.kt:409-412, 604-608; AiOrganizer.kt:232-235, 314-325; Reclassifier.kt:39-42; PriceRefresher.kt:149-159 | `mutate` in one transaction |
| FIX-04 | AI runs although AI is off: reels, prices, reprocess only check for a key | LinkProcessor.kt:283, 335-349, 523-539; PriceRefresher.kt:141 | One gate in `AiJobs` |
| FIX-05 | AI runs at startup and when Websites opens | LinkVaultApp.kt:56-58, WebsitesScreen.kt:173-178 → SitePriceService.kt:462 | Background refresh has no AI |
| FIX-06 | Up to 5 AI questions for one link, each tried with up to 3 models; a folder is sent one link at a time | LinkProcessor.kt:285-296, 340; FolderTagger.kt:87-106; FolderDetailScreen.kt:533-566 | One batched answer holds folders, price, shop range and creator; cache |
| FIX-07 | 403 counts as "model unavailable"; 429 ignores the reset time | AiClient.kt:680, 793 | Section 4.5: only 401, or 403 with code `invalid_api_key`, is a bad key; a 403 about the model is "model unavailable"; any other 403 is a provider problem and never marks the key |
| FIX-08 | Any read error deletes the stored key; a write error replaces the Keystore key | SecureKeyStore.kt:38-41, 61-65 | `SecretRead.TryAgain` / `Lost`, never delete |
| FIX-09 | Personal details are stored as plain text | VaultDatabase.kt:111-121 | Encrypted rows |
| FIX-10 | Every change reloads the full library for each open screen and for the duplicate check; all links are scanned twice at each start; the queue is read again per link | SqliteLinkRepository.kt:62; DuplicateGuard.kt:274, 297; LinkVaultApp.kt:28-45; LinkProcessor.kt:183, 189 | One shared list; key → ID map; no scans at start; `next()` |
| FIX-11 | After a folder delete, links still count as saved for 0.3 s, or until restart if deleted right after saving | DuplicateGuard.kt:297-310, 388-393; only LinkActions.kt:439 and OrdersScreen.kt:164 call `forget` | `deletedKeys` from the repository; hits confirmed by ID |
| FIX-12 | Creator refresh runs in its own scope that nothing can stop | CreatorResolver.kt:311 | Scope from `AppContainer` |
| FIX-13 | Local network addresses are fetched; AI answers are read without a limit | UrlUtils.kt:170-177; AiClient.kt:375, 747 | `GuardedHttp`, caps |
| FIX-14 | Settings and the Keystore are read on the main thread, also while drawing Settings | SettingsStore.kt:17-49; SettingsScreen.kt:640, 648 | Section 4.8 |
| FIX-15 | Two price parsers disagree ("1.299", Canadian dollars); the price filter mixes currencies | Scraper.kt:1260, LinkComponents.kt:1140; ProductsScreen.kt:186-206 | One parser; section 6 |
| FIX-16 | Merging duplicates is many separate writes; changing the type leaves the order mark | StartupUpgrader.kt:108-113, 160-172; SqliteLinkRepository.kt:366 | `rekey`, `setCategory` in one transaction |
| FIX-17 | The clipboard is read when the Add dialog opens; Android shows a warning | LinkActions.kt:983-995 | Read on tap |
| FIX-18 | Fill hands all personal details to any page; pages can open other apps without a tap | BrowserScreen.kt:204-236, BrowserWebView.kt:94, 178-191 | SECURITY_PLAN section 8 |
| FIX-19 | Folder paths deeper than 5 levels are shortened without telling the user | FolderNormalizer.kt:167 | Show the result before copying |
| FIX-20 | No background work: links wait until the app is opened | LinkVaultApp.kt:46-52 | WorkManager |
| FIX-21 | The folder delete dialog counts a link once per subfolder, and counts tag-only links as deleted | FolderDialogs.kt:101-108, 217 | `deleteImpact` |
| FIX-22 | The filter for all web links would also catch our own `/l#` links | AndroidManifest.xml:46-52 | `IncomingIntentParser` checks for our link first |

### Newer libraries

Versions below are the newest stable ones listed in the Maven repositories on 15 December 2026. P1-01 built all
of them together (debug and minified release) without changing a version; they are in `libs.versions.toml`.

| Library | v1.2 → now | What changes in ported code |
|---|---|---|
| Android Gradle Plugin, Kotlin | 8.2.2, 1.9.22 → 9.5.3, 2.5.0 | No Kotlin Android plugin, no `composeOptions`; `compilerOptions` instead of `kotlinOptions`. `:core:model` uses the Kotlin **JVM** plugin (proven in P1-01, with test fixtures) |
| Compose BOM | 2024.02 → 2026.12.00 | `animateItemPlacement` → `animateItem`; `LocalClipboardManager` → `LocalClipboard` (suspend); `menuAnchor()` needs a type; `autoCorrect` → `autoCorrectEnabled`; the icon library is no longer developed: own icons |
| Coil | 2.5.0 → 3.7.0 | New package `coil3`, separate OkHttp network part, loader built in `:app` on `GuardedHttp` |
| OkHttp | 4.12.0 → 5.5.1 | Response body is never null; separate Android and JVM parts |
| jsoup | 1.17.2 → 1.24.1 | Null annotations; check `NodeFilter` in `buildPageText` |
| Navigation | 2.7.7 → 2.10.2 | Typed routes; predictive back |
| Coroutines, lifecycle, activity, core | → 1.11.0, 2.11.1, 1.13.0, 1.19.1 | `enableEdgeToEdge`; bar colours are ignored from target SDK 35 |
| New: WorkManager 2.12.0 | | Background queue (required by the prompt) |
| New: Biometric 1.4.0 | | App lock and Shred confirmation |
| New: core-splashscreen 1.2.0 | | Waits for settings, so the theme does not flash |
| Tests only: Robolectric 4.18.1, Roborazzi 1.82.0, Turbine 1.2.1, OkHttp `mockwebserver3` | | Fast database and screenshot tests without a phone. With Java 17 they run as Android 15 (SDK 35); newer versions need Java 21. Google's own screenshot tool is still alpha |

## 9. Risks

| Risk | How we handle it |
|---|---|
| **Data loss:** app stopped while saving, failed import, bad upgrade | Queue row first; one transaction per change; section 5 upgrades; kill tests (`SavePipelineTest`, `BackupImportRollbackTest`) |
| **Lost updates** from slow page reads, AI and user edits at the same time | `mutate` + three-way merge; `LostUpdateTest` runs edits during a paused scrape |
| **Main-thread work** | StrictMode crashes debug builds on disk or network use; all interfaces suspend |
| **Modules growing together** | `checkModuleRules`; contracts only change together with this file |
| **Hostile links, files, pages** | SECURITY_PLAN; parsers in one place; fuzz tests |
| **Signing key lost or changed:** no updates, old backups unreadable | Two copies, upload the same key to Play, never rotate |
| **Social sites block reading** | Show what is known, manual entry; never a blocker for saving |
| **Scraper rules get old** | Saved sample pages as tests; live pages only checked by hand |
| **AI costs or limits** | Call-count test, daily limit, cache, batches; tokens per minute measured in P3-06 |
| **Slow with 5,000 links** | One shared list, filtering off the main thread, stable keys; measured in P2-18 and P6-03 |
| **SQLite differs by Android version** | Repository tests also run on an Android 8 emulator at the end of each phase |
| **Library versions do not work together** | P1-01 builds everything before other work starts |
| **App links not verified** | "Open in Stashista" button; plain link always visible |
| **Work interrupted** | Small tasks, commit after each, `docs/PROGRESS.md` |

## 10. Tasks

Each task: one module, its tests first, then code; update PARITY; commit; update `docs/PROGRESS.md` (created in P1-01). Every task also
needs a green `checkModuleRules` and module test run. Short branches are named `task/P2-05-home` and start from the area
branch in the table. Agents: FB feature-builder, LA lead-architect, SE security-engineer, PD product-designer, ST small-task-runner,
GK code-gatekeeper, GH github-manager.

### Phase 1: foundation

| ID | Module | Work | Needs | Proof | Agent | Area branch |
|---|---|---|---|---|---|---|
| P1-01 | build | Wrapper, version catalog, convention plugins, all modules empty, module check, CI (build, test, lint), all library versions in one build | approval | Debug and release build; `ModuleRulesTest` fails on a forbidden dependency | LA | core/foundation |
| P1-02 | core:model | Types and interfaces of section 4; fakes in `testFixtures` | P1-01 | Compiles; `FakeAppServicesTest` | LA | core/foundation |
| P1-03 | core:model | Port `UrlUtils`, `CanonicalKeys`, `FolderNormalizer`, `PriceText`, `StepScale`, `LinkMerge`, with tests against v1.2 results | P1-02 | `UrlUtilsTest`, `CanonicalKeyTest`, `FolderNormalizerTest`, `PriceTextTest`, `StepScaleTest`, `LinkMergeTest` | FB | core/foundation |
| P1-04 | core:model | New: `UrlSafety`, `TextSafety`, `SafeLog`, `SiteNames`, `StepRange`, `LinkMatcher`, `PriceDisplay` | P1-03 | `UrlSafetyTest`, `TextSafetyTest`, `SiteNamesTest`, `StepRangeTest`, `LinkMatcherTest` | SE | core/foundation |
| P1-05 | core:data | Database, full schema, change messages, transactions, stored v1 file | P1-02 | `DatabaseObserveTest`, `SchemaDumpTest`, `MigrationTest` | FB | core/foundation |
| P1-06 | core:data | Link, folder and queue repositories | P1-03, P1-05 | `LinkRepositoryTest`, `FolderRepositoryTest`, `PendingRepositoryTest`, `LostUpdateTest`, `MergeDuplicatesTest` | FB | core/foundation |
| P1-07 | core:data | Creator, price, history, settings, personal details | P1-06 | one test class each, with a fake `SecretStore` | FB | core/foundation |
| P1-08 | core:security | `SecretStore` | P1-02 | `SecretStoreTest` (emulator) | SE | core/foundation |
| P1-09 | core:designsystem | Regular theme, palettes, type, icons, motion; the approved logo as adaptive, round and monochrome icon | approval, P1-02 | `ContrastTest`, screenshots | PD | core/foundation |
| P1-10 | core:ui | `LocalAppServices`, loading/empty/error, tile, row, product card, search, sort menu, category menu, texts for `Failure` | P1-04, P1-09 | Screenshots, `LinkImageTest` | FB | core/foundation |
| P1-11 | app | `AppContainer`, 5 empty tabs, navigation, splash, manifest, StrictMode in debug | P1-07, P1-08, P1-10 | `NavigationTest`, `ManifestSecurityTest`; opens on emulator | FB | core/foundation |
| P1-12 | all | Phase check, **debug** APK to look at (tell the user: do not keep links in it), report | all | Section 12 of the prompt; release mode builds unsigned | GK | |

Together: after P1-02 → P1-03, P1-05, P1-08, P1-09. `core:model` and `core:data` each have one builder at a time.

### Phase 2: save and browse

| ID | Module | Work | Needs | Proof | Agent | Area branch |
|---|---|---|---|---|---|---|
| P2-01 | core:domain | `GuardedHttp`, `HostThrottle` | P1-12 | `GuardedHttpPrivateAddressTest`, `GuardedHttpLimitsTest`, `HostThrottleTest` | SE | core/foundation |
| P2-02 | core:domain | `Scraper`, `Classifier`; sample pages saved as test files | P2-01 | `ScraperTest`, `PriceExtractionTest`, `SoldOutTest`, `ClassifierTest`, `TitleCleanerTest` | FB | core/foundation |
| P2-03 | core:domain | `DuplicateGuard`, `SavePipeline`, worker, `copyIntoLibrary` | P2-02 | `SavePipelineTest`, `DuplicateGuardTest`, `ShareLinkResolveTest`, `ReprocessTest`, `PendingWorkerTest` | FB | core/foundation |
| P2-04 | core:domain | Folder similarity, rule topics, organizer without AI, re-check tool, `LinkOpener` | P2-03 | `FolderSimilarityTest`, `AdditiveSortingTest`, `OrganizerTest`, `ReclassifierTest`, `LinkOpenerTest` | FB | core/foundation |
| P2-05 | core:domain | Prices and shop ranges; creators | P2-03 | `PriceRefresherTest`, `SitePriceTest`, `CreatorResolverTest`, `FollowerCountTest`, `NoAiOnOpenTest` | FB | core/foundation |
| P2-06 | core:data | Library `FolderSource`, distinct counts, `deleteImpact` | P1-12 | `FolderStatsTest`, `FolderSourceContractTest` | FB | core/foundation |
| P2-07 | core:ui | `StepRangeSlider` | P1-12 | `StepRangeSliderTest` with TalkBack actions, screenshots | FB | core/foundation |
| P2-08 | core:ui | Long-press menu, folder picker, dialogs, multi-select for every list, Add link, progress banner | P1-12 | `LinkActionsSheetTest`, `FolderPickerTest`, `FolderDialogsTest`, `AddLinkDialogTest`, `ProcessingBannerTest` | FB | core/foundation |
| P2-09 | core:ui | Folder browser and folder page from any `FolderSource`; filter motion | P2-07, P2-08 | `FolderBrowserTest`, `FolderPageTest`, `FolderVisibilityTest`, `StagedListTest` | FB | tab/folders |
| P2-10 | feature:home | Home | P2-08 | `HomeScreenTest`, `HomeCategoriesTest` | FB | tab/home |
| P2-11 | feature:products | Products | P2-07, P2-08 | `ProductsScreenTest` | FB | tab/products |
| P2-12 | feature:websites | Websites | P2-07, P2-08 | `WebsitesScreenTest`, `SiteNameMatchTest` | FB | tab/websites |
| P2-13 | feature:folders | Folders tab, creator lists and pages | P2-09 | `FoldersScreenTest`, `CreatorsScreenTest`, `CreatorPageTest` | FB | tab/folders |
| P2-14 | feature:cart | Cart, orders, shop hand-off | P2-08 | `CartScreenTest`, `CartSummaryTest`, `OrdersScreenTest` | FB | tab/products |
| P2-15 | feature:browser | Browser, history, two-step Fill | P2-08 | `BrowserSettingsTest`, `BrowserIntentRebuildTest`, `FieldMatcherTest`, `FillHostilePageTest`, `HistoryScreenTest` | SE | tab/websites |
| P2-16 | feature:settings | Theme mode, personal details, tools, stats (simple layout) | P2-08 | `PersonalDetailsTest`, `SettingsScreenTest` | FB | tab/settings |
| P2-17 | app | Wire everything; `IncomingIntentParser`; background work; call `CreatorResolver.resolveForLink` on save; implement `CreatorService.addSite` and `fetchProfilePhoto` | P2-03 to P2-16 | `IncomingIntentParserTest`, `StartupWorkTest`; share a link on the emulator | FB | core/foundation |
| P2-18 | app | 5,000 made-up links: scrolling and start time; baseline profile | P2-17 | Macrobenchmark numbers in PROGRESS | FB | core/foundation |
| P2-00 | build | User makes the release key and types its password (never the agent); signing read from `keystore.properties` outside the repo; debug builds get the ID suffix `.debug` so they install next to the real app | user | APK fingerprint matches the key; a release build without the key fails | LA | core/foundation |
| P2-19 | all | Phase check, freeze `v1.db`, first APK signed with the release key, update test over an older build, report | P2-00, all | as P1-12 | GK | |

Together: one builder in `core:domain` (P2-01 to P2-05 in order), one in `core:ui` (P2-07 to P2-09), one for P2-06. After
P2-09 all six features can be built at the same time against `FakeAppServices`.

### Phase 3: AI

| ID | Module | Work | Needs | Proof | Agent | Area branch |
|---|---|---|---|---|---|---|
| P3-01 | core:data | `AiKeyRepository`, `AiStore` | P2-19 | `AiKeyRepositoryTest`, `AiStoreTest`, `NoPlainSecretsOnDiskTest` | FB | core/foundation |
| P3-02 | core:ai | `GroqProvider`, model choice, headers, errors | P2-19 | `GroqProviderTest` (MockWebServer), `ModelPickTest`, `ModelListTest`, `AiKeyNeverInErrorTest` | FB | core/foundation |
| P3-03 | core:ai | `AiJobs`: gate, key switching, batches, cache, prompts, answer checks | P3-02 | `KeySwitchTest`, `AiAnswerCheckTest`, `AiInjectionTest`, `AiBatchIsolationTest`, `AiRequestContentsTest` | FB, review by SE | core/foundation |
| P3-04 | core:domain | AI queue in the pipeline and organizer | P3-01, P3-03 | `AiCallCountTest` (20 new links ≤ 2 calls, again 0), `AiOffTest`, `AdditiveSortingTest` | FB | core/foundation |
| P3-05 | feature:settings | Settings → AI | P2-19 | `AiSettingsTest`, `KeyTestMessagesTest`, screenshots | FB | tab/settings |
| P3-06 | app | Wire; live test with `GROQ_TEST_KEY`: models, batch size, tokens per minute | P3-04, P3-05 | `GroqLiveTest` (skipped without a key) | FB | core/foundation |
| P3-07 | all | Phase check, APK, report | all | as P1-12 | GK | |

Together: P3-01, P3-02, P3-05.

### Phase 4: sharing and profiles

| ID | Module | Work | Needs | Proof | Agent | Area branch |
|---|---|---|---|---|---|---|
| P4-01 | core:data | Profiles, snapshots, profile folder sources | P3-07 | `ProfileRepositoryTest`, `FolderSourceContractTest` for both, negative-ID test | FB | tab/profiles |
| P4-02 | core:share | `LinkPayloadCodec`, `LinkPrivacyScanner` | P3-07 | `LinkPayloadCodecTest` and its fuzz, golden and limit tests | SE | tab/profiles |
| P4-03 | core:share | File writer, reader, staging, preview source, `SharePlanner` | P4-02 | `StashistaFileAllowListTest`, `NewFieldMustBeClassifiedTest`, `StashistaFileReaderLimitsTest`, `StashistaFileFuzzTest` | SE | tab/profiles |
| P4-04 | core:security | `PhotoSanitizer` | P3-07 | `PhotoSanitizerTest` | SE | tab/profiles |
| P4-05 | core:domain | Creator matching, creator sites, adult filter, public profile photo | P3-07 | `CreatorMatchTest`, `CreatorSitesTest`, `AdultSiteFilterTest` | FB | core/foundation |
| P4-06 | core:ui | Avatar parts and builder; share and "Add to profile" in the long-press menu | P3-07 | `AvatarTest`, screenshots, `LinkActionsSheetTest` | PD, FB | tab/profiles |
| P4-07 | feature:onboarding | Username and photo at first start | P4-04, P4-05, P4-06 | `UsernameTest`, `OnboardingScreenTest` | FB | tab/profiles |
| P4-08 | feature:profiles | My and saved profiles, share screen, link and file preview | P4-01, P4-03, P4-04, P4-05, P4-06 | `ProfilesScreenTest`, `ImportPreviewTest`, `PreviewLoadsNothingTest` | FB | tab/profiles |
| P4-09 | feature:folders | Three-dot menu entries; "Same creator?", joined people, creator websites | P4-01, P4-05 | `FoldersMenuTest`, `CreatorPageTest` | FB | tab/folders |
| P4-10 | web (user's site repo) | `l.html`, `l.js`, `assetlinks.json` with the release fingerprint | P2-00, P4-02, website | `LinkPayloadGoldenTest` in the browser, `WebPageSafetyTest` | SE | in that repo |
| P4-11 | app | Intents for links and files, FileProvider, flood limit, wiring | P4-03, P4-08 | `IncomingIntentParserTest`; send and open a file between two emulators | SE | core/foundation |
| P4-13 | core:domain, core:ai, feature:folders | AI answer also gives creator and shop range (J19, I02, G15 `~` mark; `wantsShopRange` / `wantsCreator` on, max 10 shops a day, once per 30 days, only while saving a shop page or Reprocess); the Organize question dialog (J08) | P3-07, P4-05 | `NoAiOnOpenTest`, `AiCallCountTest` (still at most 2 calls for 20 links), `AiQueueApplyTest` (creator and range applied, never over user edits), `FoldersScreenTest` (question dialog) | FB | core/foundation |
| P4-12 | all | Phase check, APK, report | all | as P1-12 | GK | |

Together: P4-01, P4-02, P4-04, P4-05, P4-06. Then P4-07, P4-08, P4-09.

### Phase 5: settings, backup, shred, themes

**Replaced on 22 Dec 2026.** The user chose the Theva design and asked for two last phases. The tasks of Phase 5 and 6 below, and the unfinished
Phase 4 tasks (P4-02, P4-03, P4-04, P4-07 to P4-12, P4-13b, P4-13c), are now the T5 and T6 tasks in [REDESIGN.md](REDESIGN.md) section 6. The tables
stay for reference. Where REDESIGN.md and this file or the master prompt disagree about look, names, tabs or themes, REDESIGN.md wins.

| ID | Module | Work | Needs | Proof | Agent | Area branch |
|---|---|---|---|---|---|---|
| P5-01 | core:data | `BackupContent` for every table; write gate; `ShredTarget` | P4-12 | `BackupContentTest` (every table and column is covered or listed as left out), `BackupMergeTest` (also more than 3 profiles, and person numbers) | FB | core/foundation |
| P5-02 | core:security | `BackupService` | P5-01 | All `Backup…Test` in SECURITY_PLAN 11 | SE | core/foundation |
| P5-03 | core:security | `ShredService`, interrupted shred | P5-01 | `ShredSelectedTest`, `ShredCrashResumeTest`, `ShredKeystoreTest` | SE | core/foundation |
| P5-04 | core:designsystem | Girly style, all palettes, custom accent | P4-12 | `ContrastTest` for every palette, light and dark | PD | tab/settings |
| P5-05 | core:ui | Girly texts and folder emoji, reduced motion, density, text size 200% | P5-04 | Screenshots in both styles | FB | tab/settings |
| P5-06 | feature:settings | All 8 groups, search, backup and shred screens, About | P5-02, P5-03 | `SettingsSearchTest`, `BackupScreenTest`, `ShredScreenTest` (also the 5-second hold without a phone lock) | FB | tab/settings |
| P5-07 | app | App lock, hide in recents, shred targets for WebView, images and workers | P5-03, P5-06 | `AppLockCoversEveryActivityTest`, `LockedShareHidesTitleTest`, `ShredWebViewTest` | SE | core/foundation |
| P5-09 | core:ui | Folder icon by name: known names, then 22 keyword groups, else a folder (PARITY D30); Regular line icons, Girly emoji | P5-05 | `FolderIconTest` | FB | tab/folders |
| P5-10 | app | Show `DatabaseTooNewException` as a clear on-screen message, never crash, never delete the database (PARITY M05) | P5-02 | `DatabaseTooNewScreenTest` | FB | core/foundation |
| P5-08 | all | Phase check, APK, report | all | as P1-12 | GK | |

Together: P5-01 and P5-04 first; then P5-02 and P5-05; P5-03 after P5-02 (same module).

### Phase 6: hardening and release

| ID | Module | Work | Needs | Proof | Agent | Area branch |
|---|---|---|---|---|---|---|
| P6-01 | docs | Every PARITY row checked again by someone who did not build it | P5-08 | No `todo` left | GK | develop |
| P6-02 | all | Security review; fixes as tasks in their module | P5-08 | Review report, `ReleaseApkScanTest` | SE | task branches |
| P6-03 | app | Start time, 5,000 links, 20,000-link import, small phone memory | P5-08 | Start under 1.5 s, no dropped-frame warnings | FB | core/foundation |
| P6-04 | core:ui | TalkBack, 200% text, landscape, tablet | P5-08 | Accessibility checks in tests, hand check | FB | core/foundation |
| P6-05 | docs | Privacy policy, data safety answers, permissions, What's new | P6-02 | Play policy check | ST | develop |
| P6-06 | app | Real-phone tests (section 11) | user, phone | Filled-in checklist | LA | develop |
| P6-07 | all | Authorship line | P6-02 | Only the first lines change | signature-keeper | develop |
| P6-08 | app | Signed APK, update test from the Phase 5 APK, GitHub release | P6-01 to P6-07, approval | Installs and updates | GH | main |

## 11. What cannot be tested without the user

| Needed | What waits for it |
|---|---|
| **A real phone with USB debugging** (two are better) | WhatsApp sending and opening, the file type it reports, app-link check, start time, dropped frames, haptics, Keystore on real hardware, Fill on real sites, fingerprint, Shred everything |
| **Groq test key** in `GROQ_TEST_KEY` | Live sorting, real limits and headers, batch size. Without it only a fake server is tested |
| **`<username>.github.io` repository** | Web page, `assetlinks.json`, verified app links |
| **Signing key and its password** (typed by the user, before P2-19) | Every APK the user keeps data in, certificate fingerprint, backup after reinstall, update test |
| **Reading Instagram, TikTok and others** | These sites answer differently by country, time and network. Tests use saved pages; live results are never guaranteed |
| **Play Console** | Only if the app goes to the Play Store |

## 12. Decisions by the user

Approved on 15 December 2026: this plan, look **B Shelf**, default palette **Harbour**, logo **C1 Magpie**, and the *proposal* in
each of Q1 to Q4 below. The user can still change Q1 to Q4; ask again if one turns out to cost more than described.

- **Q1 Follower slider.** With the old steps, one very big creator makes the slider almost unusable between 10K and 1M (section 6).
  *Proposal:* above 1M use larger steps: 500K to 10M, 5M to 100M, then 50M. Then 650M followers need 103 stops instead of 5,000.
- **Q2 Crawler name (PARITY G02).** The old app reads some social pages by calling itself Facebook's crawler. The security plan advises an honest
  name. *Proposal:* honest name; some Instagram and Facebook titles, pictures and follower counts will then be missing.
- **Q3 Site icons (PARITY A24).** The old app asks Google for missing icons, so Google learns which sites you save. *Proposal:* stop.
- **Q4 Profile description in shares.** It is not in the prompt's list of shared fields. *Proposal:* include it and show it before
  sending (SECURITY_PLAN 13.2).

Gaps in the prompt, settled here without changing a decision:
- "Move folders" and "checkout hand-off to the shop" are listed as old features, but v1.2 does not have them. They are planned as new
  work (PARITY D12, H04).
- X never shows follower counts without a login, so its follower slider has no values. The list shows "unknown" and hides the slider.
- v1.2 page changes take 693 ms; the prompt allows 150–350 ms. The prompt wins. The folder filter keeps its half second.
- Received files may have 10 folder levels, the library keeps 5 (section 4.6).
- Android cannot put WhatsApp first in its share sheet, so we show our own WhatsApp button.
- Batches: the prompt says 20 links, v1.2 used 25. The prompt wins.
