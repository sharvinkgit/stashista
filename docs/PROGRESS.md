# Progress

**22 Dec 2026:** new design "Theva" and new Phase 5 and 6: read [REDESIGN.md](REDESIGN.md). Planned, not built. It needs the user's answers in its section 1.

Read this first when resuming. Newest state only; Git history keeps the rest.

**Phase:** 1, 2 and 3 done (P3-07 phase check on branch `task/P3-07-phase-check`, waiting for merge). Next: Phase 4 (profiles and sharing), P4-01 onward in `PLAN.md`, after P3-07 is merged into `develop`. **Branch:** tasks on `task/P…`, merged into `develop`.

## Phase 3 done (16 Dec 2026)
**What works:** AI sorting with the user's own Groq key. Settings → AI has the master switch "AI mode" (`aiOn`, off by default; off means nothing is sent anywhere) with the privacy line under it (what is sent to Groq: page title, link address without anything after ? or #, a short part of the text, folder names). "Sort new links with AI" and the Reels switch only work while AI mode is on. It also has keys (add, show/hide, last 4 characters only, test, remove with a question), model list and the model per job. Send to AI, Organize / Tidy up and the price fallback (when the page gives no price) also use AI; at first the app container built the organizer and the price refresher without it, fixed in P3-07 and proved by `AiOrganizerWiredTest` for the organizer (the price fallback has no wired test). A saved link goes into a queue; the worker sends it in batches (up to 20 links per call, 20 new links need at most 2 calls, the same 20 again need 0) and applies the answer: title, description, price and at most 2 new tag folders, never over what the user edited or placed. Keys are kept encrypted on the phone. The key never appears in errors (`AiKeyNeverInErrorTest`).
**Decision of 16 Dec 2026:** AI may turn an untouched, unsorted link into a product (type and main folder change) when its answer says it is a product and the page is not a listing page. A link the user sorted or edited only gets folders added.
**Live test (`GroqLiveTest`, run again at P3-07 with the key from the user environment, passed, not skipped):** the free tier allows 100 requests a **day** (10 a minute) and 8,000 tokens a minute, per model and per Groq organisation (corrected 22 Dec 2026; this line first said 100 a minute). 5 links in one call: 5 answers, about 2,000 tokens. 20 links in one call: 20 answers, about 5,100 tokens (so one batch of 20 uses most of a minute's tokens). One price job: price and original price read correctly, about 460 tokens. Sorting used `qwen/qwen3.8-27b`, price `openai/gpt-oss-20b`.
**Tests:** 1,109 Android unit tests plus 169 JVM tests, 1 skipped, 0 failed. The one skipped test is `GroqLiveTest` when no key is set (it ran and passed in the separate run above). Command: `./gradlew :build-logic:check checkModuleRules lintDebug test assembleDebug assembleRelease checkUnsafeCalls`, all green (many test tasks were restored from the Gradle cache because their inputs had not changed since the last run; the separate GroqLiveTest run was forced). `git grep` for `gsk_` keys: nothing found.
**Database:** schema is still version 1. Phase 3 only added code that reads and writes the existing tables; `v1.db` is byte-identical to the Phase 2 file, `FrozenFixtureTest` and `MigrationTest` pass.
**Release APK:** `stashista-1.1.0.apk` (versionName 1.1.0, versionCode 3, minSdk 26), signed with the release key. Certificate SHA-256 `757e7b5ef80c8e44b730774004cbcbdaa19d8943b426fc32df3b2a11a2dcaace` (checked with `apksigner verify --print-certs`, matches). APK file SHA-256 `63e921babb6d8596d8640c628f0174c3ed6698702c5fc8d3236e3b38b7196472`. In `dist/` (git-ignored, never committed). Version 1.1.0 because Phase 3 adds a feature and PLAN names no other number.
**Update test (Android 16 emulator):** installed the real 1.0.0 APK from `dist/` (versionCode 2, same key) fresh, shared `https://example.org` and `https://example.com` into it (both saved, "Example Domain" twice on Home), then `adb install -r` of 1.1.0. Result: versionCode 3 installed, both links still on Home, Settings showed 2 links and 26 folders, app opens, Settings → AI opens (AI sorting off by default, API key form present). No `FATAL EXCEPTION` in logcat. After the P3-07 review fixes (AI wired into the organizer and price refresher, privacy line) the rebuilt 1.1.0 was installed over the same install with `adb install -r`: app opens, both links still there, no FATAL. No API key was typed into the emulator. The AI screen is a protected window, so screenshots of it are black by design; its text was read with `uiautomator`.
**Data safety:** this APK has no backup yet, so data lives only on this phone; uninstalling the app or clearing its data loses it. Backup comes in Phase 5.
**Known limits / open:**
- Emulator only, 2 links; not run on a real phone or on Android 8-15. The key test and sorting with a real key were not run inside the emulator (live numbers come from the unit-test run against Groq).
- J19 and the AI creator fields are not built: the AI answer does not yet give a shop range or a creator (`wantsShopRange` and `wantsCreator` are off in `AiQueueWorker`). Owner: new task P4-13 in `PLAN.md`, which also adds the Organize question dialog (J08) and the "~" mark (G15). Phase 2's own shop range (no AI) still works.
- Free-tier limits: 20 links in one call uses most of a minute's 8,000 tokens; a second batch right after may wait or fail with a rate-limit message.
- Other PARITY rows are still `todo` or `partly` for later phases (sharing, profiles, backup, themes, device checks). The P2 lists ("Not done", P2-18 not fixed, hardening follow-ups) still stand.

## Phase 2 done (16 Dec 2026)
**What works:** save from Share and Open with, background queue, duplicates, folders and creators, Home / Products / Websites / Folders / Settings tabs, cart and orders, in-app browser (two-step Fill built, not yet run inside real pages), history, personal details, wired to the real database and services. Speed numbers: see "P2-18 speed".
**Tests:** 1,076 unit tests pass, 0 skipped, 0 failed (`./gradlew :build-logic:check checkModuleRules lintDebug test assembleDebug assembleRelease checkUnsafeCalls`, all green). The old "regenerate v1.db" test was removed (it was the one skipped test).
**Release APK:** `stashista-1.0.0.apk` (versionName 1.0.0, versionCode 2, minSdk 26), signed with the release key. Certificate SHA-256 `757e7b5ef80c8e44b730774004cbcbdaa19d8943b426fc32df3b2a11a2dcaace` (checked with `apksigner verify --print-certs`, matches the expected one). APK file SHA-256 `cb4941fbf36e01f5d0e92d59ed29bce3609a97d39cb25f2f1dd0c87e65a1fa67`. It is in `dist/` (git-ignored, never committed). versionCode went from 1 to 2 so the update test could use the P2-00 build (versionCode 1) as the older one.
**`v1.db` is frozen:** database version is still 1; the stored file and `schema-v1.txt` match the current schema. `FrozenFixtureTest` pins the file's SHA-256 and checks its schema against the dump; `MigrationTest` opens it. Any schema change now needs version 2, a `migrate1to2`, and a new `v2.db`.
**Update test (Android 16 emulator):** installed the P2-00 release build (commit 7faf5ca, versionCode 1, same key) fresh, shared `https://example.org` and `https://example.com`, created the folder "UpdateTestFolder", then ran `adb install -r` with the new APK. Result: versionCode 2 installed, both links on Home, the folder in Folders, app opened, no crash in logcat (no FATAL / AndroidRuntime lines).
**Data safety:** this APK has no backup yet, so data lives only on this phone; uninstalling the app or clearing its data loses it. Backup comes in Phase 5.
**Known limits / follow-ups:** the lists above (the P2-17 "Not done" list, P2-18 not fixed, hardening follow-ups, known limits) all still stand. Also: update test covered 2 links and 1 folder only, on the emulator, not on a real phone or Android 8-15; the release build was not run with the baseline profile measured (P2-18 numbers are from the speed-test build); many PARITY rows are still `todo`/`partly` (AI, sharing, backup, themes and other later phases, plus checks that need a device).

## Done
- Inputs checked: old source, tools, GitHub sign-in. `GROQ_TEST_KEY` is set as a user environment variable (16 Dec 2026).
- `PLAN.md` (67 tasks), `PARITY.md` (205 rows), `SECURITY_PLAN.md`, `design/DESIGN.md`, `design/mockups.html`
- Independent review: 2 blockers and 19 smaller findings, all resolved in the documents.
  After those edits the SQL schema was run again (works); the Kotlin contracts were not compiled again.

## Decisions (15 December 2026)
- Plan approved. Look B Shelf, palette Harbour, logo C1 Magpie. Q1 to Q4 in `PLAN.md` section 12: proposals accepted.

## P2-17 wiring (done 16 Dec 2026)
- `AppContainer` builds the real database, repositories, `GuardedHttp`/`HostThrottle`, `Scraper`, `DefaultSavePipeline` + `PendingWorker` (WorkManager `save-queue` and `save-retry`), organizer, `Reclassifier`, `DefaultPriceService`, `CreatorResolver`, `DefaultCreatorService`, `DefaultLinkOpener`/`AndroidLinkLauncher`, `SecretStore`, library folder source. Coil loads pictures through `GuardedHttp`.
- Still fakes (their own tasks): profiles, saved-profile and import folder sources, AI keys/store/jobs, link codec, sharing, imports, backup, shred, photo sanitizer.
- `IncomingIntentParser` (SEND text/plain, VIEW http/https) in `onCreate` and `onNewIntent`; `StartupWork` (seed, empty-AUTO sweep, resume queue, creators at 8 s, shop ranges at 20 s). Manifest has `<queries>` for https VIEW.
- Routes wired: folders, folder page, creators, creator, browser (`browserOpener` for the in-app browser), personal details (`SettingsRoute(personal)`). `SecureFlag` in `:core:ui` counts holders per window.
- Emulator (Android 16, x86_64): shared `https://example.org` into the debug app; WorkManager saved it as "Example Domain" on Home. No crash, no StrictMode death.
- Not done: flood limit (20 links in 10 s asks once), Undo message for Open with, Stashista own-link and file filters (sharing module), Move / Add-to-folders dialogs on the emulator, saved-profile folder pages (`openFolders` with a profile ref does nothing), screens for `addSite` / `fetchProfilePhoto`.
- `GuardedHttp` now builds its OkHttp client on first use (TLS setup on the main thread killed the debug start-up).


## P2-18 speed (done 16 Dec 2026)
**These are Android 16 emulator numbers (x86_64, host GPU, 4 cores, 2 GB), not a phone. Use them to compare builds, not as proof of the 1.5 s target; P6-03 repeats this on a real phone.**

- **Build:** `:benchmark` (Macrobenchmark + baseline-profile generator, versions in the catalog). `:app` has two extra build types made by the plugin, `benchmarkRelease` (minified like release) and `nonMinifiedRelease` (for the profile). Only those two compile `app/src/benchmarkSeed` and its manifest, which hold `BenchmarkSeedReceiver`: an exported receiver that fills the library with 5,000 made-up links (40% products, 30% websites, 30% social; 54 folders; 60 creators; prices in rupees and dollars; no pictures). Start it with `adb shell am broadcast -n com.stashista.app/.BenchmarkSeedReceiver`. `debug` and `release` never have it (checked on the `assembleRelease` APK: no receiver in the manifest, no class in the code; a string search of every file in the APK finds "BenchmarkSeed" in `benchmarkRelease` and nowhere in `release` or `debug`).
- **Run:** `./gradlew :app:generateBaselineProfile` (writes `app/src/release/generated/baselineProfiles/baseline-prof.txt`), then `./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR`. CI runs no emulator and `./gradlew test` never reaches these.
- `checkModuleRules`: one rule added, `:benchmark` may use `:app` (a test module always points at its app). Table in `PLAN.md` section 2 and `ModuleRulesTest` updated.

**Cold start** (`timeToInitialDisplayMs`, 15 runs each; first picture, not "list drawn"). "Library profiles only" = before our profile; "Our profile" = after.

| Compilation | Before our profile: median / P90 | With our profile: median / P90 |
|---|---|---|
| None (JIT only) | 1243 / 1361 ms (1304 / 1476 in the second session) | not applicable |
| Library profiles (Compose etc.) | 1075 / 1090 ms | 1054 / 1106 ms |

The profile gives no gain we can measure here: 2% is inside the spread between runs. The library profiles already carry most of the benefit, and the first frame waits only for settings.

**Scrolling 5,000 links** (`FrameTimingMetric`, 8 runs of 2 fling-downs and 2 fling-ups). CPU frame time P50 / P90 / P99 in ms; the budget is 16.7 ms. "Before" and "after" are two sessions of the same build family; P90 moves a lot between sessions, so read differences under about 10 ms as noise.

| Screen | Before our profile | With our profile |
|---|---|---|
| Home grid | 8.1 / 24.0 / 35.4 | 7.9 / 23.0 / 25.1 |
| Products grid | 7.4 / 22.7 / 25.6 | 7.6 / 11.0 / 24.8 |
| Folders tree (all open) | 6.6 / 20.5 / 22.8 | 6.9 / 15.8 / 23.9 |
| One folder page (2,000 links) | 7.8 / 12.1 / 25.7 | 11.0 / 28.8 / 44.4 |

Frame overrun (ms over budget) P50 / P90 / P99 with the profile: Home -5.5 / 8.5 / 10.3; Products -5.9 / -1.3 / 10.0; Folders -5.9 / 2.5 / 9.2; Folder page -2.6 / 14.6 / 35.7. Frames are fine at the median; Home and the folder page miss the budget in the slow tail.
One earlier session with the software GPU (SwiftShader) gave a 30-36 ms median on every screen; that came from the emulator's GPU, so the runs above use the host GPU (`-gpu host`). A third session was also slow (30 ms median), cause not found (the emulator or a busy PC); it was discarded and rerun after restarting the emulator.

**Not fixed, for P6-03 on a real phone:** Home and the folder page have the worst slow tail (P90 over the budget). The grid itself is correct (stable keys, filtering off the main thread). Cheap candidates, none proved: `LinkTile` and `LinkImage` each call `SiteNames.nameOf` per tile, and `LinkImage` builds a new `ImageRequest` on every recomposition. The seed has no pictures, so Coil's real cost is not in these numbers. Needs a Perfetto trace on a phone first.
**Not measured:** time until the list is on screen (the app does not call `reportFullyDrawn`), warm start, memory, a real phone, pictures.

## T6-19 speed with a large library (22 Dec 2026)
**Android 16 emulator numbers again (`medium_phone`, x86_64, 4 cores, 2 GB, host GPU), not a phone.** The PC also ran a second builder's emulator and builds for most of the session (CPU often 100%, under 1 GB free), so only large differences mean anything.

- **Build:** `benchmarkRelease` (minified). The seed now gives every link one of 200 pictures (1080 x 1080 JPEG files on the phone itself, so nothing is fetched). Screens were driven with `adb` and read with `dumpsys gfxinfo`, not with Macrobenchmark, so these frame times cannot be compared with the P2-18 table (they include waiting for the emulated GPU).
- **Bringing in 5,000 links from a bookmarks file (empty library):** before, 2,493 of 5,000 after 522 s (not finished, and slowing as the queue grew); after, all 5,000 in 96 s. The test addresses do not exist, so every row stayed in the queue: the worst case.
- **Cause and fix:** the waiting queue was read whole up to three times per link (duplicate check, progress count, "is the row still there"). Now `PendingRepository.hasKey` and `get` (new, with defaults) answer it: `SqlitePendingRepository` keeps the keys it has read in memory, reads only newer rows (ids are never used twice, so rows from a restore are found too) and confirms every hit in the table. No schema change. The progress total uses `observeCount`.
- **Also fixed:** `pending.next` passed one `?` per finished row. SQLite before 3.32 (Android 11 and older) allows 999 by default, so a long queue would have stopped there. Not reproduced on an old device.

| Screen or step (5,000 links with pictures) | Old build | New build |
|---|---|---|
| Cold start, 0 links (median of 10) | 667 ms | 586 ms |
| Cold start, 5,000 links (median of 10) | 785 ms | 831 ms |
| Home scroll, frame P50 / P90 / P99 ms | 48 / 105 / 300 | 44 / 105 / 350 |
| Shopping scroll | 48 / 121 / 300 | 46 / 113 / 200 |
| Filter sheet, open and close 5 times | 53 / 150 / 400 | 32 / 77 / 250 |
| 12 tab changes | 34 / 89 / 150 | 34 / 61 / 250 |
| Typing 10 letters in search | 65 / 121 / 350 | 32 / 113 / 250 |
| App memory (PSS) after scrolling pictures | 101 to 146 MB | 134 to 136 MB |
| Preview of a 20,000-link collection file | about 13 s | about 10 s |

Screen code did not change: the differences in the table are the busy PC, not the app. Scrolling is well over 16.7 ms here at the median too; P2-18 found about 8 ms of processor time per frame, so check on a phone before changing any screen.

**Not measured:** a real phone, Android 8 to 11, pictures fetched from the network, an import whose pages really load, scrolling while an import runs (every saved page reloads the whole library for the screen that is open).

## Hardening follow-ups (security review of P2-15)
- Fill preview shows personal values: hide from recents/screenshots (`FLAG_SECURE`) as SECURITY_PLAN asks.
- `displayHost` shows `xn--` only for mixed-script hosts; decide whether single-script look-alikes must also show punycode.
- Add `androidx.webkit` and run Fill scripts in an isolated JavaScript world where supported.
- Websites (and maybe others): a snackbar driven by a one-shot message may be cancelled at once (found in Browser); check on the emulator.

## CI notes
- CI runs on Linux in UTC. Screens that format dates must be tested with a pinned time zone (cart screenshots failed once).
- Screens filter on `Dispatchers.Default`: tests must `waitUntil` the result, not read the screen right after an action.
## Known limits
- A folder page closes if an ancestor folder is renamed from another screen (renames from the page itself are followed).
- `:core:ui` `FolderPage` list keys use `p${id}` / `l${id}`; links with id 0 could collide (only previews today).
- No screen has been run on a real device yet; all UI tests are Robolectric.
## Phase 1 result (15 Dec 2026)
- Gatekeeper approved. 349 tests pass on a clean run (1 skipped by design). Debug APK given to the user.

## Phase 1 tasks done
- P1-01 project, 18 empty modules, module check, CI. Debug and unsigned release build pass.
- P1-02 contracts of PLAN section 4 in `:core:model`, with in-memory fakes (`FakeAppServicesTest`).
- P1-05 database: full schema, one writer, change messages after commit, stored `v1.db` and `MigrationTest`. Not yet run on Android 8.
- P1-09 Shelf design system: 6 palettes (contrast-tested), Figtree, icons, Magpie launcher icon, screenshot tests.
- P1-03 `UrlUtils`, `CanonicalKeys`, `FolderNormalizer`, `PriceText`, `StepScale`, `LinkMerge` ported to `:core:model` with 96 tests pinning v1.2.
- P1-08 `SecretStore` on Android Keystore: 12 emulator tests (Android 16), 20 PC tests. Not on a real phone or Android 8-13.
- P1-06 link, folder and queue repositories, 54 tests incl. lost-update and merge tests. Open: app must call `seedDefaults()`; changing type does not move the folder (P2 decides).
- P1-04 `UrlSafety`, `TextSafety`, `SafeLog`, `SiteNames`, `StepRange`, `PriceDisplay`, `LinkMatcher`, build check banning unsafe logging and JS bridges. Duplicate key now keeps non-standard ports.
- P1-07 creator, shop price, history, settings and personal detail repositories (personal details encrypted), 38 tests.
- P1-10 shared UI parts: states, tiles, product card, search, sort and list menus; 36 tests incl. 16 screenshots.
- P1-11 app shell: 5 tabs, splash, theme from settings, StrictMode; runs on the emulator without crashes.

## Known problems
- No fakes are left in `AppContainer`; `checkModuleRules` fails if test fixtures would ship.
- Cold start on the emulator (debug, no baseline profile) is 3.5-7.7 s. Measured in P2-18: about 1.05-1.3 s on the speed-test build on the emulator (see "P2-18 speed").
- Pull requests are merged with a local merge commit, not GitHub's button, so commits keep the no-reply address.

## P3-01 follow-ups (16 Dec 2026)
- `SqliteAiKeyRepository.observeAll` opens (decrypts) every key on each emission to find UNREADABLE keys. Fine for a few keys; P3-05 can cache the result or check once per screen. (P3-05)
- `restingUntil` is computed with the clock when the query runs, so it can show a rest that has ended until the next table change. Screens should compare with their own clock. (P3-05)
- `putCached` trims to the newest 10,000 on every write. Cheap now; move to an occasional trim if the cache gets busy. (P3-04)
- `enqueue` for a link already waiting keeps its attempts and place and only refreshes the text. The caller drops a link after 3 attempts with `finish`. (P3-04: done; `SqliteLinkRepository.enqueue` and `FakeAiStore` now follow the same rule.)

## P3-03 follow-ups (16 Dec 2026)
- `:core:model` `FolderNormalizer.cleanSegment` should strip `\p{Cf}` (zero-width, bidi) and C1 control characters for every folder source (typed, imported, AI). `AiAnswerCheck` refuses such AI paths itself, but other sources still accept them. (P6-01)

## P3-04 (16 Dec 2026)
- `AiQueueWorker` (:core:domain) drains the SORT queue in batches of 20; `PendingWorker` takes it as an optional third argument and runs it after the save queue, planning one retry from the earlier of the save and AI waits. The app does not pass it yet. (P3-06)
- Queue rule: one row per link and job; saving or queueing again keeps attempts and place. A `null` stop with no answer is an attempt, the third removes the row; stops only set `retryAfter` (rest: its end, daily limit: next local midnight, offline/provider: 10 min, no key/switched off: 6 h).
- Turning AI on or adding a key should call `scheduler.startWorker()` so rows waiting 6 h start at once. (P3-06)
- Not applied from queue answers yet: price, product flag, shop range and creator fields of `AiAnswer`. (P3-06) Until then the queue asks with `wantsShopRange` and `wantsCreator` false: they cost tokens and split the cache.
- `AiQueueWorker.drain` is serialised by a mutex; `AppContainer` must create one instance. A stop ends the run and the wait is that of the stop; a call that throws counts an attempt; a cut-short answer is resent once in the same run. `PendingWorker` only runs when the save queue pass gets the lock; AI-only rows are reached through the retry it plans.

## P3-06 (16 Dec 2026)
- Wired: `PinnedAiClient` (app): https to api.groq.com:443 only (application interceptor), no redirects, cookies or cache, 10/30/60 s timeouts; built on first use (TLS setup is slow on the main thread). `network_security_config.xml`: plain http allowed for page fetches only (GuardedHttp tries https first), never for api.groq.com; system certificate authorities only (NetworkSecurityConfigTest). `DefaultAiJobs` + `GroqProvider` replace the fake `AiJobs`; one `AiQueueWorker` goes into `PendingWorker`; the pipeline gets `aiReady`; whenever `AiJobs.ready` turns true the queue is woken (`AiStore.wake`: rows waiting for a later time become due) and `scheduler.startWorker()` runs. The AI client is built at start on a background thread.
- Queued answers now apply (`AnswerApplier.applyQueued`): decision of 16 Dec 2026 (product only for untouched links), title, description, price. Not done: shop range and creator fields of the answer (J19 stays todo; the queue still asks with them off).
- Live numbers (free key): models allam-2-7b, openai/gpt-oss-120b, openai/gpt-oss-20b, qwen/qwen3.8-27b (all present). Limits: 100 requests/day, 10 requests/min, 8,000 tokens/min, 200,000 tokens/day, per model and organisation (corrected 22 Dec 2026). SORT of 5 links: about 2,000 tokens; of 20 links: about 5,200 tokens, one request, all 20 answered; PRICE: about 460 tokens, price and original price read correctly. Recommended batch: 20 (unchanged); two 20-batches inside one minute exceed 8,000 tokens, which the existing rest-and-next-model rule absorbs. Run: `GROQ_TEST_KEY=... ./gradlew :app:testDebugUnitTest --tests '*GroqLiveTest*'` (skipped without the key).
