# Progress

Read this first when resuming. Newest state only; Git history keeps the rest.

**Phase:** 1 done (merged into `develop`), 2 next. **Branch:** `core/foundation` and area branches; tasks on `task/P2-…`.

## Done
- Inputs checked: old source, tools, GitHub sign-in. `GROQ_TEST_KEY` is not set (needed in Phase 3).
- `PLAN.md` (67 tasks), `PARITY.md` (205 rows), `SECURITY_PLAN.md`, `design/DESIGN.md`, `design/mockups.html`
- Independent review: 2 blockers and 19 smaller findings, all resolved in the documents.
  After those edits the SQL schema was run again (works); the Kotlin contracts were not compiled again.

## Waiting for the user
- Nothing blocks Phase 1. Before P2-19 the user makes the release signing key (P2-00).

## Decisions (15 December 2026)
- Plan approved. Look B Shelf, palette Harbour, logo C1 Magpie. Q1 to Q4 in `PLAN.md` section 12: proposals accepted.

## Next
- P2-15 browser, history and two-step Fill built against fakes (79 tests: BrowserSettings 8, BrowserIntentRebuild 11, FieldMatcher 13, FillHostilePage 29, HistoryScreen 9, BrowserScreen 7). Not run on a device: the Fill scripts inside real pages, Safe Browsing, file upload, downloads and restore after the app is closed need a phone. No isolated JavaScript world yet (needs `androidx.webkit`). Wiring in P2-17.
- P2-07 slider done (12 tests). P2-06 folder source done (FolderStatsTest, FolderSourceContractTest). UI must hide Users/Channels nodes with creatorCount 0 (D19). P2-08 menus and dialogs done (dialogs only screenshotted as panels; picker tree always expanded). P2-01 web client done (30 tests; UA is reduced Chrome-on-Android; images may fall back to http; 50-megapixel limit still to do in image loading). P2-02 page reader done (77 domain tests; YouTube/TikTok oEmbed not tried against real sites). P2-10 Home done and merged into tab/home (not run on a device; Open folder and Browser do nothing until P2-17 wiring). P2-09 and P2-03 in progress.
- Phase 2, starting with P2-01 (`GuardedHttp`), P2-06 and P2-07. P2-00 (signing key) needs the user before P2-19.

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
