# Phase 4 design: sharing and profiles

Build plan for tasks P4-01 to P4-13 of [PLAN.md](PLAN.md) section 10. It adds the missing detail so that each task can be
built by one agent that never talks to the others. Requirements: [MASTER_PROMPT.md](MASTER_PROMPT.md) sections 6 to 8.
Formats and threats: [SECURITY_PLAN.md](SECURITY_PLAN.md) sections 2, 3, 7 and 10. If this file and SECURITY_PLAN disagree on a
byte, a limit or a rule, SECURITY_PLAN wins and this file is fixed.

Written 16 Dec 2026 on branch `task/P4-00-design`, from `phase/4` at `a865479`. Nothing here is built yet.

## 0. Questions for the user

Each one blocks only the task named after it. Everything else can start.

1. **Website (P4-10, P4-11, P4-00).** What is your GitHub user name, and may we create (or use) the repository
   `<username>.github.io` for the Stashista link page? The links you send will start with `https://<username>.github.io/l#`
   **for ever**: a custom domain added later would redirect and break every link already sent. Is that OK?
2. **Pictures in saved profiles (P4-01, P4-08).** A received profile, once you save it, can load link pictures from the
   sender's websites at once, or only when you tap **Load pictures** (as in the preview). Loading them tells those sites
   when you look. Proposal: always ask.
3. **HEIC photos (P4-04).** Some phones (many Samsung models) store photos as HEIC. The security plan accepts JPEG, PNG and
   WebP only. Should Stashista also accept HEIC on Android 9 and newer (it is decoded by Android, then saved as a new JPEG
   like any other photo)? Proposal: yes, Android 9+ only.
4. **Adult-site list (P4-05).** Creator websites must never show adult sites. Proposal: a hand-made list of about 300
   domains plus a keyword check, shipped in the app (small, no outside licence). The alternative is a large public list
   (tens of thousands of domains, a few MB, its licence to be checked). Which one?
5. **Flood of links (P4-11).** When another app sends more than 20 links in 10 seconds, the first 20 are saved; the rest
   are held and you are asked once "Save 35 more links from this app?". The held ones are kept in memory, so if Android
   closes Stashista before you answer, they are lost (the sending app can send them again). Is that acceptable, or must
   they also go into the waiting queue (then "No" deletes them again)?
6. **Username at first start (P4-07).** Must the user type a username before using the app, or may they tap **Later**
   (then sharing asks for it)? Proposal: **Later** is allowed; a share cannot be made without a username.
7. **Sharing several selected links (P4-06).** The multi-select bar has no Share yet. Proposal: it sends one plain
   message with the title and address of each selected link (at most 50), not a `.stashista` file. OK?

### Answers (user, 16 Dec 2026)

1. Link page address: `https://sharvinkgit.github.io/` (GitHub Pages of the user's account).
2. Saved profiles and previews load link pictures only after a tap on **Load pictures**.
3. HEIC photos are accepted on Android 9 and newer.
4. Adult creator sites: a small hand-made list (about 300 domains plus keywords), shipped in the app.
5. A flood of links (more than 20 in 10 seconds): the extra links go into the saved waiting queue, never only memory.
6. Username at first start: **Later** is allowed; sharing asks for it when needed.
7. Share in multi-select sends one plain message with up to 50 titles and addresses, no file.

## 1. Order and parallel work

Task branches start from `phase/4` and merge back into it (as this one does). PLAN names area branches; for Phase 4 the
phase branch replaces them. One builder per module at a time.

```
P4-00  contracts (:core:model)                      ── first, alone, small
  ├─ P4-02a  LinkPrivacyScanner + SharedLinks (:core:model)   ─┐ (model: after P4-00, before anyone else edits model)
  │
  ├─ wave 1, in parallel:
  │    P4-01   :core:data      profiles, snapshots, sources
  │    P4-02   :core:share     LinkPayloadCodec              (after P4-02a)
  │    P4-04   :core:security  PhotoSanitizer
  │    P4-05   :core:domain    creator matching, sites, adult filter
  │    P4-06   :core:ui        avatar, share sheet, add to profile
  │    P4-13a  :core:data      AI shop-check reservation     (after P4-01, same module)
  │
  ├─ wave 2:
  │    P4-03   :core:share     file writer/reader, staging, planner   (after P4-02)
  │    P4-06b  features        un-hide Share in selection bars       (after P4-06)
  │    P4-07   :feature:onboarding                                     (after P4-04, P4-05, P4-06)
  │    P4-09   :feature:folders menu + creator page                    (after P4-01, P4-05)
  │    P4-13b  :core:domain    AI creator and shop range               (after P4-05, P4-13a)
  │    P4-10   web repo        (after P4-02 golden file; needs answer 1)
  │
  ├─ wave 3:
  │    P4-08   :feature:profiles                                       (after P4-01, P4-03, P4-04, P4-05, P4-06)
  │    P4-13c  :feature:folders Organize question                      (after P4-09, same module)
  │    P4-11a  :core:domain    SavePipeline.cancel (Undo)              (after P4-13b, same module)
  │
  └─ P4-11  :app  intents, FileProvider, flood limit, wiring           (after P4-03, P4-08, P4-11a)
     P4-12  phase check                                                 (last)
```

Who builds: `opus` = security-critical, or parses untrusted input. `sonnet` = screens, wiring, repositories.
`sonnet+opus-review` = sonnet builds, an opus security review must pass before merge. `free-llm` = small pure work,
always checked by Claude before commit.

| Task | Module | Who |
|---|---|---|
| P4-00 | core:model | opus |
| P4-02a | core:model | opus |
| P4-01 | core:data | sonnet+opus-review (reads staged rows that came from a stranger) |
| P4-02 | core:share | opus |
| P4-03 | core:share | opus |
| P4-04 | core:security | opus |
| P4-05 | core:domain | sonnet+opus-review (adult filter, bio links from the web) |
| P4-06 | core:ui | sonnet (avatar parts: product-designer first) |
| P4-06b | 5 features | free-llm (one-line edits), Claude checks |
| P4-07 | feature:onboarding | sonnet |
| P4-08 | feature:profiles | sonnet+opus-review (preview must load nothing) |
| P4-09 | feature:folders | sonnet |
| P4-10 | web repo | opus |
| P4-11a | core:domain | sonnet |
| P4-11 | app | opus |
| P4-13a | core:data | sonnet |
| P4-13b | core:domain | sonnet+opus-review (AI answer is untrusted) |
| P4-13c | feature:folders | sonnet |
| P4-12 | all | code-gatekeeper (opus) |

## 2. P4-00 Contract changes (:core:model) — opus

PLAN section 4 lacks a few surfaces that Phase 4 needs. This task adds them, updates the fakes in `testFixtures`, and copies
the same blocks into PLAN section 4 in the same pull request (PLAN rule: contracts change only together with PLAN).
No logic beyond fakes. Proof: everything compiles, `FakeAppServicesTest` and every existing test still pass.

### 2.1 Site constant (`ShareConfig.kt`, new)

```kotlin
/** The user's GitHub Pages site (question 1). Changing it breaks every link already sent. */
object ShareConfig {
    const val SITE_HOST = "<username>.github.io"            // filled in when the user answers; lower case
    const val LINK_PREFIX = "https://$SITE_HOST/l#"
    const val APP_SCHEME = "stashista"                       // stashista://l/<payload>
    const val MAX_SELECTION_SHARE = 50                       // question 7
    /** True for https://SITE_HOST/l#… (exact host, path "/l", any case in scheme and host). Never for /login or /l/x. */
    fun isOwnLink(url: String): Boolean
    /** The payload part of an own link, or null. */
    fun payloadOf(url: String): String?
}
```
`isOwnLink` and `payloadOf` are the only logic here: parse with `UrlUtils.parseHttpUrl`, require scheme `https`, host equal
to `SITE_HOST` (ignore case), port 443, path exactly `/l`, no query, fragment present. Test: `ShareConfigTest`
(`/l#x` yes; `/login`, `/l/`, `/l?x#y`, `http://`, `user@host`, other host, `SITE_HOST.evil.example` no).

### 2.2 Sending (`Sharing.kt`, added)

Android cannot put WhatsApp first in its share sheet (SECURITY_PLAN 7), and features may not start intents. So:

```kotlin
enum class ShareTarget { WHATSAPP, ANY_APP }
/** Implemented in :app. Starts the system share; never takes an Intent from outside. */
interface ShareSender {
    val hasWhatsApp: Boolean                                 // com.whatsapp or com.whatsapp.w4b installed (listed in <queries>)
    fun sendText(text: String, subject: String?, target: ShareTarget): Outcome<Unit>      // NOT_FOUND = no app
    /** [contentUri] must be one SharePlanner.createFile returned. Read-only grant, type application/octet-stream. */
    fun sendFile(contentUri: String, target: ShareTarget): Outcome<Unit>
}
```
`AppServices` gets `val sender: ShareSender`. Fake: `FakeShareSender` records calls, `hasWhatsApp` settable.

### 2.3 Profile fields needed to share and re-share (`Profiles.kt`, changed)

```kotlin
data class MyProfile(val id: Long, val name: String, val about: String, val photoFile: String?, val linkCount: Int,
                     val shareId: String = "")               // 32 lower-case hex, from my_profiles.share_id
data class SavedProfile(val id: Long, val title: String, val ownerName: String, val sharedOn: String, val photoFile: String?,
                        val linkCount: Int, val shareId: String = "", val library: Boolean = false,
                        val name: String? = null, val about: String? = null)
interface ProfileRepository {
    // … existing members unchanged …
    suspend fun mine(id: Long): MyProfile?
    suspend fun saved(id: Long): SavedProfile?
    /** IDs of library links in profile [id], newest first. */
    suspend fun linkIds(id: Long): List<Long>
}
```
Snapshot title rule (replaces the fake's guess): base = `"<owner> <name>"` for a profile, `"<owner> library"` for a library;
if taken: `"<base> <date>"`; then `"<base> <date> (2)"`, `"(3)"` … Fake updated to match.

### 2.4 Shop range by AI, at most 10 shops a day, once per 30 days (`Prices.kt`, added; for P4-13)

```kotlin
interface SitePriceRepository {
    // … existing …
    /** One transaction: true and records [now] as site_checks.ai_checked_at when [domain] was not AI-checked in the last
     *  30 days and fewer than [dailyLimit] domains have ai_checked_at >= [dayStart]. Counted before sending, like tryUseRequest. */
    suspend fun tryReserveAiCheck(domain: String, now: Long, dayStart: Long, dailyLimit: Int = 10): Boolean
}
```

### 2.5 Undo for "Open with" (`Saving.kt`, added; for P4-11a)

```kotlin
interface SavePipeline {
    // … existing …
    /** Undo of a save started at [since]: removes the waiting row for [url] (normalised the same way as submit), or deletes
     *  the link with that key if it was created at or after [since]. An older link is never deleted. True = something removed. */
    suspend fun cancel(url: String, since: Long): Boolean
}
```

### 2.6 Smaller additions

- `LinkAction.ADD_TO_PROFILE` (in `:core:ui`, done by P4-06, listed here so the features know it is coming).
- `FolderSourceRef` stays as it is. Navigation keys for it in `:feature:profiles` serialise it as `"lib"`, `"my:<id>"`,
  `"saved:<id>"`, `"preview:<token>"` (helper `FolderSourceRefs.encode/decode` in `:core:model`, decode returns null on
  anything else).
- `Usernames` (pure, `:core:model`): `fun isValid(name: String): Boolean` = `^[A-Za-z0-9._]{3,20}$`; `fun clean(raw: String)`
  trims. Test `UsernameTest` (P4-07 owns the test; the function is written here so P4-03 and P4-07 share it). `free-llm`.
- `ProfileRepository.setSavedPhoto(id: Long, photoFile: String?)`: sets the photo of a saved profile after it was cleaned.
- `Failure` gains `TOO_LARGE` and `UNSUPPORTED` (photo too big / not JPEG, PNG or WebP). `:core:ui` `FailureText` gets their
  texts in the same pull request.
- `AppServices` gains `val sender: ShareSender` (2.2); `FakeAppServices` defaults it to `FakeShareSender()`.

## 3. P4-02a Private links and the shared-link mapping (:core:model) — opus

Both are pure Kotlin and used by `:core:ui` (one link) and `:core:share` (files), so they live in the model, not in
`:core:share` as PLAN says. Deviation recorded here and in PLAN 4.7 by P4-00.

```kotlin
object LinkPrivacyScanner {
    /** SECRET_IN_URL, LOCAL_ADDRESS or null. Pure; never fetches. */
    fun scan(url: String): PrivacyWarning?
    /** Removes trackers with the v1.2 list (UrlUtils' tracking rules), keeps YouTube v and t. Returns [url] unchanged if it cannot parse. */
    fun cleanForSharing(url: String): String
}
object SharedLinks {
    /** What may leave the phone for one library or snapshot link (allow-list, SECURITY_PLAN 3.4). */
    fun from(link: LinkItem): SharedLink
}
```

Rules of `scan`:
- Split the query names, the fragment (as `a=b&c` pairs and as plain words) and the user-name part into words on
  `[^A-Za-z0-9]` and camelCase. Flag `SECRET_IN_URL` if any word, lower-cased, is one of
  `token access_token key apikey auth session sid code sig signature password otp invite jwt` (also compound names:
  `access_token`, `api_key`, `x-amz-signature`, `X-Amz-Credential`). Whole words only: `keyboard`, `codecs`, `authors` are not flagged.
- Flag `LOCAL_ADDRESS` if the host is `localhost`, ends in `.local` or `.internal`, or is a literal IPv4/IPv6 in a range that
  `GuardedHttp` refuses (copy the range table from `:core:domain` `AddressPolicy` into the model as pure code; no DNS).
- Threat blocked: T4, a private document or login link sent by mistake. False alarms are fine.

`cleanForSharing` reuses the tracking-parameter rules already in `UrlUtils` (expose `UrlUtils.stripTrackers(url)`; do not
copy the list). It does **not** run `normalizeUrl` (that also unwraps redirects and could change the link).

`SharedLinks.from(link)`:
| SharedLink field | From |
|---|---|
| url | `cleanForSharing(link.url)` |
| title, description | `link.title`, `link.description` |
| category | `link.category` |
| folders | `listOf(link.folderPath) + link.tags.map { it.folderPath }`, distinct ignoring case |
| siteName | `SiteNames.nameOf(link.domain)` |
| price | null unless PRODUCT and `PriceText.amountOf(price) != null`: `SharedPrice(now = plain decimal of the amount, was = same for originalPrice, currency = PriceText.currencyOf(price), sold = soldOut, approx = priceApprox)` |
| creator | `creatorId` `"platform:handle"` split at the first `:` → `SharedCreator(platform, handle)`; null otherwise |
| imageUrl | `UrlSafety.parse(link.imageUrl)?.url` |

Never read: `id`, `canonicalKey`, `faviconUrl`, `inCart`, `isOrder`, `orderedAt`, locks, `userSorted`, `aiSortedAt`,
`createdAt`, `updatedAt`, `socialApp`, `isImage`.

Tests: `LinkPrivacyScannerTest` (each word flagged; `keyboard`, `?codec=h264`, `/auth/` in the path **not** flagged (path is
out of scope, SECURITY_PLAN 3.5); `?Token=1` flagged; `#access_token=x` flagged; `http://192.168.1.4/`, `http://[::1]/`,
`printer.local` flagged), `SharedLinksTest` (every field; a cart, ordered, locked link gives the same `SharedLink` as a
plain one with the same visible fields).

PARITY: E15 (plain share unchanged).

## 4. P4-01 Profiles, snapshots, profile folder sources (:core:data) — sonnet+opus-review

Tables exist (PLAN 5). No schema change, no database version change (`FrozenFixtureTest` must still pass).

Files (all `com.stashista.core.data`):
- `SqliteProfileRepository(db: StashistaDatabase, photosDir: () -> File) : ProfileRepository`
- `MyProfileFolderSource(db, links: LinkRepository, id: Long) : FolderSource`
- `SavedProfileFolderSource(db, id: Long, picturesAtOnce: Boolean) : FolderSource`
- `DataFolderSources(library: LibraryFolderSource, db, links, preview: (String) -> FolderSource) : FolderSources`
  (replaces the current class that throws).

Rules:
- `create`: in one immediate transaction, `SELECT COUNT(*) FROM my_profiles`; 3 → `PROFILE_LIMIT`. Name: `TextSafety.clean(name, 60)`,
  blank → `EMPTY_NAME`; about: `TextSafety.clean(about, 300)`. `share_id` = 16 bytes from `SecureRandom`, lower-case hex.
- `update` keeps `share_id`. `delete`/`deleteSaved` delete the row (links stay; cascade removes rows of `my_profile_links`,
  `saved_folders`, `saved_links`), then, after commit, delete the old photo file if it is inside `photosDir()`. A photo
  replaced by `update` is deleted the same way. Never delete a file outside `photosDir()` (a path is data).
- `addLinks`: `INSERT OR IGNORE`, only IDs that exist in `links` and are `> 0`. `removeLinks`: delete rows. One transaction each.
- `observeMine`: `linkCount` counts only rows whose link still exists (cascade already guarantees it).
- `saveSnapshot(staged)`: build the title (rule 2.3), then one transaction: insert `saved_profiles`, every
  `staged.folders()` into `saved_folders`, every `staged.links()` row into `saved_links` (`folders` as JSON array of paths).
  Collect the flow inside the transaction (no network, staging file only). **`saveSnapshot` never handles photos:**
  P4-08 cleans the photo with `PhotoSanitizer` and then calls `setSavedPhoto(id, file)` (2.6).
- `kind` is `"library"` or `"profile"`; `shared_on` = profile `date` as given (already checked by the reader).

Folder sources:

| Source | abilities | info | tree | links |
|---|---|---|---|---|
| My profile | `EDIT_LINKS, SHARE, REMOVE_FROM_PROFILE, PICTURES_AT_ONCE` | `SourceInfo(name, null, about, created_at)`; null when deleted | library folders used by its links, plus their ancestors; counts = distinct profile links | library rows joined with `my_profile_links`, newest first; `path` filters like `observeByFolder` |
| Saved profile | `COPY_OUT, SHARE` (+ `PICTURES_AT_ONCE` only if question 2 says so) | `SourceInfo(title, ownerName, about, received_at)` | `saved_folders` (also empty ones) + counts from `saved_links.folders` | rows mapped to `LinkItem` with `id = -saved_links.id` |
| Library | unchanged | | | |

Mapping a snapshot row to `LinkItem`: `id = -row.id`, `canonicalKey = CanonicalKeys.keyOf(url).ifEmpty { "snapshot:" + url }`,
`domain = UrlUtils.domainOf(url)`, `folderPath = folders[0]`, `tags = rest as TagSource.USER`, price fields back to display
text through `PriceDisplay`, `createdAt = updatedAt = received_at`, everything else default. A snapshot keeps 10 levels; it is
never normalised to 5 here (that happens in `copyIntoLibrary`).

Risks: lost update (none: snapshots are read-only); data loss (deleting a profile must never delete a library link: test);
untrusted input (rows came from a file the reader already checked; still bind every value as an SQL argument).

Tests: `ProfileRepositoryTest` (4th profile = `PROFILE_LIMIT` also with two concurrent `create`; delete keeps links; deleted
link leaves the profile; addLinks ignores negative and unknown IDs; snapshot title "asha Skincare", then
"asha Skincare 2026-12-15", then "(2)"; snapshot of 20,000 links in one transaction under 5 s on Robolectric; photo file
outside `photosDir` is not deleted), `FolderSourceContractTest` run for **both** new sources (first value at once, value only
on change, null info after delete, whole-subtree links), `NegativeIdTest` (a snapshot row's ID passed to
`LinkRepository.get`, `mutate`, `delete`, `setInCart` finds and changes nothing).

PARITY: B11 (profile links move in `rekey`; already done, keep it green), D07 (distinct counts).

## 5. P4-02 LinkPayloadCodec (:core:share) — opus

File: `core/share/src/main/kotlin/com/stashista/core/share/DefaultLinkPayloadCodec.kt`, `class DefaultLinkPayloadCodec : LinkPayloadCodec`.
Pure JVM apart from `android.util.JsonReader`; tests run on Robolectric. No `Context`.

### 5.1 Bytes, version 1 (SECURITY_PLAN 2.2)

```
link    = ShareConfig.LINK_PREFIX + payload
payload = "1" + B64 + "z"                       total length 3 … 1,500 characters
B64     = base64url (RFC 4648 §5, alphabet A–Z a–z 0–9 - _), no padding, of ZLIB
ZLIB    = zlib stream (RFC 1950: 2-byte header, deflate, Adler-32), java.util.zip.Deflater(level 9, nowrap = false)
JSON    = UTF-8, one object, no whitespace, keys in this order, absent keys left out:
          {"u":…,"k":…,"t":…,"d":…,"f":[…],"s":…,"c":…}
```

| Key | Type | Required | Write rule | Read rule (after the steps in 5.3) | Threat |
|---|---|---|---|---|---|
| `u` | string | yes | `cleanForSharing(url)`; must pass `UrlSafety.parse` and be ASCII | ≤ 2,048 chars, ASCII only, `UrlSafety.parse` (http/https, real host, no user part) else `BAD_ADDRESS` | T2 `javascript:`, `intent:`, `user@host` |
| `k` | string | yes | `p` PRODUCT, `w` WEBSITE, `s` SOCIAL | any other value or missing → `DAMAGED` | |
| `t` | string | no | `TextSafety.clean(title, 200)`; omit if empty | `TextSafety.clean(t, 200)` | T2 hidden and direction characters |
| `d` | string | no | `clean(description, 300)` | `clean(d, 300)` | |
| `f` | array of strings | no | path segments of the **main** folder only, ≤ 10, each `clean(…, 60)` | more than 10 → first 10; each `clean(…, 60)`; `/` in a name → replaced by space; empty names dropped | path injection, deep trees |
| `s` | string | no | `clean(siteName, 60)` | `clean(s, 60)`; shown only as a label, never instead of the host | T2 fake site name |
| `c` | string | no | creator handle, only if it passes the read rule and its site is the site of `u` (else the reader would name another person) | `^[A-Za-z0-9._-]{1,60}$` else dropped | |

Written as `SharedLink`: decode returns `price = null`, `imageUrl = null`,
`creator = c?.let { SharedCreator(UrlUtils.socialAppFor(u)?.lowercase() ?: "", it) }?.takeIf { it.site.isNotEmpty() }`,
`folders = listOfNotNull(f.joinToString("/").ifEmpty { null })`, `siteName = s`.

JSON string escaping on write: `"` → `\"`, `\` → `\\`, U+0000–U+001F → `\u00XX` (lower-case hex), everything else raw UTF-8.
(Text was already cleaned, so control characters should not occur; the rule is for safety.)

### 5.2 Making it fit (encode)

Order, stop at the first that fits in 1,500: full → drop `d` → drop `f` → drop `c` → drop `s` → cut `t` to 80 code points →
drop `t`. Still too long → `encode` returns null; the screen shares the plain link and says
"This link is too long for a Stashista link." Invalid `u` (not `UrlSafety`, or non-ASCII after cleaning) → null too.

### 5.3 Decode, in this exact order (first failure wins)

| # | Check | Result on failure |
|---|---|---|
| 1 | `payload.length in 3..1500` | DAMAGED |
| 2 | first char `'1'`; if it is another `[0-9A-Za-z]` | NEWER_VERSION; anything else DAMAGED |
| 3 | last char `'z'` | DAMAGED (cut off by the chat app) |
| 4 | middle matches `^[A-Za-z0-9_-]+$` | DAMAGED |
| 5 | base64url decode (no padding; length % 4 == 1 is invalid) | DAMAGED |
| 6 | `Inflater(nowrap = false)`: inflate into a buffer that stops at **8,192** bytes; more output → | DAMAGED |
| 7 | `inflater.finished()` and `inflater.remaining == 0` (no trailing bytes, checksum checked by zlib) | DAMAGED |
| 8 | strict UTF-8 (`CharsetDecoder` with `CodingErrorAction.REPORT`) | DAMAGED |
| 9 | `JsonReader` not lenient; top value is an object; depth ≤ 3; a repeated key, wrong type, or anything after the object | DAMAGED |
| 10 | field rules of 5.1; unknown keys skipped | DAMAGED / BAD_ADDRESS |

Messages (`:core:ui`, P4-06): DAMAGED and TOO_LARGE → "This Stashista link is damaged or was cut off." NEWER_VERSION →
"This link was made by a newer version of Stashista. Update the app to open it." BAD_ADDRESS → "This link points to an
address Stashista does not open." `decode` never throws (catch everything except `CancellationException`, return DAMAGED)
and never touches the network or disk. Threats: zip bomb (step 6), memory (1,500 chars in, 8 KB out), hostile text (T2).

### 5.4 Tests (`core/share/src/test/...`)

- `LinkPayloadCodecTest`: round trip of every field; Indian scripts with U+200C/U+200D kept; emoji; RTL override removed;
  each read failure of 5.3 with its exact `ImportError`; `u` = `javascript:alert(1)`, `intent://…`, `https://a@b.example`,
  `file:///x`, 2,049 chars → BAD_ADDRESS; `k` = `x` → DAMAGED; repeated `"u"` → DAMAGED; `{"u":…}{}` → DAMAGED.
- `LinkPayloadDropOrderTest`: description of 300 chars and a URL of growing length: the dropped fields appear in exactly
  the 5.2 order; `encode` returns null only when even `u` alone is over 1,500; every non-null result is ≤ 1,500 and decodes.
- `LinkPayloadInflateCapTest`: a valid zlib stream of 8,192 bytes of JSON decodes; 8,193 → DAMAGED; a 1,500-char bomb that
  inflates to 10 MB stops after reading at most 8,193 bytes of output (measure with a counting buffer).
- `LinkPayloadLimitTest`: largest legal JSON (all fields at their limits) ≤ 8,192 after encoding; a typical product link
  with all fields ≤ 400 chars.
- `LinkPayloadFuzzTest`: seed 42, 20,000 mutations of 50 valid payloads (bit flips in the base64 text, cuts at every length,
  inserted characters, random strings of the safe alphabet); `decode` never throws, never takes more than 50 ms, and
  every `Ok` passes `UrlSafety.parse`.
- `LinkPayloadGoldenTest`: reads `core/share/src/test/resources/payload-golden.json`, a list of
  `{"name":…, "payload":…, "expect": {SharedLink fields} | {"error":"DAMAGED"}}` (at least 30 cases: every row of 5.3, the
  drop order, Unicode). The **same file** is copied into the web repo for `l.js` (P4-10). The golden test checks
  decode results only: Deflater output may differ between zlib versions, so encode is tested by round trip, never by bytes.

PARITY: none from v1.2 (new). Keep E15 plain sharing working.

## 6. P4-03 `.stashista` files, staging, preview source, SharePlanner (:core:share) — opus

Files (`com.stashista.core.share`):
- `StashistaFormat.kt` — constants below.
- `JsonGuardInputStream(inner: InputStream, maxString: Int = 400_000, maxDepth: Int = 8) : InputStream`
- `CountingInputStream(inner, limit: Long, onOver: () -> Nothing)`
- `DefaultStashistaFileWriter : StashistaFileWriter`
- `DefaultStashistaFileReader(stagingDir: () -> File) : StashistaFileReader`
- `StagingDatabase` (one SQLite file per import) and `SqliteStagedImport : StagedImport`
- `DefaultImportInbox(context: Context, reader, stagingDir: () -> File, ownAuthority: String) : ImportInbox`
- `ImportPreviewSource(staged: StagedImport) : FolderSource` and `fun previewSource(inbox: ImportInbox, token: String): FolderSource`
- `DefaultSharePlanner(sources: FolderSources, profiles: ProfileRepository, settings: SettingsRepository, links: LinkRepository,
  outDir: () -> File, toContentUri: (File) -> String, photos: () -> File, clock: () -> Long) : SharePlanner`

### 6.1 Bytes (SECURITY_PLAN 3.1)

| Offset | Size | Value | Reader on mismatch |
|---|---|---|---|
| 0 | 8 | `89 53 54 53 48 0D 0A 1A` | `89 53 54 42 4B 0D 0A 1A` (backup) → IS_A_BACKUP; else NOT_OURS |
| 8 | 2 | version, big-endian, `00 01` | `> 1` → NEWER_VERSION; `0` → DAMAGED |
| 10 | 2 | reserved `00 00` | DAMAGED |
| 12 | … | one gzip member (RFC 1952) of the JSON, `GZIPOutputStream` | broken → DAMAGED |

A file shorter than 12 bytes → NOT_OURS. Threat: a renamed file of any kind (T1); WhatsApp hides the extension, so only
the magic decides.

### 6.2 JSON (allow-list, SECURITY_PLAN 3.2)

Writer order, exactly: `kind, id, owner, name, about, date, photo, folders, links`; absent values left out; no whitespace.

| Key | Type | Rule (reader) | Write |
|---|---|---|---|
| `kind` | string | `"profile"` or `"library"`, else DAMAGED | |
| `id` | string | `^[0-9a-f]{32}$` else DAMAGED | profile: its `shareId`; library: new random each time; re-share of a saved profile: its `shareId` |
| `owner` | string | `TextSafety.clean(…, 20)`; empty → DAMAGED | username; re-share: original `ownerName` |
| `name` | string | profile: `clean(…, 60)`, empty → DAMAGED; library: ignored | |
| `about` | string | profile: `clean(…, 300)`; library: ignored | PLAN Q4 approved: included, shown before sending |
| `date` | string | `^\d{4}-\d{2}-\d{2}$` and a real date (`LocalDate.parse`) else DAMAGED | today, phone's time zone |
| `photo` | string | profile only; standard base64 with padding; decoded ≤ 300 KB and starts `FF D8 FF`, else the photo is dropped (file still opens) | only if the user switched it on: the cleaned 512 px JPEG |
| `folders` | array | must come before `links`; ≤ 5,000 entries else TOO_LARGE | parents before children |
| `links` | array | must come after `folders` (else DAMAGED); ≤ 20,000 else TOO_LARGE | |

Folder object `{"n": string, "p": int}`: `n` = `clean(…, 60)`, empty or containing `/` → DAMAGED; `p` = -1 or
`0 ≤ p < own index` else DAMAGED; depth (root = 1) ≤ 10 else DAMAGED; two folders with the same full path ignoring case
→ DAMAGED. Path = parent path + `/` + n. Loops are impossible because `p` < index.

Link object:
| Key | Rule | Bad value |
|---|---|---|
| `u` | `UrlSafety.parse`, ≤ 2,048 | link **skipped and counted** |
| `k` | `p`/`w`/`s` | skipped and counted |
| `t` | `clean(…, 300)` | |
| `d` | `clean(…, 1000)` | |
| `f` | array of ints, ≤ 20, each `0 ≤ i < folderCount`; empty or missing = no folder | out of range or > 20 → DAMAGED (structural) |
| `s` | `clean(…, 60)` | |
| `price` | object: `now`, `was` match `^(0|[1-9][0-9]{0,9})(\.[0-9]{1,4})?$` and ≤ 1,000,000,000; `cur` `^[A-Z]{3}$`; `sold`, `approx` booleans | price dropped, link kept |
| `by` | object: `site` lower case in `FolderNormalizer.CREATOR_PLATFORMS` (lower-cased); `handle` `^[A-Za-z0-9._-]{1,60}$` | creator dropped |
| `img` | `UrlSafety.parse` | dropped (SECURITY_PLAN 3.3) |

Everywhere: unknown keys are skipped (`skipValue`, still under the guard); a repeated key, a wrong JSON type or data after
the top object → DAMAGED. After the object the gzip stream must be at its end (`read() == -1`), else DAMAGED. A file with
zero usable links and zero folders → NOTHING_USABLE.

### 6.3 Limits and where they bite (SECURITY_PLAN 3.3)

| Limit | Where | Result |
|---|---|---|
| 25 MB file | `DefaultImportInbox` copy loop, counting; stops at byte 25 MB + 1 | TOO_LARGE |
| 100 MB expanded | `CountingInputStream` between `GZIPInputStream` and the guard | TOO_LARGE |
| 400,000 bytes in one string | `JsonGuardInputStream` (counts raw bytes between quotes, follows `\"` and `\\`) | TOO_LARGE |
| depth 8 | `JsonGuardInputStream` (`{` `[` outside strings) | DAMAGED |
| 20,000 links / 5,000 folders | read loop counters | TOO_LARGE |

The guard throws a private `GuardTripped(error)`; the reader maps it. `IOException`, `EOFException`, `ZipException`,
`IllegalStateException`, `NumberFormatException`, `MalformedJsonException` → DAMAGED. `CancellationException` is rethrown
after the staging file is deleted.

### 6.4 Reading and staging (`ImportInbox.open`)

1. Accept `content://` only; parse with `Uri.parse`; reject when the authority (after removing any `user@` part) equals
   `ownAuthority` or starts with the app's package name → NOT_OURS. Threat T5: another app making us read our own files.
2. `withContext(Dispatchers.IO)`: open with `ContentResolver.openInputStream`; copy into `stagingDir()/<UUID>.bin` while
   counting (6.3). Never use a name from the sender.
3. `reader.read(FileInputStream(copy))`: header (6.1) → gzip → counting → guard → `android.util.JsonReader` (not lenient).
4. Rows go into `stagingDir()/<UUID>.db` (`SQLiteDatabase.openOrCreateDatabase`, no WAL), tables:
   `meta(k TEXT PRIMARY KEY, v TEXT)`, `folders(pos INTEGER PRIMARY KEY, path TEXT NOT NULL)`,
   `links(id INTEGER PRIMARY KEY AUTOINCREMENT, url, title, description, category, folders, site_name, price_now, price_was,
   price_currency, sold_out, price_approx, creator_site, creator_handle, image_url)` (same columns as `saved_links`), inserted in
   transactions of 500. Links are stored with folder **paths** (JSON array), not indices.
5. The photo bytes go to `meta` as base64 only until P4-08 cleans them; `StagedImport.profile.photoJpeg` reads them lazily.
6. Delete the `.bin` copy. Return `SqliteStagedImport` with token = the UUID; keep it in a map in memory.
7. `discard()` deletes the `.db`. P4-11 deletes everything in `stagingDir()` at app start (`StartupWork`).

`ImportPreviewSource`: abilities = `{ COPY_OUT }` only (no `PICTURES_AT_ONCE`: threat T3, PLAN 4.6). `LinkItem.id = -rowid`,
mapping as in section 4. Info: `SourceInfo(name ?: "Library", owner, about, null)`; null after discard.

### 6.5 Writer and SharePlanner

`plan(ref)`: opens the source, takes its tree and all links (`observeLinks(null).first()`), maps each with
`SharedLinks.from` and fills `warnings[link.id] = LinkPrivacyScanner.scan(sharedUrl)` for flagged links. Library and my
profile: owner = `settings.username`; missing username → `createFile` returns `Failed(EMPTY_NAME)`.

`createFile(plan, folders, includeLinks, withPhoto)` on IO:
1. Links to write = links of the source whose id is in `includeLinks` **and** whose main folder or any tag is inside a
   ticked folder (or that have no folder in the tree when the root is ticked). Folders written = ticked folders, plus
   ancestors of any written folder, sorted so parents come first; each link's `f` lists only written folders.
2. Header: kind library for `FolderSourceRef.Library`, else profile. Photo only if `withPhoto` and the profile has a photo
   file inside `photos()`: read it (already a cleaned 512 px JPEG), base64.
3. Write to `outDir()/<UUID>/<safe>.stashista`, safe = profile name with `[^A-Za-z0-9_-]` → `_`, cut to 40, else
   `stashista`; via a temp name then rename. Return `Outcome.Ok(toContentUri(file))`. Storage error → `STORAGE`.
4. The writer accepts only `SharedProfile`, folder paths and `Flow<SharedLink>` (allow-list, SECURITY_PLAN 3.4).

Tests:
- `StashistaFileAllowListTest` (canary): fill every column of `links`, `link_tags`, `my_profiles`, `api_keys` (fake secret),
  `personal_details`, `history`, `settings` and cart/order flags with unique markers (`MARK-<column>`); plan and write a
  library and a profile; gunzip; assert only the markers of shared fields appear.
- `NewFieldMustBeClassifiedTest`: by reflection list the properties of `LinkItem`, `MyProfile`, `SavedProfile`,
  `AppSettings`, `Creator`, `SharedLink`, `SharedProfile`, `SharedPrice`, `SharedCreator`; each must be in a map
  `SHARED`/`NEVER_SHARED` in the test; an unlisted one fails.
- `StashistaFileReaderLimitsTest`: 25 MB + 1 file; 100 MB + 1 expanded (gzip bomb of zeros inside a string and outside);
  one string of 400,001 bytes (reader stops before 1 MB is read into memory); depth 9; 20,001 links; 5,001 folders;
  folder depth 11; `p` equal to own index; `f` with 21 entries; each header byte wrong (magic, backup magic, version 2,
  version 0, reserved 1); short file of 11 bytes.
- `StashistaFileFuzzTest`: seed 7; 5,000 cases from 5 valid files: cut at every 97th byte, random bit flips in the gzip
  part and in the JSON before gzip, nested arrays, repeated keys, giant numbers; never throws, never leaves a staging file
  after a failure, never takes more than 2 s per case.
- `StashistaFileRoundTripTest`: write then read gives the same folders, links, counts; `skipped` counts bad URLs.
- `ImportInboxTest`: own authority, `user@ownAuthority`, `file:` and `http:` refused; staging files gone after discard and
  after a failure; cancel mid-read deletes them.
- `SharePlannerTest`: unticked folder removes its links; a link tagged in a ticked folder stays; warned links are
  listed; no username → EMPTY_NAME; re-share of a saved profile keeps owner and id; photo only when asked.

PARITY: none from v1.2 (new feature, prompt section 7).

### 6.6 As built (T6-02, 22 Dec 2026): what differs from the text above

- **Things that are not web links** (phone, email, typed place, kept file) are not in `SharePlan.links` and are counted in
  `SharePlan.leftOut`. A folder that holds only such things is not in the plan either. `SharePlan.chosen(folders, ids)` gives the
  links that would go; the screen counts with it and `createFile` sends with it.
- **Ticks are exact.** A link goes when one of its own folders is ticked. A ticked parent does not count, else a folder that was
  unticked would still be sent. Unticking a parent must untick what is below it in the screen.
- **Extra limits**: 32 names in one JSON object, numbers and names count like strings (400,000 bytes), and 20,000,000 letters for the
  folder paths of all links together (a 2 MB file could otherwise become 1 GB once saved). A photo is at most 300,000 bytes, which
  is exactly 400,000 in base64, and at most 1,024 x 1,024.
- **One gzip member, no flags, nothing after it.** `GZIPInputStream` is not used: a file of many empty members overflows its stack.
- **Staging** is one table with the links. Profile, photo and folders (5,000 at most) stay in memory. Files go after discard, failure
  and cancel; at the first use in a new process; and when a fourth file is opened or the preview is older than one hour.
- The counting stream is part of `JsonGuardInputStream`. `ownAuthority` is not needed: the package name and the owner of the
  provider are checked. The file name falls back to `Link-Nest.stashista`.

## 7. P4-04 PhotoSanitizer (:core:security) — opus

File: `com.stashista.core.security.AndroidPhotoSanitizer(context: Context, photosDir: () -> File, clock) : PhotoSanitizer`.
`clean(source)`: `source` is a `content://` address (Photo Picker), or an absolute path inside the app's cache (fetched
profile photo). Anything else → `INVALID_LINK`. Returns `Outcome.Ok(fileName)`: a new file in `photosDir()`, name
`<UUID>.jpg`. The caller deletes a temporary source file.

Steps (SECURITY_PLAN 10), all on `Dispatchers.IO`:
1. Copy into a temp file in the cache while counting; over 20 MB → `Failed(TOO_LARGE)` (new `Failure` values, 2.6;
   messages "This photo is too large." / "Use a JPEG, PNG or WebP photo."). Disk error → `STORAGE`.
2. Sniff the type from bytes, never from the name or MIME: JPEG `FF D8 FF`; PNG `89 50 4E 47 0D 0A 1A 0A`; WebP
   `52 49 46 46 ?? ?? ?? ?? 57 45 42 50`; HEIC only if question 3 says yes (`ftypheic`/`ftypheix`/`ftypmif1` at offset 4) and API ≥ 28.
   Other → `UNSUPPORTED`.
3. `BitmapFactory.Options.inJustDecodeBounds`; width or height ≤ 0 → `UNSUPPORTED`; `w * h > 50_000_000` → `TOO_LARGE`.
4. `inSampleSize` = largest power of two that keeps the short side ≥ 512; decode `ARGB_8888`, `inPreferredColorSpace = SRGB` (API 26).
5. Orientation from `android.media.ExifInterface(InputStream)` (no new library); rotate/flip by the 8 EXIF values.
6. Centre-crop to a square, draw into a **new** 512 × 512 `ARGB_8888` bitmap with filtering; recycle the others.
7. `compress(JPEG, 85)` into `<UUID>.jpg.tmp`, then rename. Never copy bytes of the original. Delete the temp copy in `finally`.

Threats: GPS and camera data leaking (EXIF, XMP, IPTC), thumbnails with the uncropped photo, motion-photo video after the
JPEG end, decompression bombs, polyglot files.

Tests: `PhotoSanitizerTest` in two parts.
- JVM/Robolectric (`PhotoSanitizerLogicTest`): type sniffing for each magic and a PNG renamed `.jpg`; 20 MB + 1 refused
  before decoding; 50 MP + 1 refused from the bounds only; sample-size table; a path outside the cache refused.
- Emulator (`androidTest/PhotoSanitizerTest`): asset `gps_xmp_thumb_motion.jpg` (made once with exiftool: GPS
  12.9716,77.5946, XMP packet `MARKER-XMP`, embedded thumbnail, 200 KB of `MARKER-MOTION` after `FF D9`, orientation 6).
  Output: exactly 512 × 512; starts `FF D8 FF`, ends `FF D9`, no bytes after it; does not contain `Exif\0\0`, `GPS`,
  `http://ns.adobe.com/xap`, `MARKER-`; a red top-left corner of the source (rotated by orientation 6) is where expected.
  Also a 1 × 60,000 PNG (refused), a valid WebP and PNG (accepted).

PARITY: none (new).

## 8. P4-05 Creator matching, creator websites, adult filter, profile photo (:core:domain) — sonnet+opus-review

Files (`com.stashista.core.domain`):
- `CreatorMatcher` (object, pure): `fun suggestions(all: List<Creator>): List<CreatorMatch>`
- `BioLinks` (object, pure): `fun from(platform: String, html: String, pageUrl: String): List<String>`
- `AdultSiteFilter(list: Set<String>, keywords: Set<String>)` with `fun isAdult(url: String, title: String?): Boolean`;
  `companion fun bundled(): AdultSiteFilter` reads `core/domain/src/main/resources/adult_domains.txt` and `adult_words.txt`.
- `CreatorSites(http: GuardedHttp, throttle: HostThrottle, filter: AdultSiteFilter, pages: Scraper)` with
  `suspend fun classify(creatorId: String, bioLinks: List<String>): List<CreatorSite>`
- Changes in `CreatorResolver.refreshProfile` (store bio links, then sites, then matches) and in `DefaultCreatorService.addSite`
  (use `AdultSiteFilter` and redirect hops instead of its two regexes; remove the shortcut comment).

Rules:
- **Bio links**: from the fetched profile page only (already fetched by the refresh; no extra request): JSON-LD `sameAs`,
  Instagram `"external_url"`, YouTube `"links"`/`channelExternalLinkViewModel` URLs, `<a href>` in the description block.
  Link-in-bio pages (`linktr.ee`, `beacons.ai`, `lnk.bio`, `bio.link`, `campsite.bio`, `taplink.cc`, `solo.to`) are fetched once
  (through `GuardedHttp`, throttled) and their `<a href>` taken. Each kept URL passes `UrlSafety.parse`; at most 30; stored in
  `Creator.bioLinks` through `upsert`.
- **Matching** (only between different platforms, never a creator with itself):
  STRONG when `a.bioLinks` contains a URL whose `CanonicalKeys.keyOf` equals `keyOf(b.profileUrl)`, or the reverse.
  NAME when the handles are equal after lower case and removing `.`, `_`, `-`; or both display names, normalised the same
  way and ≥ 4 characters, are equal; or the handles are ≥ 6 characters and 1 edit apart (Levenshtein).
  Each pair goes to `creators.suggestMatch` (it ignores pairs already answered). Runs after a refresh pass, in the same
  background job, at most 2,000 creators (O(n²) on 2,000 = 4 M cheap comparisons; group by normalised handle first).
- **Sites**: for each bio link that is not social (`UrlUtils.socialAppFor == null`) and not a link-in-bio host:
  follow redirects by hand (GuardedHttp already does; read every hop from the fetch result: add `hops: List<String>` to
  `FetchResult.Ok` if missing), and drop it if **any** hop is adult or the fetch fails (unsure → hidden, SECURITY_PLAN 9.5).
  Kind POPULAR if the registrable domain is in `popular_sites.txt` (bundled, ~200); kind SHOP if the page shows a shop
  platform (`cdn.shopify.com`, `woocommerce`, JSON-LD `Product`/`Offer`; reuse the page reader's detection), else dropped.
  `putSites` replaces the automatic sites (user ones stay, as now).
- **Adult filter**: exact or sub-domain match against the list; whole-word match of the keyword list on host labels (split
  on `.` and `-`), path segments, and the page title. Short-link hosts (the 37 of `ShareLinks`) that cannot be resolved →
  adult (hidden). Never applied to links the user saves (SECURITY_PLAN 9.5).
- **Profile photo**: `fetchProfilePhoto` stays; add: refuse when `AdultSiteFilter.isAdult(profileUrl, null)`; the temp file
  name is random; the caller (P4-07) passes it to `PhotoSanitizer` and deletes it.

Tests: `CreatorMatchTest` (strong both ways; `asha.k` vs `asha_k` NAME; `ashak1` vs `ashak2` NAME; `ab` vs `ac` none;
same platform none; an answered "No" is not suggested again (fake repo)), `CreatorSitesTest` (MockWebServer: shop page
kept as SHOP; unknown blog dropped; redirect through an adult host dropped; unreachable dropped; user-added site kept),
`AdultSiteFilterTest` (list exact and sub-domain; `sexy-socks.example` vs whole word; `onlyfans.com`; bit.ly to adult;
bit.ly unreachable → hidden; title keyword), `BioLinksTest` (saved sample pages, 30 cap, `javascript:` dropped).

PARITY: I04 (refresh limits: the extra link-in-bio fetch counts in the same throttle and per-pass budget), I05 (unknown
never replaces known), I09/I10 (unchanged), G02 (honest browser name).

## 9. P4-06 Avatar, link sharing and "Add to profile" (:core:ui) — sonnet; parts by product-designer

Files (`com.stashista.core.ui`):
- `avatar/AvatarRecipe.kt`: `data class AvatarRecipe(val face: Int = 0, val skin: Int = 2, val hair: Int = 0, val hairColor: Int = 0,
  val accessory: Int = 0, val background: Int = 0)`; `fun AvatarRecipe.toJson(): String`;
  `fun avatarRecipeOf(json: String?): AvatarRecipe?` (org.json, any error or unknown version → null; out-of-range index →
  that part's default). Format: `{"v":1,"face":0,"skin":2,"hair":0,"hairColor":0,"acc":0,"bg":0}`. Stored in
  `AppSettings.avatar`.
- `avatar/AvatarParts.kt`: `ImageVector`s drawn for this app: 4 face shapes, 6 skin tones, 8 hair styles, 8 hair colours,
  6 accessories (none, glasses, round glasses, earrings, cap, headband), 8 backgrounds from the palette.
- `avatar/Avatar.kt`: `@Composable fun UserAvatar(photoFile: String?, recipe: AvatarRecipe?, name: String, size: Dp, modifier: Modifier = Modifier)`:
  photo (local file through Coil, `photosDir` only) → recipe → first letter. Content description = name.
- `avatar/AvatarBuilder.kt`: `@Composable fun AvatarBuilder(initial: AvatarRecipe, onDone: (AvatarRecipe) -> Unit, onCancel: () -> Unit)`;
  a live preview and one row of choices per part; works offline.
- `share/ShareLinkSheet.kt`: `@Composable fun ShareLinkSheet(link: LinkItem, onDismiss: () -> Unit)`. Reads
  `LocalAppServices` (`linkCodec`, `sender`). Shows: a privacy note when `LinkPrivacyScanner.scan` flags the link
  ("This link may contain a private code. Share anyway?" — the two Stashista buttons stay disabled until the user ticks it);
  **WhatsApp** (if `sender.hasWhatsApp`), **More apps** (both send `"<title>\n" + ShareConfig.LINK_PREFIX + payload`), and
  **Share plain link** (`opener.sharePlain`). `encode` null → only the plain option plus the "too long" line.
- `share/AddToProfileSheet.kt`: `@Composable fun AddToProfileSheet(linkIds: Set<Long>, onCreateProfile: () -> Unit, onDismiss: () -> Unit)`;
  lists `profiles.observeMine()`; tap → `addLinks`; "Create profile" while fewer than 3. Message "Added to <name>".
- `ImportErrorText.kt`: `fun ImportError.text(): String` with the messages of SECURITY_PLAN 2.2 and 3.3 (link and file
  versions: `fun ImportError.text(forFile: Boolean)`). `free-llm` may draft the strings.
- `LinkActions.kt`: add `LinkAction.ADD_TO_PROFILE` (shown when `EDIT_LINKS` in abilities, after SHARE); `LinkActionsSheet`
  handles SHARE and ADD_TO_PROFILE itself (like DELETE and EDIT_TITLE today) and gains `onCreateProfile: () -> Unit = {}`.
  `selectionActionsFor` adds ADD_TO_PROFILE for `EDIT_LINKS`. `SelectionTopBar` handles SHARE (question 7: one plain
  message of at most 50 "title\nurl" pairs through `sender.sendText`) and ADD_TO_PROFILE itself.

Tests: `AvatarTest` (JSON round trip; bad JSON → null; out-of-range → default; screenshots of 6 recipes in Regular, light
and dark), `ShareLinkSheetTest` (WhatsApp button hidden without WhatsApp; flagged link needs the tick; too long → plain only;
the text sent is exactly title, newline, prefix and payload; fake codec), `LinkActionsSheetTest` (ADD_TO_PROFILE present for
the library, absent for a saved profile and a preview; order still E01), `AddToProfileSheetTest`.

PARITY: E01 (menu order; Share stays in place), E15 (plain share), the PARITY note under F21 (multi-share).

### P4-06b Un-hide Share in selection bars — free-llm, checked by Claude

In `feature/home/HomeScreen.kt:129`, `feature/products/ProductsScreen.kt:149`, `feature/folders/CreatorPageScreen.kt:139`,
`feature/cart/LinkMenus.kt:108`: drop `.filter { it != LinkAction.SHARE }`. Remove the now unreachable `LinkAction.SHARE`
branches in the five view models (`HomeViewModel:149`, `ProductsViewModel:200`, `WebsitesViewModel:162`, `LinkOps:20`,
`LinkOpsViewModel:73`). One commit per module is not needed: this is a mechanical follow-up of P4-06 (noted exception to
"one module per task"). Proof: all feature tests green; remove the PARITY note under F21.

## 10. P4-07 Username and photo at first start (:feature:onboarding) — sonnet

Files: `OnboardingGraph.kt` (`@Serializable data object OnboardingRoute`, `fun NavGraphBuilder.onboardingGraph(services: AppServices, nav: AppNavigator, onDone: () -> Unit)`),
`OnboardingScreen.kt`, `OnboardingViewModel.kt`.

```kotlin
data class OnboardingState(val name: String = "", val nameError: Boolean = false, val photoFile: String? = null,
    val avatar: AvatarRecipe? = null, val working: Boolean = false, val message: Failure? = null)
```
- Name field: `Usernames.isValid`, error text "3–20 letters, numbers, . or _". **Continue** saves `username` (and
  `photoFile` or `avatar`) with one `settings.update`. **Later** only if question 6 allows it.
- Photo: **Choose photo** (`ActivityResultContracts.PickVisualMedia(ImageOnly)`, no permission) → `photos.clean(uri)`;
  **From a profile link** (paste) → `creatorService.fetchProfilePhoto(url)` → `photos.clean(path)` → delete the temp file;
  failures say plainly "Could not get a photo from that link. Choose one from your gallery or build an avatar."
  **Build avatar** → `AvatarBuilder`. A replaced photo file is deleted after the new one is saved.
- Shown by `:app` when `settings.username == null` and onboarding was not finished (P4-11 decides the start route).
- All work in the view model on IO; the screen never touches files.

Tests: `UsernameTest` (`ab` no, `abc` yes, 20 yes, 21 no, `a b` no, `asha.k_1` yes, Devanagari no, emoji no),
`OnboardingScreenTest` (Continue disabled until valid; photo failure message; avatar chosen is saved; no photo needed).

Note: changing the username later belongs to Settings → Profile (P5-06); it reuses `Usernames`.

## 11. P4-08 Profiles, share screen, previews (:feature:profiles) — sonnet+opus-review

Routes (`com.stashista.feature.profiles`), all `@Serializable`:
```kotlin
data class ProfilesRoute(val saved: Boolean = false)
data class EditProfileRoute(val id: Long? = null)                // null = create
data class SourceFoldersRoute(val ref: String, val path: String? = null)   // ref = FolderSourceRefs.encode
data class ShareRoute(val ref: String)
data class ImportLinkRoute(val payload: String)
data class ImportFileRoute(val source: String)                   // content:// from :app
fun NavGraphBuilder.profilesGraph(services: AppServices, nav: AppNavigator)
```
Screens and view models:
- **Profiles** (`ProfilesState`): My profiles (photo, name, count; Create while `canCreate`), Saved profiles (title,
  "From <owner>", date). Long-press: Share, Edit, Delete (asks). Tap → `nav.openFolders(ref)`.
- **Edit profile**: name (60), about (300), photo (Photo Picker → `photos.clean`; profiles use a photo or a letter, no avatar); save →
  `profiles.create/update`; `PROFILE_LIMIT` message.
- **Source folders**: `FolderBrowser` + `FolderPage` of `:core:ui` for the source; header per DESIGN.md ("By sana.k, 26 links",
  received: "From sana.k, saved 12 Dec 2026" and a "Read only" label). Info null → `nav.back()`. Pictures: if
  `PICTURES_AT_ONCE` is missing, link images are hidden until **Load pictures** is tapped (state per screen, not saved).
  COPY_TO_LIBRARY → folder picker that shows the target first (FIX-19: "Folders deeper than 5 levels are joined at level 5")
  → `pipeline.copyIntoLibrary(source, ids, folder)` → "Added n, n already saved" and an **Add to a profile** follow-up.
- **Share** (`ShareState(plan: Load<SharePlan>, ticked: Set<String>, included: Set<Long>, withPhoto: Boolean = false, working: Boolean)`):
  counts of links and folders, folder tree with ticks (all ticked at start), warned links listed and unticked with their
  warning, the profile description shown ("Also sent: …"), **Include photo** switch (off), buttons **WhatsApp** and
  **More apps** → `sharing.createFile` → `sender.sendFile`. No username yet: a small dialog asks for it and saves it
  (same `Usernames` rule) before the file is made.
- **Import link** (`ImportState`): `linkCodec.decode(payload)`; shows title, **real host** in large text
  (`UrlSafety.parse(url).displayHost`, never the site name instead), "Someone shared this link. Stashista has not checked it.",
  folder; `folderMissing` = first segment path not in `folders.paths()` → **Create "<folder>"** or **Choose one of my
  folders**. **Save** → `pipeline.submit(SaveRequest(url, RECEIVED_LINK, title, folder))`. Nothing is fetched before Save.
- **Import file**: `imports.open(source)` once; token kept in `SavedStateHandle`; after process death `imports.find(token)`
  null → "Open the file again." `FileReady` shows owner, name, about, counts, skipped line ("3 links were skipped because
  they are not web links"), preview through `SourceFoldersRoute("preview:<token>")`. **Save as "<title>"** →
  `profiles.saveSnapshot(staged)`; photo: `photoJpeg` → write to a temp file → `photos.clean` → `profiles.setSavedPhoto` →
  delete temp; then `staged.discard()`. **Copy some links** → preview in copy mode. **Discard** → `discard()`.

Tests: `ProfilesScreenTest` (create up to 3, the 4th hidden; delete asks; saved list), `ImportPreviewTest` (each
`ImportError` message; host shown, not site name; folder missing offers both choices; Save submits once with
`RECEIVED_LINK`; file Save creates a snapshot and discards staging), `PreviewLoadsNothingTest` (a fake image loader and a
fake `ShareSender`/pipeline: opening a link preview, a file preview and a saved profile makes **zero** image requests and
zero pipeline calls until Load pictures / Save), `ShareScreenTest` (unticked folder and warned link are not in the
planner call; photo off by default; no username asks first), `SourceFoldersTest` (my profile shows Remove from profile;
saved shows Copy to library and no edit actions; deleted source leaves).

PARITY: D07, D19, D25 (folder browser behaviour reused), E01 (menu by abilities).

## 12. P4-09 Folders menu and creator page (:feature:folders) — sonnet

- `FoldersScreen` three-dot menu, in this order (prompt section 7): **Share all links** → `nav.openShare(Library)`;
  **Create profile** (only while `profiles.observeMine()` has < 3) → `nav.editProfile(null)`; **My profiles** (only when ≥ 1)
  → `nav.openProfiles(false)`; **Saved profiles** → `nav.openProfiles(true)`; then the existing entries.
  `FolderTreeState` gets `val profileCount: Int = 0` (state change in the feature, not the model).
- Creator page (`CreatorState` already has `samePerson`, `sites`, `question`):
  - "Same creator?" card when `question` involves this creator: both profiles side by side (photo, handle, platform,
    followers), **Yes** → `answerMatch(a, b, true)` + `join`; **No** → `answerMatch(a, b, false)`. STRONG says "Their profile
    links to this one".
  - "Also on" row: joined creators (`personId` equal) → `nav.openCreator`; **Separate** (asks) → `separate(id)`;
    **Join with…** → picker of creators on other platforms (search) → `join`.
  - "Websites": `observeSites`; tap → `opener.open`; user-added ones can be removed (`deleteSite`); **Add website** dialog →
    `creatorService.addSite` with messages for `INVALID_LINK`, `SITE_BLOCKED` ("Stashista does not show this site."), `OFFLINE`.
- All three menu items and the creator actions go through `AppNavigator`/services only (no other feature).

Tests: `FoldersMenuTest` (0, 1, 3 profiles → which entries show; each calls the navigator), `CreatorPageTest` (question card
Yes joins, No hides for good; separate asks; add website messages; joined creators open their page). The adult filter
lives in the service (P4-05); the screen shows what the repository gives.

PARITY: I09 (creator page), I10 (refresh on open, no AI), I06/I07 (lists unchanged).

## 13. P4-10 Web page (user's site repository) — opus, after answer 1

Code is not designed here. What the user must provide:
1. A GitHub repository named exactly `<username>.github.io` (public, the main Pages site, not a project page), with Pages
   on from the `main` branch root. Two-factor login on the account (SECURITY_PLAN T12).
2. **No custom domain**, now or later (it redirects and breaks `assetlinks.json` and every link already sent).
3. Permission for the agent to push a branch there, or the user copies the files in.

What goes there (SECURITY_PLAN 2.3, 2.4): `l.html`, `l.js`, `l.css`, `.nojekyll`, `.well-known/assetlinks.json` with
`757e7b5ef80c8e44b730774004cbcbdaa19d8943b426fc32df3b2a11a2dcaace` written as colon-separated upper-case pairs, package
`com.stashista.app`, never the debug certificate. `payload-golden.json` copied from `:core:share` tests;
`LinkPayloadGoldenTest` and `WebPageSafetyTest` run in a headless browser (Node + Playwright, dev-only, needs the user's OK
to install). Checks after publishing: `curl -sI https://<site>/.well-known/assetlinks.json` gives `200`,
`application/json`, no redirect; whether `https://<site>/l` serves `l.html` (SECURITY_PLAN 15) — if not, the app link
path stays `/l` and the page also exists as `l/index.html`.

## 14. P4-11 Intents, FileProvider, flood limit, wiring (:app) — opus

### 14.1 Parser (`IncomingIntentParser.kt`, extended)

```kotlin
sealed interface Incoming {
    data class SaveUrl(val url: String, val title: String?, val source: SaveSource) : Incoming
    data class PreviewLink(val payload: String) : Incoming        // checked only for shape here; decoded by the screen
    data class PreviewFile(val source: String) : Incoming          // content:// string
    data object NoLink : Incoming
    data object Ignore : Incoming
}
```
Order of checks (first match wins; FIX-22: our own link is checked before the general web filter):
| Intent | Result |
|---|---|
| launched from history | Ignore |
| `VIEW`, `https`, host `SITE_HOST`, path `/l` | fragment matches `^1[A-Za-z0-9_-]{1,1498}z$` → PreviewLink, else NoLink |
| `VIEW`, scheme `stashista`, host `l` | single path segment matching the same regex → PreviewLink, else Ignore |
| `VIEW`, `http`/`https` | as today (SaveUrl OPEN_WITH) |
| `VIEW`, scheme `content` | `contentOk(uri)` → PreviewFile, else Ignore |
| `VIEW`, scheme `file` or anything else | Ignore |
| `SEND`, `text/plain` | if the extracted URL is `ShareConfig.isOwnLink` → PreviewLink(payloadOf); else as today |
| `SEND`, `application/octet-stream` or `application/x-stashista` | exactly one `EXTRA_STREAM` `Uri` (`getParcelableExtra(EXTRA_STREAM, Uri::class.java)` on 33+, else the old call) → `contentOk` → PreviewFile, else Ignore |
| other | Ignore |

`contentOk(uri)`: scheme `content`, authority not null, authority after `@` is not ours (`"${BuildConfig.APPLICATION_ID}.files"`
and any authority starting with our package name). `SEND_MULTIPLE` is not registered. `BadParcelableException`,
`ClassCastException`, `SecurityException` → Ignore (already caught as `RuntimeException`).

### 14.2 Manifest (one exported activity, SECURITY_PLAN 7)

Add to `MainActivity`: the app-link filter (`autoVerify="true"`, `https`, host from manifest placeholder `siteHost`,
`android:path="/l"`); the `stashista://l` filter (`BROWSABLE`); `VIEW` + `SEND` for `content` with the two MIME types.
Add `<provider androidx.core.content.FileProvider exported="false" grantUriPermissions="true"
authorities="${applicationId}.files">` with `res/xml/share_paths.xml` containing only `<cache-path name="out" path="share_out/"/>`.
`<queries>`: packages `com.whatsapp`, `com.whatsapp.w4b`. `siteHost` placeholder comes from `ShareConfig.SITE_HOST`
(read in `app/build.gradle.kts` from the same constant string in `gradle.properties`; `ManifestSecurityTest` asserts they match).

### 14.3 Flood limit (`FloodGate.kt`, pure, clock injected)

`class FloodGate(limit: Int = 20, windowMs: Long = 10_000, now: () -> Long)`, `fun admit(): Boolean`. Only `SaveUrl` from
outside counts (not previews, not the in-app Add dialog). When `admit()` is false the URL goes to a held list in
`AppContainer` and the screen shows once: "Another app sent many links. Save the other n?" **Save** submits all held in
order; **Don't save** clears them. While the question is open, further links are held too, never asked again.
(Question 5 may change "held in memory" to "queued".)

### 14.4 Undo for Open with (C12)

After `SaveResult.Queued` from `OPEN_WITH`, show a snackbar (in `StashistaApp`, through a small `SharedFlow` in
`AppContainer`) "Saving link" with **Undo** for 6 s → `pipeline.cancel(url, since)` (P4-11a). The Toast stays for SHARE.

### 14.5 Sending and wiring

- `AndroidShareSender(context) : ShareSender`: text → `ACTION_SEND text/plain`; file → `ACTION_SEND`,
  type `application/octet-stream`, `EXTRA_STREAM`, `ClipData.newRawUri`, `FLAG_GRANT_READ_URI_PERMISSION`; WHATSAPP →
  `setPackage(com.whatsapp)` or `w4b`; ANY_APP → `Intent.createChooser`. Only URIs of our own authority under `share_out/`
  are sent (checked again here).
- `AppContainer`: replace fakes with `SqliteProfileRepository`, `DataFolderSources(library, …, preview = { previewSource(inbox, it) })`,
  `DefaultLinkPayloadCodec`, `DefaultStashistaFileReader`, `DefaultImportInbox`, `DefaultSharePlanner`,
  `AndroidPhotoSanitizer`, `AndroidShareSender`. Directories: `filesDir/photos`, `cacheDir/import`, `cacheDir/share_out`.
- `StartupWork`: delete everything in `cache/import`; delete `cache/share_out/*` older than 24 h; delete stray
  `profile*.img` temp photos.
- `MainActivity.handle`: PreviewLink → `nav` to `ImportLinkRoute`; PreviewFile → `ImportFileRoute`; start route =
  `OnboardingRoute` while `username == null` (and question 6). `AppNavigator.openProfiles/editProfile/openShare` and
  `openFolders` for non-library refs go to `:feature:profiles` routes.

Tests: `IncomingIntentParserTest` (every row of 14.1; own link via SEND; `/login` on our host is a normal save; `file:`;
own authority and `user@` own authority; two streams; forged extras; recents), `FloodGateTest` (20 pass, 21st held, window
slides), `ManifestSecurityTest` (new filters; provider not exported; only `share_out/`; placeholder equals `SITE_HOST`),
`ShareSenderTest` (Robolectric: grant flag, ClipData, type, package), `StartupWorkTest` (cleanup). By hand: send and open a
file between two emulators; tap a link in WhatsApp on a phone (Phase 6).

PARITY: A01–A05 (still pass), A06, C11, C12.

### P4-11a `SavePipeline.cancel` (:core:domain) — sonnet

Implements 2.5 in `DefaultSavePipeline`: normalise like `submit`; in one go: `pending` row with that URL → `remove`;
else `links.findByKey(key)` with `createdAt >= since` → `links.delete`. Test `UndoTest` (waiting row removed; link saved by
this request deleted; an older link with the same key kept; unknown URL → false).

## 15. P4-13 AI creator and shop range, Organize question

### P4-13a (:core:data) — sonnet
`SqliteSitePriceRepository.tryReserveAiCheck` (2.4) in one immediate transaction using `site_checks.ai_checked_at`
(insert the row if missing). Test `SitePriceRepositoryTest.aiCheckReservation`: 10 domains pass, the 11th today fails,
tomorrow passes; same domain again within 30 days fails, after 30 days passes.

### P4-13b (:core:domain, no `:core:ai` change expected) — sonnet+opus-review
- `AiQueueWorker.ask`: stop forcing the flags off. `wantsShopRange = item.wantsShopRange && link.category == PRODUCT &&
  sitePrices.tryReserveAiCheck(domain, now, startOfLocalDay(now))` (reserve only for links in this batch, before sending);
  `wantsCreator = item.wantsCreator && link.category == SOCIAL && link.creatorId == null && CreatorResolver.supports(link.socialApp)`.
  Items queued before this change keep working (the queue stores the flags already).
- Reprocess (`fresh = true` path in `AnswerApplier.apply`) asks the same way; no other path may set the flags
  (Websites, Products, start-up: never; FIX-05).
- `AnswerApplier`: shop range → `sitePrices.put(SitePriceRange(domain, min, max, currency, RangeSource.AI, approximate = true, now))`
  only when there is no range for the domain from another source, or the existing one is AI too. Creator → only if the
  handle is in the page text (`AiAnswerCheck` already enforces it) and the link still has no creator: `creators.upsert(Creator(id =
  CreatorResolver.idOf(platform, handle), …profileUrlFor…))` then `links.mutate(id) { if (it.creatorId == null) it.copy(creatorId = …) else null }`.
  Never over a creator the resolver found. If the prompt text must change, the prompt version in `:core:ai` is raised in a
  separate one-line commit reviewed by opus.
- Tests: `AiCallCountTest` (still ≤ 2 calls for 20 new links with mixed products and reels, 0 on the second save),
  `AiQueueApplyTest` (range applied as AI and approximate; a Shopify range is not replaced; creator applied only when
  missing; user-edited title untouched), `NoAiOnOpenTest` (Websites open and start-up make no AI call; 11th shop of the day
  gets no `wantsShopRange`), `ShopRangeLimitTest` (30-day rule through the fake repository).

### P4-13c (:feature:folders) — sonnet
Organize question (J08, v1.2 `FolderDialogs.kt:668-698`): tapping Organize / Tidy up in the Folders tab or on a folder page
opens a dialog first. AI ready: "Organize with AI?" / "AI sorts only the new links in <all your links | the links in
“name”> that were never sorted before. It may add new topic folders as extra tags, but never removes a link from a folder
you chose and never deletes your folders." Else "Tidy up folders?" with the v1.2 rules text. Buttons Organize / Tidy up
and Cancel. No emoji in Regular. Tests in `FoldersScreenTest`: the dialog shows before any organizer call; Cancel calls
nothing; text follows `aiReady`; a folder page names its folder.

PARITY: G15, I02, J08, J19 (all owned by P4-13). Keep J09b and J13 green.

## 16. P4-12 Phase check — code-gatekeeper

As P1-12, plus: every PARITY row owned by a P4 task is `done` or has a named later owner; `checkModuleRules` (no feature
uses another feature; `:core:share` uses only `:core:model`); `git grep` for the fingerprint only in docs and the web repo;
`security-review` of the branch diff for `:core:share`, `:core:security`, `:app` intents; release APK 1.2.0 signed, update
test over 1.1.0 keeps links; send and open a profile file between two emulators; PROGRESS updated.

## 17. Risks named

| Risk | Where | Guard |
|---|---|---|
| Data loss | deleting a profile, saving a snapshot, Undo | profile delete never touches `links` (test); snapshot in one transaction; `cancel` never deletes a link older than the request |
| Lost updates | AI creator/range, adding links to profiles | `mutate` with a pure block; `INSERT OR IGNORE`; ranges only over AI ranges |
| Main-thread work | file read, photo decode, staging, planner | all `suspend` on IO; StrictMode in debug; screens get tokens, not data |
| Module coupling | share sheet needs codec and sender | both through `AppServices`; previews drawn by `:feature:profiles`, opened by `:app` |
| Untrusted input | payload, file, photo, intents, bio pages, AI answer | sections 5, 6, 7, 8, 14; fuzz and limit tests; opus builds or reviews each |
| Memory | 20,000-link file | streamed into a staging database, never a list |
| Privacy | pictures in previews, private links, photo metadata | no picture before a tap; warned links unticked; photos re-encoded |

## 18. Gaps and contradictions found in PLAN (fixed here or open)

1. PLAN has no surface to send a message or file with WhatsApp first, and features may not start intents → `ShareSender` (2.2).
2. `MyProfile`/`SavedProfile` lack `shareId`, kind, name and about, which re-share needs (prompt: "the original owner's
   name stays") → 2.3. `saveSnapshot` has no way to attach the cleaned photo → `setSavedPhoto`.
3. "Max 10 shops a day, once per 30 days" has no storage surface → `tryReserveAiCheck` (2.4). The "Open with" Undo (C12,
   SECURITY_PLAN 7) has none either → `SavePipeline.cancel` (2.5).
4. `LinkPrivacyScanner` is placed in `:core:share`, but the single-link share sheet in `:core:ui` needs it → moved to
   `:core:model` (P4-02a).
5. P4-13 spans three modules and P4-11 needs a domain change, against "one module per task" → split into P4-13a/b/c and P4-11a.
6. PLAN's "Together" line leaves out P4-03, P4-10, P4-11 and P4-13; section 1 above gives the full order.
7. PLAN P4-02 proof names one test; SECURITY_PLAN 11 names five (`DropOrder`, `InflateCap`, `Fuzz`, `Golden`, scanner).
   This file uses SECURITY_PLAN's names.
8. Payload folder names may be 60 characters and 10 levels; the library keeps 40-character names and 5 levels
   (`FolderNormalizer`). The import preview must show the folder as it will be stored (FIX-19).
9. The fake `saveSnapshot` title (`name ?: owner`) does not follow the prompt ("<username> <profilename>") → rule in 2.3.
10. `PhotoSanitizer` returns `Outcome`, but `Failure` has no value for "too large" or "not a supported photo" → add
    `TOO_LARGE` and `UNSUPPORTED` in P4-00.
11. PLAN area branch `tab/profiles` does not exist; Phase 4 uses `phase/4` and task branches.
12. Username editing "later" has no Phase 4 task; it is in P5-06 (Settings → Profile).
13. Picture loading for **saved** profiles is not specified (PLAN 4.6 only covers previews) → question 2.
14. SECURITY_PLAN 15 still lists unverified: how WhatsApp handles a 1,500-character link and the file type it reports,
    and whether GitHub serves `l.html` as `/l`. These are checked by hand in P4-11 and Phase 6, not assumed.
