# Parity with Link Vault 1.2

One row per feature in section 4 of the [master prompt](MASTER_PROMPT.md) and per behaviour found in the old code.
A release is blocked until every row is `done`, or the user has agreed to drop it. New features (sections 5 to 10)
are tracked as tasks in [PLAN.md](PLAN.md).

**How to read it**

- *Source* is relative to `reference/LinkVault/app/src/main/java/com/linkvault/app/`. Folder names are left out because
  file names are unique. `:120-140` are line numbers. Never open `reference/LinkVault/signing/`.
- *Module*: `model`, `data`, `domain`, `ai`, `share`, `security`, `design`, `ui` are `:core:*`. `f:home` is `:feature:home`.
- *Test*: a class name is an automated test to write. `Manual:` is a check on a phone. Pin the old behaviour with the
  test **before** changing ported code.
- **[change]** = behaviour differs from v1.2 because the master prompt asks for it, or because of a fix in
  [PLAN.md section 8](PLAN.md#8-problems-found-in-v12-fix-while-porting) (`FIX-01` and so on).
- **[ask]** = the change drops something from v1.2 that the prompt does not mention. The user must agree first.
- *Status*: `todo`, `doing`, `done`, `dropped (user agreed)`.
- Old text says "vault", new text says "stash". Regular has no decorative emoji; Girly may keep the old playful text.

## A. Entry points and saving

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| A01 | Android Share (`SEND`, `text/plain`) saves the link. Label becomes "Save to Stashista" | AndroidManifest.xml:39-43, MainActivity.kt:46-78 | app | IncomingIntentParserTest | done (P2-17; parser tested, share seen working on the emulator) |
| A02 | "Open with" (`VIEW`, http and https, any host) saves the link | AndroidManifest.xml:46-52 | app | IncomingIntentParserTest | done (P2-17; parser tested) |
| A03 | A launch intent is used once: not again after rotation, process restart or opening from recents | MainActivity.kt:46-78 | app | IncomingIntentParserTest | partly: a launch from recents is ignored (tested); rotation and process restart are not tested |
| A04 | URL is read from the text, then the subject. Title comes from the subject unless it looks like the URL | MainActivity.kt:46-88 | app | IncomingIntentParserTest | done (P2-17) |
| A05 | Message "No link found in shared content" | MainActivity.kt:46-78 | app | IncomingIntentParserTest | partly: the parser reports no link (tested); the message text is not tested |
| A06 | `singleTask` main activity; browser activity is not exported | AndroidManifest.xml:28-60 | app | ManifestSecurityTest | done (ManifestSecurityTest) |
| A07 | Finds the link inside free text: first an http(s) URL, then a bare domain. File names such as `photo.jpg` are ignored. Quotes and trailing punctuation are cut, balanced brackets kept | UrlUtils.kt:16-40, 102-168 | model | UrlUtilsTest.extractUrlFromText_a07, fileNamesAreNotDomains_a07 | done |
| A08 | Adds `https://` when missing; rejects other schemes and blank text | UrlUtils.kt:122-150 | model | UrlUtilsTest.normalizeAddsSchemeAndLowercasesHost, normalizeRejectsUnusableInput | done |
| A09 | **[change FIX-13]** localhost and IP addresses can be saved, but are never fetched | UrlUtils.kt:170-178 | model, domain | UrlUtilsTest, GuardedHttpPrivateAddressTest (fetch part: literals in every form, DNS answers, IPv4 inside IPv6, NAT64, redirects, connected address; saving part: P2-03) | doing |
| A10 | Unwraps redirect wrappers, up to 3 deep: Google `/url`, l./lm.facebook, l.messenger, l.instagram, l.threads, YouTube `/redirect`, out.reddit, LinkedIn `/redir`, href.li | UrlUtils.kt:180-200 | model | UrlUtilsTest.redirectWrappersAreUnwrapped_a10, redirectUnwrapStopsAtThreeLevels | done |
| A11 | Removes tracking: `utm_*`, the fixed list, per-site ones (YouTube `si` `feature` `pp`; Spotify `si`; X `s` `t`; Amazon list and `/ref=`); drops `:~:` text fragments | UrlUtils.kt:81-92, 202-251 | model | UrlUtilsTest.trackingParametersAreRemoved_a11, amazonTrackingAndRefSegment, textFragmentsAreDropped | done |
| A12 | **[change FIX-01, FIX-02]** One pipeline for Share, Open with, Add dialog and browser. `submit` returns only after the queue row is stored, and never blocks the main thread | LinkProcessor.kt:94-133 | domain | SavePipelineTest.submitSurvivesKill | done (P2-03) |
| A13 | Results: added, already saved (with title, cut to 60 characters), already being processed, invalid. Each has a message | Models.kt:218-223, LinkActions.kt:111-130 | model, ui | SaveResultTextTest | todo |
| A14 | The user's title is kept (max 200 characters); ignored when it looks like a URL | LinkProcessor.kt:53, 704-707 | domain | SavePipelineTest | done (P2-03) |
| A15 | Queue survives restart. Same URL is one row; a new title updates it. Attempts are counted. **[change]** the last error is stored as a reason code, not as text (was max 500 characters) | SqlitePendingRepository.kt:33-84 | data | PendingRepositoryTest.theSameAddressKeepsOneRowAndTakesANewTitle, aFailedRowStaysWithItsErrorAndCountsAttempts | done |
| A16 | Queue runs oldest first, one loop at a time. Links added while running are picked up. A failed link is skipped for the rest of that run | LinkProcessor.kt:150-230 | domain | SavePipelineTest | done (P2-03) |
| A17 | **[change FIX-20]** Queue also continues when the app is closed or the network returns. v1.2 continued only at app start | LinkVaultApp.kt:46-52 | domain, app | PendingWorkerTest; Manual: aeroplane mode | partly: retry schedule tested (PendingWorkerTest); aeroplane-mode manual check not run |
| A18 | Progress "Processing 3/7…", pending count, Sync button, result message for 4.5 s | LinkActions.kt:1091-1219, Models.kt:139-152 | ui | ProcessingBannerTest | done |
| A19 | Sync taps within 800 ms are ignored | LinkProcessor.kt:52, 139-148 | domain | SavePipelineTest | done (P2-03) |
| A20 | Run messages: "No pending links", "Processed n links", "Processed n of m – k still pending (tap Sync to retry)", "Processing stopped: …", "Network error: …", "Invalid URL" | LinkProcessor.kt:205-224, 427 | domain, ui | SavePipelineTest | todo |
| A21 | Short links (37 known hosts) and Instagram/Facebook `/share/` links are resolved first, then keyed by the final URL. Login-wall addresses are never stored | LinkProcessor.kt:58-92, 625-647 | domain | ShareLinkResolveTest | done (P2-03) |
| A22 | A saved link deleted while it is being processed again is saved again (the user queued it) | LinkProcessor.kt:405-421 | domain | SavePipelineTest | done (P2-03) |
| A23 | Titles for pages without one: "Instagram reel", "Instagram post", "YouTube video", "<App> link", "Untitled link". Image links: the file name if it has 3 to 60 characters with a letter, else "Image from <domain>" | LinkProcessor.kt:669-702 | domain | FallbackTitleTest | todo |
| A24 | **[change, user agreed 15 Dec 2026]** Missing site icons came from Google's icon service, which learns every saved domain. Plan: the site's own icon, else a letter | LinkProcessor.kt:709-711, Scraper.kt:378 | domain | ScraperTest.aPageWithoutAnIconGetsNoOutsideIconService (scraper part; the letter fallback is UI) | doing |
| A25 | Add link dialog: link, optional title, Paste. "Enter a link", "That doesn't look like a valid link", "Clipboard is empty" | LinkActions.kt:973-1085 | ui | AddLinkDialogTest | done |
| A26 | **[change FIX-17]** v1.2 read the clipboard when the dialog opened ("Pasted from clipboard"). Now a Paste button appears when the clipboard holds text, and it is read only on tap | LinkActions.kt:983-995 | ui | AddLinkDialogTest | done |

## B. Duplicates

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| B01 | Check comes before any page load or AI call: memory set, then a database check before saving (key, URL, original URL) | DuplicateGuard.kt:349-366, LinkProcessor.kt:94-133, 440-443 | domain | DuplicateGuardTest | done (P2-03) |
| B02 | Host prefixes `www.` `m.` `mobile.` `mbasic.` `web.` are ignored | DuplicateGuard.kt:48-53, 84-97 | model | CanonicalKeyTest.genericKey_b07, facebook_b05 | done |
| B03 | Instagram: `/p/` `/reel/` `/reels/` `/tv/` with the same code are one item; stories; users (reserved names excluded). `/share/` is keyed by URL until resolved | DuplicateGuard.kt:106-121 | model | CanonicalKeyTest.instagram_b03 | done |
| B04 | YouTube: watch, youtu.be, shorts, live, embed share one video ID; channels; playlists | DuplicateGuard.kt:122-136 | model | CanonicalKeyTest.youtube_b04 | done |
| B05 | TikTok video, photo, user; X status, user (also fxtwitter, vxtwitter, fixupx); Facebook reel, videos, watch; Pinterest pin; Threads post; Reddit post, redd.it | DuplicateGuard.kt:137-180 | model | CanonicalKeyTest.tiktok_b05, xTwitter_b05, facebook_b05, pinterestThreadsReddit_b05 | done |
| B06 | Shop items: Amazon ASIN per host, Flipkart `pid` or `itm…`, Myntra number before `/buy` | DuplicateGuard.kt:181-201 | model | CanonicalKeyTest.shopItems_b06 | done |
| B07 | Everything else: host, path and sorted parameters, without `utm_*` and the ignored list. IDs keep upper and lower case. Different products or posts are never duplicates. **[change]** a non-default port is part of the key (v1.2 dropped it, so `localhost:8080/x` and `:9090/x` were one link) | DuplicateGuard.kt:55-61, 204-226 | model | CanonicalKeyTest.genericKey_b07, differentProductsOrPostsAreNeverDuplicates, nonDefaultPortIsPartOfTheKey | done |
| B08 | "Already in your stash: <title>", also when a short link resolves to a saved item | LinkProcessor.kt:101-115 | domain | SavePipelineTest | done (P2-03) |
| B09 | **[change FIX-11]** Deleting a link forgets its key at once, for **every** way of deleting (menu, orders, folder delete, shred) | DuplicateGuard.kt:388-393, LinkActions.kt:437-440, OrdersScreen.kt:163-165 | domain, data | LinkRepositoryTest.deleteAnnouncesTheKeysAfterTheCommitAndCleansUp_b09, FolderRepositoryTest.deleteWithLinksRemovesOnlyMainLinksAnnouncesTheirKeysAndAddsDefaultsBack_d14_b09, MergeDuplicatesTest.theOldestRowKeepsCartOrderPriceTagsLockedTitleProductTypeProfileAndQueue_b11 (data part; DuplicateGuardTest.deleteThenSaveAgain) | doing |
| B10 | Speed stays near the old benchmark: lookup 0.035 µs, key 4.2 µs, loading 10,000 keys about 30 ms | reference `docs/BENCHMARK_DUPLICATES.md` | domain | DuplicateGuardBenchmark | todo |
| B11 | Merging duplicates keeps the oldest row and any cart, order, price, tags, locked title and product type. **[new]** also profile links and AI queue rows | StartupUpgrader.kt:95-175 | model, data | MergeDuplicatesTest.theOldestRowKeepsCartOrderPriceTagsLockedTitleProductTypeProfileAndQueue_b11, anOrderSurvivesAndTheNewerRowMovesOntoTheOlderOne_b11, bothRowsInTheSameProfileOrQueueLeaveOneRow_b11, aRowThatMatchesByAddressAndAnotherByKeyAreMergedAllTogether_b11; LinkMergeTest | done |
| B12 | **[change]** The one-time startup upgrade (fill keys, merge) is not needed: the key column is UNIQUE from day one. The merge rule stays, for import and re-keying | StartupUpgrader.kt:46-120 | data | MergeDuplicatesTest.rekeyWithoutAClashJustChangesAddressAndKeyAndFreesTheOldKey, rekeyToTheSameAddressAndKeyChangesNothing | done |

## C. Sorting and classification

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| C01 | Product, Website and Social are strictly separate. Social beats everything and is never a product. Images are never products | Classifier.kt:137-151 | domain | ClassifierTest.socialBeatsEverythingAndIsNeverAProduct, imagesAreNeverProducts | done |
| C02 | Product when a price was found, the URL looks like a product page, or AI says so. Listing pages do not become products through a price or AI | Classifier.kt:152-244 | domain | ClassifierTest.productUrlsOfKnownShops, aPriceOrAiMakesAProductExceptOnListingPages | done |
| C03 | Social sites: Instagram, Facebook, YouTube, X, WhatsApp, Telegram, TikTok, Pinterest, LinkedIn, Reddit, Snapchat, Threads, Discord, with their hosts | UrlUtils.kt:44-79, 288-294, FolderNormalizer.kt:37-51 | model | UrlUtilsTest.socialAppFor_c03, everySocialAppIsAKnownFolderName | done |
| C04 | Image links are detected and marked; title "Image from <domain>" | UrlUtils.kt:319-350, Scraper.kt:381-392 | model, domain | UrlUtilsTest | todo |
| C05 | A stored product that is in the cart, ordered or priced stays a product when reprocessed | LinkMerge.kt:69-72 | model | LinkMergeTest.mustStayProduct_c05 | done |
| C06 | A type chosen by the user is locked; a social link can never become a product | SqliteLinkRepository.kt:347-373 | data | LinkRepositoryTest.saveKeepsALockedTypeButSocialLeavesIt_c06, aSocialLinkOrAPictureNeverBecomesAProduct_c06, changingTheTypeLocksItAndLeavesCartAndOrders_c06_e08 | done |
| C07 | Titles are cleaned (site name, shop phrases, captions, junk titles); max 8 words or 80 characters | Classifier.kt:106-130, 274-438, 459-478 | domain | TitleCleanerTest.siteNamesAreRemovedFromEitherEnd, junkAndBlankTitlesFallBackToTheDomain, shopPhrasesAreRemoved, socialCaptionsBecomeTheTitle, atMostEightWordsAndEightyCharacters | done |
| C08 | Descriptions: max 20 words (200 characters for Chinese, Japanese, Korean) | Classifier.kt:295-312 | domain | TitleCleanerTest.descriptionsAreCutAtTwentyWords, descriptionsWithoutSpacesAreCutAt200Characters | done |
| C09 | "Re-check classification" tool: 6 repair rules. "All links are correctly classified", "Fixed n links", "Re-check failed: …" | Reclassifier.kt:21-163, SettingsScreen.kt:343-363 | domain, f:settings | ReclassifierTest | domain done; settings screen later |
| C10 | **[change FIX-10]** v1.2 re-checked all links at every start. Now only from Settings | LinkVaultApp.kt:28-32 | app | StartupWorkTest | partly: start-up steps tested (StartupWorkTest); that the full re-check is gone is not tested on a device |
| C11 | **[new]** Flood limit: more than 20 links in 10 s asks once | – | app | IncomingIntentParserTest | todo (owner: P4-11) |
| C12 | **[new]** "Open with" save offers Undo (not in v1.2) | – | app | – | todo (owner: P4-11; a Toast for now) |

## D. Folders

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| D01 | Default folders: Social, Social/<app>, Social/Instagram/Reels, Social/<app>/Users (YouTube: Channels) for creator sites, Shopping, Shopping/Products, Websites. Added again when missing | FolderNormalizer.kt:57-69, VaultDatabase.kt:363-371 | data | FolderRepositoryTest.seedDefaultsCreatesTheWholeDefaultTreeOnce_d01, deleteWithLinksRemovesOnlyMainLinksAnnouncesTheirKeysAndAddsDefaultsBack_d14_b09 | done |
| D02 | Websites go to `Websites/<domain>` | Classifier.kt:246-272 | domain | ClassifierTest.defaultFolders | done |
| D03 | Name rules: max 5 levels, 40 characters per name, no `\ : * ? " < > \|` or control characters, title case, domains in lower case. Cleaning twice changes nothing | FolderNormalizer.kt:30-31, 135-185, 229-249 | model | FolderNormalizerTest.titleCaseAndCleaning_d03, depthAndLengthLimits_d03, normalizingTwiceChangesNothing_d03 | done |
| D04 | Aliases: insta, ig → Instagram; twitter, xcom → X; yt, fb, wa, tg, snap; web, sites → Websites; shop, shops → Shopping; socials → Social; reel → Reels; product → Products. A social app at the top moves under Social, Products under Shopping | FolderNormalizer.kt:92-172 | model | FolderNormalizerTest.socialAliasesMoveUnderSocial_d04, rootAliases_d04 | done |
| D05 | Generic names (Others, Other, Misc, Miscellaneous, General, Uncategorized, Unsorted, Untitled) count as automatic folders, so they vanish when empty | FolderNormalizer.kt:77-90 | model, data | FolderNormalizerTest.genericNames_d05 | done |
| D06 | Folder names compare without upper/lower case; the stored spelling wins | VaultDatabase.kt:304-361 | data | FolderRepositoryTest.ensureKeepsTheStoredSpellingAndOriginsOnlyGetStronger_d06_d08 | done |
| D07 | A link has one main folder plus any number of tag folders. Counts are distinct links, per folder and for everything below it | FolderDialogs.kt:715-749, SqliteLinkRepository.kt:119-134 | data | FolderStatsTest.aLinkCountsOncePerFolderEvenWhenTaggedInSubfolders_d07, usersFoldersCarryPlatformAndCreatorCount_d07 | done |
| D08 | Origins AUTO, USER, DEFAULT only get stronger. Renaming makes an AUTO folder USER | VaultDatabase.kt:320-355, SqliteFolderRepository.kt:186-243 | data | FolderRepositoryTest.ensureKeepsTheStoredSpellingAndOriginsOnlyGetStronger_d06_d08, renameTakesLinksTagsAndSubfoldersAlongAndMakesTheFolderUser_d08_d11 | done |
| D09 | Empty AUTO folders are removed at once, from the bottom up, in the same transaction as the change. USER and DEFAULT never | VaultDatabase.kt:547-600, SqliteFolderRepository.kt:58 | data | FolderRepositoryTest.emptyAutoFoldersGoBottomUpButUserAndDefaultFoldersStay_d09, aFolderStaysWhileAnyLinkOrTagIsInsideIt_d09; LinkRepositoryTest.movingSetsUserSortedMakesTheFolderUserAndDropsTheEqualTag_e04_e11 | done |
| D10 | Create. "Folder name cannot be empty", "Invalid parent folder", "Folders can be nested at most 5 levels deep", "Invalid folder name", "Folder already exists" | SqliteFolderRepository.kt:61-84 | data, ui | FolderRepositoryTest.createReportsEveryProblem_d10 (data part; texts: FolderDialogsTest) | done |
| D11 | Rename takes links, tags and subfolders along. An existing name merges the folders. "Folder not found", "A folder cannot be moved inside itself" | SqliteFolderRepository.kt:86-113, 186-243 | data | FolderRepositoryTest.renameTakesLinksTagsAndSubfoldersAlongAndMakesTheFolderUser_d08_d11, renameToAnExistingNameMergesTheFolders_d11, moveRefusesWhatCannotWork_d12 | done |
| D12 | **New.** Move a folder to another parent. Section 4 of the prompt lists it, but v1.2 could not do it | none | data, ui | FolderRepositoryTest.moveToAnotherParentAndToTheTopCarriesEverythingAlong_d12, moveRefusesWhatCannotWork_d12 (data part; menu: FolderBrowserTest) | done |
| D13 | Delete, keep links: they move to the parent, or for a top folder to the default folder of their type | SqliteFolderRepository.kt:115-166, 246-270 | data | FolderRepositoryTest.deleteKeepingLinksMovesThemAndTheirTagsToTheParent_d13, deletingATopFolderKeepingLinksSendsThemToWebsitesOrBackToADefaultRoot_d13 | done |
| D14 | Delete with links: only links whose **main** folder is inside. Links only tagged there lose the tag. Default folders are added back | SqliteFolderRepository.kt:115-166, SqliteLinkRepository.kt:295-313 | data | FolderRepositoryTest.deleteWithLinksRemovesOnlyMainLinksAnnouncesTheirKeysAndAddsDefaultsBack_d14_b09 | done |
| D15 | Delete dialog shows subfolder and link counts and two choices; "keep links" is preselected. **[change FIX-21]** counts are distinct, and tag-only links are named separately | FolderDialogs.kt:101-114, 341-464 | ui | FolderDialogsTest.deleteShowsDistinctCountsAndTagOnlyLinksApart_d15_fix21; data: FolderStatsTest.deleteImpactCountsEachLinkOnceAndTagOnlyLinksSeparately_fix21 | done |
| D16 | Name dialog: "Enter a folder name", "A name can't contain “/”. Create a subfolder instead.", "Use at most 40 characters"; text preselected; shows the parent | FolderDialogs.kt:247-334 | ui | FolderDialogsTest.nameRules_d16 | done |
| D17 | "Created …", "Renamed to …", "Deleted …", "Could not create/rename/delete folder". An open dialog survives rotation | FolderDialogs.kt:79-98, 121-243 | ui | FolderDialogsTest | todo |
| D18 | Folders tab: Social, Shopping, Websites first, then A to Z. Expand and collapse each; "Expand all", "Collapse all" | FoldersScreen.kt:104-130, 258-276 | ui | FolderBrowserTest.mainRootsComeFirstAndTheSummaryCountsFoldersAndLinks_d18, eachFolderExpandsAndCollapses_d18, expandAllAndCollapseAll_d18; FolderVisibilityTest.mainRootsComeFirstThenAToZ_d18, expandedFoldersShowTheirChildrenIndented_d18 | done |
| D19 | Empty folders are hidden except the three main roots, USER folders ("Empty · your folder"), Users folders with creators, and parents of visible folders. "Show empty folders" option | FoldersScreen.kt:137-161, 277-290 | ui | FolderVisibilityTest.emptyFoldersAreHiddenExceptTheRootsAndUserFolders_d19, usersAndChannelsNeedCreators_d19, parentsOfVisibleFoldersStayEvenWhenEmpty_d19, showEmptyFoldersShowsEverything_d19; FolderBrowserTest.emptyFoldersAreHiddenUntilTheSwitchIsOn_d19 | done |
| D20 | A collapsed top folder previews its 4 fullest subfolders with counts | FoldersScreen.kt:555-576 | ui | FolderVisibilityTest.aCollapsedTopFolderPreviewsItsFourFullestSubfolders_d20; FolderBrowserTest.aCollapsedTopFolderPreviewsItsFullestSubfolders_d20 | done |
| D21 | Folder search by name or path; names that start with the text come first; results show the path | FoldersScreen.kt:208-220, 321-388 | ui | FolderVisibilityTest.searchMatchesNameOrPathAndPutsNamesThatStartWithTheTextFirst_d21; FolderBrowserTest.searchListsMatchesWithTheirPath_d21, searchWithNoMatchOffersToCreateTheFolder_d21 | done |
| D22 | Folder menu and long-press: New subfolder, Rename, Delete (now also Move). Summary "n folders · n links" | FoldersScreen.kt:345-354, 686-728 | ui | FolderBrowserTest.tapOpensAndTheMenuOffersNewRenameMoveDelete_d22, longPressOpensTheSameMenu_d22, aReadOnlySourceHasNoFolderMenu | done |
| D23 | Expanded folders follow a rename or delete | FoldersScreen.kt:417-438 | ui | FolderVisibilityTest.openFoldersFollowARenameOrDelete_d23; FolderBrowserTest.openFoldersFollowARename_d23 | done |
| D24 | Folder page shows the whole subtree: products as cards (2 per row) under "Products · n", other links as tiles (3 per row) under "Links · n" | FolderDetailScreen.kt:110-181, 417-466 | ui | FolderPageTest.showsTheWholeSubtreeProductsAsCardsAndTheRestAsTiles_d24, anotherFolderOnlyShowsItsOwnLinks_d24 | done |
| D25 | Folder page sort: Newest, Oldest, Title | FolderDetailScreen.kt:98-108 | ui | FolderPageTest.sortsAreNewestOldestAndTitle_d25 (folder page part; shared LinkSortTest for the other lists) | done |
| D26 | Subfolder filter: "All" plus direct subfolders that have links, fullest first; "n of m links"; "Open “<name>”"; falls back to All when the subfolder disappears | SubfolderMenu.kt:54-190, FolderDetailScreen.kt:150-165, 334-360 | ui | FolderPageTest.subfolderFilterNarrowsAndOpensTheSubfolder_d26, aSubfolderThatGoesFallsBackToAll_d26; FolderVisibilityTest.subfolderOptionsCountDistinctLinksFullestFirst_d26 | done |
| D27 | Filter motion about 0.5 s: leave 168 ms, slide 347 ms, enter 257 ms, scale 0.82 to 1. Off with reduced motion | SubfolderMenu.kt:40-44, 194-258 | ui | StagedListTest.filterChangesTheListWithMotion_d27, reducedMotionStillFiltersWithoutTheSlide_d27, motionTimesComeFromTheDesignTable_d27. **[change]** uses the DESIGN.md table (150 ms out, 350 ms in, 12 dp slide), not the v1.2 scale; Manual: feel on a device | done |
| D28 | Breadcrumb; each part opens that folder; scrolls to the end | FolderDetailScreen.kt:626-663 | ui | FolderPageTest.breadcrumbPartsOpenThatFolder_d28 | done |
| D29 | Folder page menu: Organize / Tidy up, Send folder to AI, New subfolder, Rename, Delete (leaves the page) | FolderDetailScreen.kt:240-300, 515-526 | ui, f:folders | FolderPageTest.theMoreMenuFollowsAbilities_d29, leavesWhenTheFolderIsDeleted_d29; FoldersScreenTest.renamingTheOpenFolderStaysOnThePageUnderTheNewName_d29, deletingTheOpenFolderLeavesOnce_d29, sendToAiWithAiOffSaysHowToTurnItOn_j09 | done |
| D30 | Folder icon by name: known names, then 22 keyword groups, else a folder. Girly shows emoji, Regular line icons | FolderDialogs.kt:470-529 | ui | FolderIconTest | todo |
| D31 | A social folder shows a "Users" card with up to 3 overlapping photos and the creator count | FolderDetailScreen.kt:133-144, 362-372, 571-617 | ui | FolderPageTest.aSocialFolderShowsTheUsersCard_d31; CreatorsViewModelTest.theFirstThreeCreatorPhotosGoToTheUsersCard_d31 | done |

## E. Links, long-press menu and editing

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| E01 | Long-press menu with haptic: Open, Open in external browser, Share, Send to AI, Move to folder, Add to other folders, Remove from <tag>, Move to Products, Move to Websites, Edit title, Reprocess, Refresh price, Add to / remove from cart, Mark as ordered / remove from orders, Delete | LinkActions.kt:108-450 | ui | LinkActionsSheetTest | done |
| E02 | "Move to Products" is off for social links and images | LinkActions.kt:135-450 | ui | LinkActionsSheetTest | done |
| E03 | Delete asks "Delete link?" first | LinkActions.kt:425-448 | ui | LinkActionsSheetTest | done |
| E04 | Moving sets `userSorted`, makes the folder USER, and drops a tag equal to the new main folder | SqliteLinkRepository.kt:315-332 | data | LinkRepositoryTest.movingSetsUserSortedMakesTheFolderUserAndDropsTheEqualTag_e04_e11 | done |
| E05 | Editing a title locks it against scraping and AI; blank is ignored | SqliteLinkRepository.kt:334-345, LinkActions.kt:620-655 | data, ui | LinkRepositoryTest.aTitleEditLocksTheTitleAndBlankIsIgnored_e05 (data part; dialog: LinkActionsSheetTest) | done |
| E06 | Adding a tag by hand sets `userSorted`; a tag equal to the main folder is not stored | SqliteLinkRepository.kt:441-464, 511-525 | data | LinkRepositoryTest.aHandAddedTagSetsUserSortedButNotUpdatedAt_e06_e11, anAiTagDoesNotMakeTheLinkUserSorted_e06 | done |
| E07 | Folder picker: tree, filter box, "New folder" (a path, or inside the selected folder), multi-select with the main folder fixed | LinkActions.kt:678-965 | ui | FolderPickerTest | done |
| E08 | Changing the type away from Product removes the link from the cart. **[change FIX-16]** also clears the order mark | SqliteLinkRepository.kt:347-373 | data | LinkRepositoryTest.changingTheTypeLocksItAndLeavesCartAndOrders_c06_e08 | done |
| E09 | Saving the same URL again updates it but keeps id, date, cart, order, locked title and type, and the folder when `userSorted`; tags are only added | SqliteLinkRepository.kt:202-257 | data | LinkRepositoryTest.saveInsertsThenUpdatesTheSameLink_e09, saveKeepsALockedTypeButSocialLeavesIt_c06, saveDeletesTheQueueRowAndQueuesAiInTheSameTransaction | done |
| E10 | **[change FIX-03]** Slow work never overwrites an edit: read again and merge in **one** transaction. Groups: placement, price, cart, title. A value changed meanwhile wins | LinkMerge.kt:16-67, LinkProcessor.kt:405-412 | model, data | LostUpdateTest.anEditMadeDuringAPausedSlowJobSurvivesTheJobsMutate_e10, theJobsOwnChangeWinsWhereNobodyEdited_e10, manyMutatesAtOnceLoseNoUpdate; LinkMergeTest | done |
| E11 | Move, title, type, cart and order edits set `updatedAt`; adding or removing a tag does not. Backup import (L09) relies on this: the newer row wins | SqliteLinkRepository.kt:315-500 | data | LinkRepositoryTest.movingSetsUserSortedMakesTheFolderUserAndDropsTheEqualTag_e04_e11, cartAndOrderEditsSetUpdatedAt_e11, aHandAddedTagSetsUserSortedButNotUpdatedAt_e06_e11 | done |
| E12 | Reprocess refreshes details, only adds folders, keeps edited titles | LinkProcessor.kt:511-620 | domain | ReprocessTest | done (P2-04) |
| E13 | Picture: image, then site icon, then a coloured letter. Play mark on videos | LinkComponents.kt:85-296 | ui | LinkImageTest | partly: the coloured letter and failed loads are tested; picture, site icon and play mark are not |
| E14 | Row, tile and product card with "Price n/a", "Unavailable", "In stock", "Sold out", "−n%", "+N" tags, "Add to cart" / "In cart" / "Ordered" | LinkComponents.kt:300-800 | ui | Screenshots | partly: product card tested in ProductsScreenTest and Products screenshots; row and tile in other tabs todo |
| E15 | Plain share: title, new line, URL; subject is the title; chooser "Share link". "No app available to share" | LinkOpener.kt:69-86 | domain | LinkOpenerTest | done |
| E16 | **[change]** v1.2 opened Instagram and YouTube in their apps, all else in the in-app browser. Now every social link opens its own app, with the web as fallback. A setting picks app or browser | LinkOpener.kt:25-115 | domain | LinkOpenerTest; Manual | domain done; app wiring later |
| E17 | "Open in external browser" never opens Stashista itself. "No app can open this link". **[change]** an invalid address is refused, not opened as raw text | LinkOpener.kt:43-67, 117-152 | domain | LinkOpenerTest.addressesThatAreNotSafeWebLinksAreRefusedAndNothingIsLaunched | done |
| E18 | Search with several words: up to 16, all must match title, description, domain or URL. This existed in the database layer but no screen used it. One shared matcher replaces it and the per-screen searches | SqliteLinkRepository.kt:104-117, 543, HomeScreen.kt:106-112 | model | LinkMatcherTest.homeSearchesTitleDescriptionDomainAndUrl_e18, everyWordMustMatchSomewhere_e18, productsSearchTitleDescriptionAndShopOnly_f09 | done |

## F. Home, Products, Websites, navigation

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| F01 | Home: all links, newest first, adaptive grid (min 104 dp), no prices | HomeScreen.kt:202-444 | f:home | HomeScreenTest.showsLinksNewestFirstWithSiteNamesAndNoPrice_f01 | done |
| F02 | Home sort: Newest, Oldest, Title A–Z, Domain A–Z | HomeScreen.kt:82-104 | f:home | HomeCategoriesTest.homeSortsHaveNoPriceOrder_f02 | done |
| F03 | Home search over title, description, domain, URL; waits 250 ms after typing | HomeScreen.kt:106-112, 202-260 | f:home | HomeCategoriesTest.choosingAListFiltersAndTheSearchWaits250ms_f03, HomeScreenTest.searchWaitsThenFilters_f03 | done |
| F04 | Home categories: All, Products, Websites, Social, each social app, then up to 12 fullest folders; entries with the same links appear once. **[change]** in the list button at the top right | HomeScreen.kt:114-200 | f:home | HomeCategoriesTest.menuListsAllProductsWebsitesSocialThenAppsThenFolders_f04, aFolderWithTheSameLinksAsAnEarlierEntryAppearsOnce_f04, atMostTwelveFolders_f04 | done |
| F05 | Home: Open folder, Add link, browser and Sync buttons; empty and no-result texts | HomeScreen.kt:202-444 | f:home | HomeScreenTest.emptyLibraryExplainsAndOffersAdd_f05, noMatchSaysSoAndClearsSearch_f05, addLinkSubmitsToThePipeline_f05, browserAndSyncButtons_f05 | done |
| F06 | Products: 2-column cards of products that are not ordered | ProductsScreen.kt:156-260, SqliteLinkRepository.kt:65 | f:products | ProductsScreenTest | done: ProductsScreenTest.showsProductsAsCardsWithPrices_f06, orderedProductsAreNotListed_f06 |
| F07 | Products sort: Newest, Oldest, Price low to high, high to low (no price last), Name A–Z | ProductsScreen.kt:100-153 | f:products | LinkSortTest | done: ProductsFiltersTest.priceSortsKeepUnpricedLast_f07 |
| F08 | Products filter: All, In stock, Sold out, Missing price | ProductsScreen.kt:109-121 | f:products | ProductsScreenTest | done: ProductsScreenTest.soldOutFilter_f08, ProductsFiltersTest.stockFilters_f08 |
| F09 | Products search over title, description, shop; waits 220 ms | ProductsScreen.kt:124-128 | f:products | ProductsScreenTest | done: ProductsScreenTest.searchWaitsThenFiltersByTitle_f09 |
| F10 | Cart button with a badge (max 99); "View cart" after adding | ProductsScreen.kt:156-490 | f:products | ProductsScreenTest | done: ProductsScreenTest.addToCartButtonAddsAndOffersViewCart_f10, cartButtonShowsTheCount_f10 |
| F11 | Menu: Refresh missing prices, Open cart; progress banner; result message | ProductsScreen.kt:236-260, 572-606 | f:products | ProductsScreenTest | done: ProductsScreenTest.moreMenuRefreshesMissingPrices_f11 |
| F12 | **[change]** Price filter. v1.2: one handle starting in the middle, unpriced products hidden, sorting switched to price. Now the two-way slider ([PLAN section 6](PLAN.md#6-two-way-slider)). "No product prices yet" stays | ProductsScreen.kt:186-233, 492-570 | f:products, ui | StepRangeTest, ProductsScreenTest, StepRangeSliderTest | done: ProductsScreenTest.raisingTheLowHandleHidesCheaperUnknownAndOtherCurrency_f12, currencySwitchShowsTheOtherCurrencyAndResets_f12, ProductsViewModelTest (slider restored) |
| F13 | Subfolders of Shopping/Products as a filter. **[change]** in the list button | ProductsScreen.kt:190-195 | f:products | ProductsScreenTest | done: ProductsFiltersTest.menuListsSubfoldersOfShoppingProductsByCount_f13 |
| F14 | Websites: everything that is not a product; subfolders of Websites plus a Social entry | WebsitesScreen.kt:100-349 | f:websites | WebsitesScreenTest, WebsitesViewModelTest.showsEverythingThatIsNotAProductNewestFirst_f14 | done |
| F15 | Websites search matches the site name or domain only. Site name in a title: the part before " - " or " \| ", or a title of at most 3 words. **[change]** also the `SiteNames` name of the domain | WebsitesScreen.kt:71-89 | model | LinkMatcherTest.websitesSearchSiteNamesOnly_f15 | done |
| F16 | Shop price range badge ("₹99–₹15K", "~" when approximate), matched with or without `www.` | WebsitesScreen.kt:91-97, SitePriceService.kt:282-304 | f:websites | PriceRangeTextTest (feature/websites) | done |
| F17 | Websites price filter. **[change]** v1.2 always showed unknown ranges; now the slider rules apply | WebsitesScreen.kt:100-260 | f:websites | StepRangeTest, StepRangeSliderTest, WebsitesViewModelTest.raisingTheLowHandleHidesCheapShopsAndUnknownOnes_f17, movingAHandleHidesOtherCurrenciesAndCountsThem_f17, WebsitesScreenTest.theNoteCountsLinksHiddenInOtherCurrencies_f17 | done (screen, P2-12) |
| F17b | Websites sort: Newest, Oldest, Title A–Z, Domain A–Z; returns to the top when changed | WebsitesScreen.kt:123-185, 303; HomeScreen.kt:81-95 | f:websites | WebsitesScreenTest.theSortButtonOffersFourSortsAndReportsTheChoice_f17b, WebsitesViewModelTest.sortsNewestOldestTitleAndDomain_f17b | done |
| F18 | Visible shops refresh their range after 700 ms. **[change FIX-05]** never with AI | WebsitesScreen.kt:169-178 | f:websites, domain | NoAiOnOpenTest (P2-05), WebsitesViewModelTest.visibleShopsGetTheirRangeLookedUpAfter700Ms_f18 | done |
| F19 | Five tabs: Home, Products, Websites, Folders, Settings. Each keeps its scroll and state. The bar hides on inner pages | AppNavigation.kt:61-354 | app | NavigationTest | partly: tabs and their state are tested; hiding the bar on inner pages is not |
| F20 | **[change]** Page change was a 693 ms fade. Now 150–350 ms, none with reduced motion | AppNavigation.kt:87 | design, app | Manual | todo |
| F21 | Back from an inner page with nothing behind it goes to Home | AppNavigation.kt:345-354 | app | NavigationTest | partly: back from a tab goes Home (tested); back from an inner page is not tested |

Note: multi-share in selection mode (Products and the other lists) is deferred to P4-06 and P4-08; the Products bulk bar leaves Share out until then.

## G. Reading pages and prices

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| G01 | Limits: page 1.5 MB, JSON 200 KB, scripts 600,000 characters, 4,000 characters of text kept (price lines first, 60,000 scanned, 300 per line); connect 15 s, read 20 s, call 45 s. **[change]** size and total time follow [SECURITY_PLAN section 9.3](SECURITY_PLAN.md) | Scraper.kt:60-99, 366-376, 603-661, AppContainer.kt:54-61 | domain | GuardedHttpLimitsTest (fetch part: page 2 MB kept as its first 2 MB like v1.2, JSON 2 MB, picture 10 MB, all after gzip; 20/10/20 s in total; connect, read and write 10 s each; script and text limits: PriceExtractionTest.scriptTextIsReadOnlyUpToItsLimit, ScraperTest.aHostilePageIsCleanedAndCapped, aHugePageIsReadFromItsFirstBytes) | done |
| G02 | **[change, user agreed 15 Dec 2026]** Instagram, Facebook and Threads were read with Facebook's crawler name first, then as a phone browser. The security plan advises an honest browser name; some social titles and follower counts would then be missing | Scraper.kt:63-95, 268-360, CreatorResolver.kt:66 | domain | ScraperTest.usesOneBrowserNameAndNeverTheFacebookCrawlerName | done |
| G03 | Bot walls and login pages are not used as content | Scraper.kt:453-456, 268-315 | domain | ScraperTest.aBotWallIsNotUsedAsContent, anErrorPageIsNotUsedForItsTitleOrText | done |
| G04 | Details from meta tags, JSON-LD, YouTube and TikTok oEmbed; first large image; best icon | Scraper.kt:411-600, 680-750 | domain | ScraperTest.readsDetailsFromJsonLdAndOpenGraph, aPdfGetsItsFileNameAsTitle (YouTube and TikTok oEmbed need the real sites: Manual) | done |
| G05 | Price order: Shopify `/products/<name>.js`, JSON-LD, meta, itemprop, then on product pages shop selectors, data attributes, scripts, plain text | Scraper.kt:506-600, 753-1135 | domain | PriceExtractionTest (JSON-LD, meta, selectors, script, heuristic), ScraperTest.shopifyProductJsonGivesPriceCompareAtPriceAndStock | done |
| G06 | Original price only when higher, at most 10 times; struck-through text is not the price | Scraper.kt:990-1001, 1137-1188 | domain | PriceExtractionTest.anOriginalPriceMustBeHigherButNotMoreThanTenTimes, wooCommerceDeletedPriceIsNotThePrice | done |
| G07 | Sold out from availability data, disabled or missing buy button, page text | Scraper.kt:901-917, 1190-1258 | domain | SoldOutTest | done |
| G08 | Price text: many currencies and separators, Indian grouping, currencies without decimals, max 1,000,000,000 | Scraper.kt:1260-1441 | model | PriceTextTest.symbolBeforeNumber, symbolAfterNumber, format, thousandsAndDecimalSeparators | done |
| G09 | **[change FIX-15]** A second parser in the UI disagreed for some prices. One parser remains | LinkComponents.kt:1134-1204 | model | PriceTextTest.canadianDollarsAreNotAustralian_fix15, symbolsAndAmountsOfStoredText | done |
| G10 | Shown price: swaps reversed sale and original price; discount 1–99% | LinkComponents.kt:802-843 | model | PriceDisplayTest.shownPrice_g10 | done |
| G11 | Refresh prices for some or all unpriced products: 700 ms between pages, one run at a time, never clears a known price, summary message | PriceRefresher.kt:30-170 | domain | PriceRefresherTest | done (the summary text is built by the screen from done, total and updated; AI fallback only through AiJobs when ready) |
| G12 | Shop range sources: own saved products, Shopify `products.json` (250), WooCommerce store API, JSON-LD, then AI; combined with saved products | SitePriceService.kt:111-304, 447-529 | domain | SitePriceTest | done (**[change FIX-05]** no AI tier in the background pass: an AI range is stored only by the AI sort of a saved shop page) |
| G13 | Shop range cache 7 days (AI 30); retry after 1, 2, 4, then 7 days; 2 shops at once; 1 request per second per host; 30 shops per pass; 2 MB; call 6 s, connect and read 5 s; after 429/430 wait 1 hour | SitePriceService.kt:77-87, 306-445 | domain | SitePriceRepositoryTest.aRangeIsFreshForSevenDays_g13, anAiRangeIsFreshForThirtyDays_g13, failuresWaitOneTwoFourThenSevenDays_g13 (data part; SitePriceTest) | done (times follow GuardedHttp, SECURITY_PLAN 9.3: JSON 10 s, page 20 s, 2 MB) |
| G14 | Marketplaces never get a shop-wide range, only the range of saved products | SitePriceService.kt:88-109 | domain | SitePriceTest | done |
| G15 | AI values must appear in the page text, or be marked "~" | AiClient.kt:985-1050, SitePriceService.kt:511-529 | ai, domain | AiAnswerCheckTest | todo |
| G16 | One request per host at a time (1 s apart), with a wait after 429/403 | HostThrottle.kt:12-52 | domain | HostThrottleTest | done |
| G17 | All known shop ranges refresh in the background 20 s after start. **[change FIX-05]** without AI | LinkVaultApp.kt:56-58, SitePriceService.kt:369-392 | domain, app | StartupWorkTest | todo |
| G18 | Price and follower slider steps: v1.2 steps up to 1M. **[change Q1]** larger steps above 1M (500K, 5M, 50M) | StepScale.kt:1-98 | model | StepScaleTest.stepsBelowOneMillionAreTheV12Steps, largerStepsAboveOneMillion_q1, stepsAboveOneMillion_q1 | done |

## H. Cart and orders

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| H01 | Cart list with price, sold-out mark, remove, mark as ordered, long-press menu, empty text | CartScreen.kt:79-296 | f:cart | CartScreenTest | done: CartScreenTest.listsTheCartWithPriceAndSoldOutMark_h01, removeTakesTheItemOutOfTheCart_h01, tapOpensTheProductAndLongPressOpensTheMenu_h01, emptyCartPointsToProducts_h01 |
| H02 | Total only when all prices share one currency; "Mixed currencies", "Total unavailable", "Estimated · n of m priced" | CartScreen.kt:298-372 | f:cart | CartSummaryTest | done: CartSummaryTest (all), CartScreenTest.showsTheTotalAndHowManyItemsHaveAPrice_h02, mixedCurrenciesShowNoTotal_h02 |
| H03 | Checkout asks, then moves everything to Orders; "Moved n items to Orders" with View | CartScreen.kt:93-102, 178-204 | f:cart | CartScreenTest | done: CartScreenTest.checkoutAsksFirstAndCancelChangesNothing_h03, checkoutMovesEverythingToOrders_h03 |
| H04 | **New.** Hand-off to the shop. The prompt lists it, but v1.2 only opened a product when tapped. Checkout gets an "Open <shop>" button per shop, before items move to Orders | none | f:cart | CartScreenTest | done: CartScreenTest.checkoutOffersOneButtonPerShopThatOpensTheShopPage_h04, anUnsafeShopAddressIsRefusedAndTheReasonShown_h04; CartViewModelTest |
| H05 | Orders: newest first, "Ordered <date>", count, Open, Remove from orders, Delete with question | OrdersScreen.kt:76-283 | f:cart | OrdersScreenTest | done: OrdersScreenTest (all); selection and folder move at ViewModel level (CartViewModelTest) |
| H06 | Ordering clears the cart mark and stores the time; undo puts the link back in Products | SqliteLinkRepository.kt:385-411 | data | LinkRepositoryTest | partly: screen and ViewModel side done (CartViewModelTest.markOrderedClearsTheCartMarkAndStoresTheTime_h06, undoingAnOrderMakesItAProductAgain_h06); data side is P2-17 |

## I. Creators

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| I01 | Creators for Instagram, YouTube, TikTok, X, Threads, Pinterest. ID is `platform:handle` in lower case | FolderNormalizer.kt:55, Models.kt:183-200 | model | CreatorIdTest | todo |
| I02 | Creator found from the URL, page data, oEmbed, then AI (the handle must appear in the text) | CreatorResolver.kt:176-304, 329-430, AiClient.kt:998-1008 | domain | CreatorResolverTest | done (**[change FIX-05]** no AI step here: an AI-found creator arrives with the AI sort). P2-17: `DefaultSavePipeline.afterSave` calls `CreatorResolver.resolveForLink` on save (AfterSaveTest)
| I03 | Follower counts in many forms: 1.2K, 3M, lakh, crore, Mio. Unknown stays unknown. X profiles are never fetched, so X followers are always unknown | CreatorResolver.kt:127-160, 569-618 | domain | FollowerCountTest | done (a count above 5 billion is unknown) |
| I04 | Refresh after 7 days, or 24 hours when incomplete; 25 per pass; 1 request per second; 1.5 MB; call 8 s, read 6 s; a blocked site rests 30 minutes; up to 40 links without a creator per pass, 8 s after start | CreatorResolver.kt:57-66, 432-536, StartupUpgrader.kt:43-63 | domain | CreatorResolverTest | done (P2-17: `StartupWork` runs `resolveMissing` and the profile pass 8 s after start; StartupWorkTest)
| I05 | An update never replaces a known value with unknown | SqliteCreatorRepository.kt:43-98 | data | CreatorRepositoryTest.anUnknownValueNeverReplacesAKnownOne_i05, anUpdateKeepsTheSitesOfTheCreator | done |
| I06 | List per site: ringed photo or letter, handle, name, followers, saved count; only creators with saved links | CreatorsScreen.kt:110-160, 372-515 | f:folders | CreatorsScreenTest.listsOnlyCreatorsOfThePlatformThatHaveSavedLinks_i06, rowShowsNameFollowersAndSavedCount_i06 | done |
| I07 | Sort: Most followers, Most saved, A–Z (unknown followers last). Search by handle or name | CreatorsScreen.kt:93-97, 301-333 | f:folders | CreatorSortTest; CreatorsScreenTest.searchByHandleOrNameThenClear_i07, sortMenuChangesTheOrder_i07 | done |
| I08 | **[change]** Follower filter: v1.2 minimum only. Now the two-way slider on every creator list | CreatorsScreen.kt:143-147, 336-369 | f:folders, ui | StepRangeTest, StepRangeSliderTest; CreatorSortTest.sliderKeepsUnknownCountsOnlyWhileTheLowHandleIsAtZero_i08; CreatorsScreenTest.followerSliderOpensAndItsLabelIsSpoken_i08 | done |
| I09 | Creator page: photo, name, saved count, followers ("subscribers" on YouTube, "–" when unknown), Open profile, Share, all saved posts, long-press menu | CreatorDetailScreen.kt:71-273 | f:folders | CreatorPageTest | done. P2-17 built `DefaultCreatorService.addSite` and `fetchProfilePhoto` (CreatorServiceTest); no screen calls them yet
| I10 | Opening a creator refreshes missing or 7-day-old data in the background, without AI | CreatorDetailScreen.kt:86-98 | domain | NoAiOnOpenTest | done (screen: CreatorPageTest._i10; service: CreatorResolver.refreshSoon, P2-05) |
| I11 | "Social/<app>/Users" opens the creator list instead of a folder page | FoldersScreen.kt:233-236, CreatorResolver.kt:110-120 | ui | FoldersScreenTest.aUsersFolderOpensTheCreatorListInsteadOfAFolder_i11 | done |

## J. AI

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| J01 | Optional, off by default; rules always work without a key. **[change FIX-04]** off means off: v1.2 still used AI for reels, prices and reprocessing | SettingsStore.kt:207, LinkProcessor.kt:281-283, 335-349, 523-539, PriceRefresher.kt:141 | domain | AiOffTest | todo |
| J02 | "Auto-sort Instagram Reels" switch, default on, only active with AI on | SettingsStore.kt:208, SettingsScreen.kt:255-261 | f:settings, domain | AiSettingsTest | todo |
| J03 | Additive: at most 2 new tag folders per link; never moves a link the user placed, removes a folder or changes an edited title | FolderTagger.kt:55-142, LinkProcessor.kt:461-472 | domain | AdditiveSortingTest | done |
| J04 | Similar folders are reused: word groups, singular/plural, word overlap of 0.6 or more, one-letter differences | FolderSimilarity.kt:18-216 | domain | FolderSimilarityTest | done |
| J05 | **[change FIX-06]** For unsure matches v1.2 asked AI up to 3 more times. Now the model sees the folder list and picks in the same answer; if still unsure, the existing folder is used | FolderTagger.kt:87-106, AiClient.kt:575-598 | domain | FolderSimilarityTest, AiCallCountTest | domain done; AiCallCountTest with the AI module |
| J06 | Suggested folders must fit the link's type; Users folders and bare main folders are refused | FolderTagger.kt:13-46, 79-86, 127-142 | domain | AdditiveSortingTest | done |
| J07 | Rule topics without AI: 14 topics, at most 2 per link | FolderSimilarity.kt:160-241 | domain | RuleTopicsTest | done |
| J08 | Organize / Tidy up (library or folder): only links never sorted before; question first; progress "n of m links"; result message; one run at a time | AiOrganizer.kt:74-279, FolderDialogs.kt:551-698 | domain, ui | OrganizerTest; FoldersScreenTest.aFinishedOrganizeRunSaysWhatItDid_j08, anOrganizeRunWithNothingToDoSaysSo_j08 (result line) | doing |
| J09 | Send a folder or one link to AI: also sorted links, still additive. "Turn on AI mode and add an API key in Settings first". **[change FIX-06]** in batches, not one call per link | AiOrganizer.kt:84-96, 281-350, FolderDetailScreen.kt:255-267, 533-566 | domain, ui | OrganizerTest, AiCallCountTest | domain done; AiCallCountTest and price refresh later |
| J10 | Groq address, 4 known models, order per job, at most 3 models per call (2 for small jobs, 4 for the test) | AiClient.kt:121-192 | ai | ModelPickTest | todo |
| J11 | Model list from the provider: 24 h cache, retry after 10 min, chat models only, unknown models last | AiClient.kt:132-135, 197-224, 349-415 | ai | ModelListTest | todo |
| J12 | JSON mode, output limit per job, temperature 0 or 0.2, low or no reasoning; a rejected parameter is dropped and the call repeated once | AiClient.kt:194, 226-247, 694-766 | ai | GroqProviderTest | todo |
| J13 | Prompt sizes: text 1,500 characters (reels 600, price 2,500, shop 1,500, creator 500), 60 folders (organize 120). **[change]** price also max 1,500 | AiClient.kt:141-151, 249-314, 830-950 | ai | PromptTest | todo |
| J14 | Answers are checked: JSON found inside extra text, only IDs that were sent, price must parse, texts cut to size | AiClient.kt:953-1157 | ai | AiAnswerCheckTest, AiInjectionTest | todo |
| J15 | Test key: "Connected – model … replied" or a clear reason; "Enter or save an API key first" | AiClient.kt:421-452, 800-824, SettingsScreen.kt:660-681, 837-875 | ai, f:settings | KeyTestMessagesTest | todo |
| J16 | Key field: "Paste your API key first", "An API key can't contain spaces", show/hide, no autocorrect, link to console.groq.com/keys. **[change]** shows the last 4 characters only | SettingsScreen.kt:642-811, SettingsStore.kt:119-131 | f:settings | AiSettingsTest | todo |
| J17 | Model list, time of the last check, model per job. **[change]** inside a collapsed section; the 7 old jobs become 2 (sorting, prices), because one answer now holds folders, shop range and creator | SettingsScreen.kt:878-968 | f:settings | AiSettingsTest | todo |
| J18 | Removing a key asks first | SettingsScreen.kt:813-834 | f:settings | AiSettingsTest | todo |
| J19 | Shop range by AI: max 10 shops a day, once per 30 days. **[change FIX-05]** only as part of saving a shop's page, or Reprocess | SitePriceService.kt:78-84, 511-529, SettingsStore.kt:157-178 | domain, ai | NoAiOnOpenTest, AiCallCountTest | todo |

## K. In-app browser, Fill and history

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| K01 | Back, forward, reload/stop, home (close), save, history; menu: Save, Fill form, external browser, Share, Copy link, History, Clear history | BrowserScreen.kt:647-765 | f:browser | BrowserScreenTest.theMenuHasEveryV12Action_k01, closeLeavesTheBrowser_k01, withoutAnAddressTheStartPageShows_andPageActionsWait_k04 | done |
| K02 | Address bar: URLs and bare domains open; other text searches DuckDuckGo. **[change]** typed text must pass `UrlSafety` to load (SECURITY_PLAN 8), so `javascript:` or `file:` text becomes a search | BrowserWebView.kt:230-245 | f:browser | BrowserSettingsTest.typedTextNeverLoadsAScriptOrFile_k02 | done |
| K03 | Title, domain, lock icon or "Not secure", progress line. The domain is the real host (`xn--` for look-alikes) and titles are cleaned | BrowserScreen.kt:306-313, 400-492 | f:browser | BrowserScreenTest.aSafeAddressOpensWithItsHostAndLock_k03, BrowserSettingsTest.pageTitlesAreCleaned; progress line: Manual | done |
| K04 | Start page: intro, address field, 12 recent pages, "See all" | BrowserScreen.kt:536-602 | f:browser | BrowserScreenTest.withoutAnAddressTheStartPageShows_andPageActionsWait_k04, recentPagesAndSeeAllOpenHistory_k04 | done |
| K05 | Back order: close history, stop editing, page back, close browser | BrowserScreen.kt:251-261 | f:browser | Manual (ported as is; system back is not driven in the PC tests) | doing |
| K06 | The last page is restored after the system closes the app; the page pauses with the app | BrowserScreen.kt:116-171, 239-249 | f:browser | Manual (last page kept in `SavedStateHandle`) | doing |
| K07 | JavaScript and DOM storage on; file and content access off; no pop-up windows; video needs a tap. **[change FIX-18]** other settings as in SECURITY_PLAN section 8 | BrowserWebView.kt:63-81 | f:browser | BrowserSettingsTest.settingsMatchTheSecurityPlan_k07, onlyWebPagesLoad_andLocalOrScriptAddressesAreBlocked, certificateErrorsAreNeverOverridden, pagesGetNoCameraMicrophoneLocationOrPopUps_andDoNotWriteToTheLog; Safe Browsing flag: Manual (Robolectric does not keep it) | done |
| K08 | `intent:`, `tel:`, `mailto:`, `market:` open other apps, with web fallback, then Play Store; "No app found to open this link". **[change FIX-18]** only after a tap and a question; a new ACTION_VIEW with address and app name only | BrowserWebView.kt:88-98, 175-224 | f:browser | BrowserIntentRebuildTest (11 tests) | done |
| K09 | File upload fields work ("No app available to pick files"). Downloads go to another app ("No app can download this file", "This download can't be opened"). Downloads now leave through `LinkOpener` | BrowserScreen.kt:140-171, BrowserWebView.kt:139-158 | f:browser | Manual | doing |
| K10 | Save uses the normal pipeline; "Open a web page first" | BrowserScreen.kt:195-202 | f:browser | BrowserScreenTest.saveUsesTheNormalPipeline_k10 | done |
| K11 | Fill: fields are scored by autocomplete, type, name and label, minimum score 40; skips password, card, one-time code, hidden and filled fields; first and last name derived. "Filled n fields", "No matching fields found", "Add personal data in Settings first", "Open a page with a form first" | FormFiller.kt:19-405, BrowserScreen.kt:204-236 | f:browser | FieldMatcherTest (13 tests) | done |
| K12 | **[change FIX-18]** Fill becomes two steps with a confirmation, https only, matching in Kotlin, no frames. Skips transparent, off-screen and under-8 px fields; the second script carries only ticked values and checks origin, address and each field again. Not done: an isolated JavaScript world (needs `androidx.webkit`, not in the build) | BrowserScreen.kt:204-236 | f:browser | FillHostilePageTest (29 tests); scripts inside a real page: Manual | done |
| K13 | History: newest 500 shown, 1,000 kept; the same page twice in a row is one entry; only web pages | SqliteHistoryRepository.kt:9-78 | data | HistoryRepositoryTest.newestFirst_andTheSamePageTwiceInARowIsOneEntryWithANewTime_k13, onlyWebPagesAreRecorded_k13, thousandAreKept_andFiveHundredAreShown_k13, aPageVisitedAgainLaterIsAnotherEntry_k13 | done |
| K14 | History page by day (Today, Yesterday, date): open, copy, delete one, clear all with question. **[change, SECURITY_PLAN 12]** Clear history also clears cookies, site storage, cache and saved logins, and the question says it signs you out | HistoryScreen.kt:65-277 | f:browser | HistoryScreenTest (9 tests); WebView data removal: Manual | done |

## L. Settings, backup, look

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| L01 | Stats: links, products, websites, social, pending, in cart, orders, folders. **[change]** under Backup and storage | SettingsScreen.kt:136-148, 419-498 | f:settings | LibraryStatsTest | done (P2-16; LibraryStatsTest) |
| L02 | Shortcuts: Cart, Orders, Manage folders, Personal data, Browser history, Open browser | SettingsScreen.kt:178-215 | f:settings | SettingsScreenTest | done (P2-16) |
| L03 | Theme System, Light, Dark; system bar icons follow; wallpaper colours are not used | SettingsScreen.kt:218-244, Theme.kt:124-150 | design, f:settings | ThemeTest | settings choice done (P2-16); ThemeTest and system bar icons later |
| L04 | The pink look (colours, heart pattern, round shapes, bold titles) becomes the Girly style, light and dark | Theme.kt:28-113, Hearts.kt:37-194, Type.kt:13-29 | design | ContrastTest, screenshots | todo |
| L05 | Duplicate protection is explained | SettingsScreen.kt:297-305 | f:settings | SettingsScreenTest | done (P2-16) |
| L06 | Tools with live status: Refresh missing prices, Re-check classification, Process pending now | SettingsScreen.kt:313-386 | f:settings | SettingsScreenTest | done (P2-16) |
| L07 | Personal details: 12 field types; add, edit, delete with question; next type suggested; label from the type; keyboard per type; "Enter a label", "Enter a value". **[change FIX-09]** stored encrypted | PersonalDataScreen.kt:83-454 | f:settings, data | PersonalDetailsRepositoryTest.labelValueAndTypeAreSealedTogether_nothingIsStoredInTheClear, aLostRowIsCountedAndKept_thenOtherRowsStillReadable, aBusyStoreEndsTheFlowWithSecretBusy_andDeletesNothing (data part; PersonalDetailsTest) | done (P2-16; PersonalDetailsTest) |
| L08 | Personal details keep the order they were added; saving one deleted meanwhile adds it again | SqlitePersonalDataRepository.kt:23-49 | data | PersonalDetailsRepositoryTest.fieldsKeepTheOrderTheyWereAdded_l08, savingOneDeletedMeanwhileAddsItAgainWithTheSameId_l08 | done |
| L09 | **[change]** Backup was open JSON. Now encrypted. Kept merge rules: one transaction, nothing deleted, a link is replaced only by a newer one, tags only added, folder origins only get stronger, personal details by label and value, history by URL and time, waiting links skipped when already saved | BackupManager.kt:83-410 | data, security | BackupMergeTest | todo |
| L10 | Import lists what was added; "everything was already in your stash"; waiting links start afterwards; a newer format is refused clearly | BackupManager.kt:31-60, 195-236, SettingsScreen.kt:502-620 | f:settings | BackupScreenTest | todo |
| L11 | File name with the date (`…-yyyyMMdd`), system file picker | SettingsScreen.kt:509-547 | f:settings | BackupScreenTest | todo |
| L12 | API key encrypted with the Keystore. **[change]** the encrypted backup now contains keys. **[change FIX-08]** a failed read never deletes a key | SecureKeyStore.kt:22-138 | security, data | SecretStoreTest | partly: Keystore storage done and tested (P1-08); the backup change and FIX-08 are not checked yet |
| L13 | About: version and privacy text. **[change]** plus "Made by Kandregula Sharvin", licences, what's new, report a problem | SettingsScreen.kt:393-412 | f:settings | SettingsScreenTest | later (P5-06, with the About group) |
| L14 | No Android cloud backup | AndroidManifest.xml:20 | app | ManifestSecurityTest | done (ManifestSecurityTest) |
| L15 | Loading, empty and no-result state on every list; sort menu marks the current choice; search boxes have a clear button | LinkComponents.kt:893-1130 | ui | Screenshots | todo |

## M. Data layer

| ID | Feature / behaviour | Source | Module | Test | Status |
|---|---|---|---|---|---|
| M01 | Lists update at once and after every change; no work on the main thread | VaultDatabase.kt:250-300 | data | DatabaseObserveTest | partly: lists update after commits (tested); the main-thread rule is not measured |
| M02 | Write-ahead logging; a change and its clean-up share one transaction; screens are told only after it is stored | VaultDatabase.kt:37-48, 283-300 | data | DatabaseObserveTest | done |
| M03 | At most 900 values per query, tags loaded in groups, special search characters escaped | VaultDatabase.kt:418-500, 601-612 | data | LinkRepositoryTest.bigLists | todo |
| M04 | Database upgrades only add things and are tested on a real older file ([PLAN section 5](PLAN.md#5-database)) | VaultDatabase.kt:140-188 | data | MigrationTest | done (P2-19: v1.db frozen, FrozenFixtureTest pins it) |
