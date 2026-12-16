# Progress

Read this first when resuming. Newest state only; Git history keeps the rest.

**Phase:** 1 done; 2 in progress (P2-01 to P2-16 merged into `develop`; P2-17 wiring next). **Branch:** tasks on `task/P2-…`, merged into `develop`.

## Done
- Inputs checked: old source, tools, GitHub sign-in. `GROQ_TEST_KEY` is set as a user environment variable (16 Dec 2026).
- `PLAN.md` (67 tasks), `PARITY.md` (205 rows), `SECURITY_PLAN.md`, `design/DESIGN.md`, `design/mockups.html`
- Independent review: 2 blockers and 19 smaller findings, all resolved in the documents.
  After those edits the SQL schema was run again (works); the Kotlin contracts were not compiled again.

## Waiting for the user
- Nothing blocks Phase 1. Before P2-19 the user makes the release signing key (P2-00).

## Decisions (15 December 2026)
- Plan approved. Look B Shelf, palette Harbour, logo C1 Magpie. Q1 to Q4 in `PLAN.md` section 12: proposals accepted.

## Next
- P2-15 browser, history and two-step Fill built against fakes (80 tests: BrowserSettings 8, BrowserIntentRebuild 11, FieldMatcher 13, FillHostilePage 29, HistoryScreen 9, BrowserScreen 8). Not run on a device: the Fill scripts inside real pages, Safe Browsing, file upload, downloads and restore after the app is closed need a phone. No isolated JavaScript world yet (needs `androidx.webkit`).
- 16 Dec 2026: P2-01 to P2-16 are in `develop`; 1,038 tests pass (1 skipped by design). Next: P2-17 wiring, P2-18 speed, P2-19 phase check (needs the P2-00 signing key from the user).
- Model sizes and the free-model router: see the `stashista-master` skill ("Saving Claude usage").

## For P2-17 (wiring)
- Replace the `FakeAppServices` shortcuts in `AppContainer`. Home "Open folder" and "Browser" are `= Unit` in `StashistaApp.kt`.
- App manifest needs `<queries>` for https VIEW, or `LinkOpener` may hand a link back to Stashista (P2-04 review).
- `SavePipeline` must call `CreatorResolver.resolveForLink` on save (v1.2 did). `CreatorService.addSite` and `fetchProfilePhoto` are not built (PARITY I02, I09).
- Routes: `openFolders(Library, path)` to `FolderPageRoute`, `openFolders(Library, null)` to `FoldersRoute`, `openCreators` to `CreatorsRoute`, `openCreator` to `CreatorRoute`.
- Check on the emulator: Move / Add-to-folders dialogs (a text field inside a dialog never goes idle in Robolectric, so they are untested on the PC).
- Startup sweep of empty AUTO folders (v1.2 `StartupUpgrader`).
- Browser: `browserGraph` with `BrowserRoute(url, showHistory)` for `openBrowser`; `DefaultLinkOpener`'s in-app browser opens that route. Hide the browser from recents with the rest of the app lock work (P5).

- Settings: `nav.openSettings(PERSONAL_DETAILS)` only opens the tab; wire the route argument. Add a test for `FLAG_SECURE` on/off, and make sure a later screen that also sets it is not cleared by this page's `onDispose`.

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
- Services not built yet are in-memory fakes inside the app (marked `shortcut:` in `AppContainer`). P2-17 must replace them.
- Cold start on the emulator (debug, no baseline profile) is 3.5-7.7 s. Measured properly in P2-18.
- Pull requests are merged with a local merge commit, not GitHub's button, so commits keep the no-reply address.
