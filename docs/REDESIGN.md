# Theva redesign: plan for the last two phases

Written 22 Dec 2026 on `task/redesign-plan`, from `phase/5` at `596ef05`. Nothing here is built yet.
It replaces the Phase 5 and 6 tables in [PLAN.md](PLAN.md) section 10 and takes over the unfinished Phase 4 tasks.
Formats, limits and attacks stay in [SECURITY_PLAN.md](SECURITY_PLAN.md); details of the old P4 tasks stay in
[PHASE4_DESIGN.md](PHASE4_DESIGN.md).

**Design source** (only on the author's computer, never in Git): `Theva (social media app)/`. `UI-UX-AND-LOGIC.md` is the rule
book, `screens/01` to `19` are the pictures. Sample pictures, product names, creator names and brand lists must not be copied
into the repo; tests use made-up names. The numbers in this file were read from the design's own style files, so builders do not
need to open them, but every screen task compares its result with the named picture.

---

## 1. Questions for the user

Work starts with the proposal. An answer that differs changes only the task named after it.

1. **Log in and online saving.** There is no server, so a log-in button would not be real. *Proposal:* leave out Log in, Log out,
   "Saved online" and "Delete my account" for now; the Profile page shows your name and picture, kept on the phone. (T5-20)
2. **Ads.** There is no ad service yet. *Proposal:* no ad spaces until ads are real; the place (after every 15 items) is noted. (T5-10)
3. **Name and logo.** *Proposal:* people see "Theva" and the tree logo everywhere, while the hidden app ID, the signing key and the web
   address `sharvinkgit.github.io` stay, so your installed app updates normally. The name and logo are not trademark-checked yet; is
   that fine for the first 100 to 500 testers? (T5-04)
4. **Colours.** *Proposal:* one Theva look, light and dark; the pink Girly style (planned, never built), the six old palettes and the
   custom accent colour are dropped. (T5-03)
5. **Saved files.** *Proposal:* when you add a file, the app keeps its own copy, up to 25 MB each; backups contain the file's name but not
   the file. (T5-06, T6-08)
6. **Hindi and Marathi.** *Proposal:* we translate the whole app in Phase 6 and you, or someone you trust, read it before release. Until then
   the Language row is not shown. (T6-15)

**Decided here; say so if you disagree**
- "Videos" holds everything saved from YouTube, Instagram, Pinterest, Facebook, TikTok, X, Threads, Reddit and Snapchat, photos too.
  WhatsApp, Telegram, Discord and LinkedIn links go to Others, as websites.
- Removed things stay in Recently removed until you empty it.
- The design joins creators with the same name on two apps by itself. The app keeps asking "Same creator?" first (your earlier rule),
  because two people can share a name.
- What the app called "profiles" (up to 3 themed sets of links to share) is now called **collections**, because Profile is now your own page.
- Backup still opens only on the same phone (your earlier rule). For a new phone, use Import or export links (T6-14).

> **RESERVED SLOT: shared AI key.** How testers get AI without their own key is being decided with the user separately. Nothing in this plan
> assumes an answer. Places kept free: task **T5-30**, the row "AI sorting" in Settings, and `AiProvider` / `AiKeyRepository`, which already hide
> where a key comes from.

---

### Answers (user, 22 Dec 2026): these replace the proposals above

1. **AI for testers:** keys are built into the app and it switches to the next one on an error or a reached limit (T5-30). One account per AI
   company, never several accounts at one company to get around its limits. Keys come from `~/.stashista/ai-keys.properties` at build time,
   outside the repo, like the signing key. The user knows that anyone can extract keys from an APK. No AI account may have billing on.
   Each phone gets a daily AI limit. A user's own key is still supported and is used first.
2. **No login.** A profile is only a name (and picture) kept on the phone. No Log in, Log out, Saved online or Delete my account.
3. **No ads** and no ad spaces.
4. **Name: Link Nest** (two words, the user's final choice). It replaces "Theva" in every visible text; keep it in one string resource.
   "It is in your treasure" becomes "It is in your nest". The tree logo, application id, signing key and web address stay.
5. to 7. (colours, saved files, Hindi and Marathi): as proposed.
8. **Phases:** 5 and 6 are one phase, **final**, on branch `phase/final`. Task numbers stay. One merge into develop at the end, then a signed APK.

## 2. Look: tokens

Code names stay `Stashista…` (theme, icons, package). Only text people see changes. Renaming classes would touch every file for no gain.

### 2.1 Colours (`Color.kt`)

`StashistaColors` keeps its fields, so old screens compile while they wait for their turn, and gains the ones marked **new**.

| Field | Use | Light | Dark |
|---|---|---|---|
| background | page, sheets | #FFFAF0 | #1E1410 |
| surface | cards, bottom bar, fields | #FFFFFF | #2B1E18 |
| surfaceHigh | behind pictures | #F1E3C9 | #3A2A21 |
| line | dividers, card edge | #F0E2C8 | #45332A |
| outline | edge of fields, chips, switches | #A5885F | #9A8064 |
| text | main text | #3A2118 | #FFF3E0 |
| text2 | small text | #7A5C4B | #CDB5A3 |
| **textSoft** (new) | chip, tag and source text | #5C4133 | #E4CFBD |
| primary / onPrimary | links, icons (never a big button) | #8A4B14 / #FFFFFF | #F0B868 / #1E1410 |
| **action / onAction** (new) | the one yellow button, Add | #FFBF4D / #3A2118 | same |
| container / onContainer | selected, soft areas, tags | #FFEDB5 / #3A2118 | #4A3620 / #FFF3E0 |
| **track / trackSelected** (new) | segmented switch | #F3E4C6 / #FFFFFF | #32231C / #5A4227 |
| **heart** (new) | fill of a chosen heart; its line stays `primary` | #E08A00 | #FFBF4D |
| **pressed** (new) | card while pressed | #FFF6E2 | #4A3620 |
| ok | "In stock", "Working" as text | #2E7D4F | #8FD6A6 |
| **okFill** (new) | tick circle, with a white tick | #2E7D4F | #2E7D4F |
| error / onError | delete | #B3261E / #FFFFFF | #FF9A8F / #1E1410 |
| errorContainer / onErrorContainer | error notes | #FBE3E0 / #5E0F0B | #5C1A15 / #FFDAD5 |
| inversePrimary | action on a toast | #FFBF4D | #8A4B14 |

Fixed in both modes (`object ThevaFixed`): badge on pictures (length, price) `rgba(36,18,10,.84)` with white text; three-dot circle
`rgba(255,250,240,.94)` with #3A2118; scrim `rgba(44,22,12,.5)`. Toast and the chosen source chip are inverted: `text` as background, `background` as text, icon `action`.

Contrast was calculated for this plan: all text pairs are 4.8:1 or better (4.5:1 needed). `outline` on cards is 3.3:1 light and 4.3:1 dark (3:1 needed); a chosen chip therefore gets a `primary` line, not `outline`. The filled heart
is 2.7:1 on white, so it always keeps its brown line. Yellow on white is 1.6:1, so yellow is never the only sign of a state: add a tick, a line or bold text.

### 2.2 Type (`Type.kt`)

**Baloo 2** (headings) and **Mukta** (text) are bundled as font files; the app never loads fonts from the internet. Take `Baloo2[wght].ttf`,
`Mukta-Regular.ttf` and `Mukta-SemiBold.ttf` from github.com/google/fonts (`ofl/baloo2`, `ofl/mukta`); write source, commit and SHA-256 in a comment, as Figtree has now.
Licence: SIL Open Font License 1.1: bundling is allowed, the licence text must ship. Put `baloo2-OFL.txt` and `mukta-OFL.txt` in `assets/licences/` and delete Figtree and its licence.
Check that both draw ₹ and Devanagari. Mukta has tall lines: set `includeFontPadding = false` and the line heights below.

| Slot | Font, weight | Size / line (sp) | Used for |
|---|---|---|---|
| displaySmall | Baloo 700 | 32 / 32 | initials of a creator |
| headlineSmall | Baloo 700 | 20 / 25 | empty and saved titles, numbers on the creator page |
| titleLarge | Baloo 700 | 18 / 22 | page title, Add sheet title |
| titleMedium | Baloo 700 | 17 / 21 | name on Profile, "Your treasure", share card |
| titleSmall | Baloo 700 | 16 / 20 | app name, list heading, sheet title |
| bodyLarge | Mukta 400 | 15 / 21 | Add box, big text fields |
| bodyMedium | Mukta 400 | 14 / 20 | rows, body |
| bodySmall | Mukta 400 | 13 / 18 | address, second line, search text |
| labelLarge | Mukta 600 | 15 / 20 | big buttons |
| labelMedium | Mukta 600 | 12 / 15.5 | card title, chips, switch |
| labelSmall | Mukta 600 | 11 / 15 | source on a card, bottom bar (400 when not chosen) |
| `StashistaType.tag` (new) | Mukta 600 | 10 / 15 | tags, badge on a picture |

Text size setting: Normal 1.0, Big 1.18, Biggest 1.36, multiplied by the phone's own font scale and held at 2.0. `StashistaTheme(textScale)` sets it once through
`LocalDensity`; screens never scale by hand. The setting `textScale` exists but nothing applies it today.

### 2.3 Sizes, corners, spacing (`Dimens.kt`)

Drawn sizes at 412 dp wide. "Touch" is what a finger can hit; it is invisible.

| Part | Drawn | Touch |
|---|---|---|
| Side margin | 13 | |
| Header | 38 high; logo 26; icons 18; round picture 26 with a 2 dp yellow ring | 48 × 48 each |
| Search field | 38 high, corner 12, line 1.5, icon 19, inner margin 10 | 48 high |
| Switch (segments) | track corner 12, padding 3, gap 3; button 32 high, corner 9, icon 16; chosen one has shadow 1/4 | 48 high |
| Source chip | 32 high, corner 16, side 11 ("All" 14), icon 15, line 1.25, gap 6; row fades out over the last 32 | 48 high |
| Filter chip | 29 high, corner 8, sides 8 and 9, icon 14, line 1.25, gap 6; count bubble 17 | 48 high |
| Heading row | 32 high | |
| Card | corner 13, line 1, shadow 2/8 at 6%; picture 83 high, never cropped; text margin 5 / 8 / 6 / 7 | whole card |
| On the picture | badge 5 from left and bottom, corner 5; three-dot circle 20, 4 from the corner | dots 44 × 44 |
| On the card | tag corner 5, side 5, gap 3; heart 15 | heart 44 × 44, tag 24 high |
| Grid | gap 6; 3 per row: `Adaptive(100.8 dp × text scale)`; 2 per row: `Fixed(2)` | |
| Others row | 84 high at least, corner 13, gap 6; tile 44 × 44 corner 13; button line 1.25, corner 14 | button 48 high |
| Group tile | 2 per row, gap 10, corner 16, picture strip 2.3 : 1 with 2 dp gaps | whole tile |
| Group row | 60 high at least; picture 60 × 44, corner 9; line starts at 80 | whole row |
| Settings row | 52 high at least (54 on Profile), icon 20, gap 12, line starts at 44; box corner 16 | whole row |
| Sheet | corner 22 on top, margins 16 / 10 / 32; at most 80% high (Add 92%); choice row 48 high | |
| Big button | 48 high, corner 14 | |
| Bottom bar | 28 high mark (46 wide, corner 14; Add: yellow, corner 10, shadow), icon 20, line on top | cell 48 high at least |

Shapes in `StashistaShapes`: button 14, field 12, card 13, box 16, tile 16, chip 16, filter 8, sheet 22, addButton 10. `GridSpec` takes `itemsPerRow`; `compact` goes.
Wide windows: the adaptive grid gives more columns by itself; sheets are at most 480 dp wide; settings and forms at most 600.

### 2.4 Motion (`Motion.kt`)

| Moment | Value |
|---|---|
| Sheet and share card come in | 280 ms / 350 ms rise, 12 dp |
| Saved: the item drops into the tree | fall 550 ms; tree squeezes 500 ms from 420 ms; tick pops 300 ms from 780 ms |
| New item glows | 2,400 ms yellow ring, once |
| Switch | 150 ms |
| Toast | fades 200 ms; shown 2 s, or 6 s when it has a button |
| Refresh icon | one turn per 800 ms while work runs |
| Tab and page change | the existing 200 and 300 ms |

With reduced motion (phone or in-app switch) all of these become instant; the glow becomes a still ring for 2.4 s.

### 2.5 Files that change in `:core:designsystem`

`Color.kt` (one `Theva` light and dark pair; `Palette` goes), `CustomAccent.kt` (deleted), `Theme.kt` (`StashistaTheme(darkTheme, textScale, itemsPerRow, reduceMotion)`), `Type.kt`, `Dimens.kt`,
`Motion.kt`, `Icons.kt`, `res/font/*`, `assets/licences/*`, new `Logo.kt` (tree as a vector; also the drop animation's target), tests `ContrastTest` and one gallery screenshot per mode.
Icons are 24-unit line drawings, stroke 2, round ends. Needed: search, plus, heart, more, sort, down, right, back, close, check, home, grid, globe, bag, store, gear, refresh, play-circle ("unwatched"), clock, tag, share, trash,
person, phone (device), call, mail, pin, file, gift, clip (paste), undo, copy, bring, cloud, moon, text size, columns, shield, help, warning, tune, three dots across, cart, folder, history, lock, spark (AI).
App marks for YouTube, Instagram, Pinterest, Facebook, TikTok are the design's simple line icons, not the companies' logos; other apps get `globe`. Launcher icon: `theva-logo-final/android/res` (background, foreground and monochrome layers).

---

## 3. Where everything goes

**N** = the design has no such control; a new one is made in the nearest place, in the same style.

### 3.1 Tabs and top bar

| Now | In Theva |
|---|---|
| Tabs Home, Products, Websites, Folders, Settings | Home, Videos, **Add** (opens a sheet, is not a tab), Others, Shopping |
| Products tab | Shopping, and Home > Shopping |
| Websites tab | Others (type Websites), and Home > Others |
| Folders tab | **N** row "Folders" on the Profile page. Folder names also show as **tags** everywhere (3.8) |
| Settings tab | Gear in the top bar, row on Profile |
| Sync button, "Save waiting links" | Refresh in the top bar: saves what is waiting; on Shopping it also looks for missing prices |
| Progress banner "Processing 3/7", "n waiting", retry | **N** thin strip under the filters, same texts |
| Browser button on Home | **N** row "Browser" on Profile |

### 3.2 Home

| Now | In Theva |
|---|---|
| List button: All, Products, Websites, Social, each app, 12 folders | Switch Videos / Shopping / Others, source chips, tag filter |
| Sort Newest, Oldest, Title | Sort chip, per list as in the design |
| Sort by site | **N** fourth choice "Site A to Z" in Others |
| Search | Search field (rules in 5.2) |
| Select links | **N** three dots > More options > Select several |
| Add link | Add in the bottom bar |
| Empty, no result, error texts | Same places, Theva wording (4.11) |

### 3.3 Shopping, cart, orders

| Now | In Theva |
|---|---|
| Two-way price slider, reset | Price box in Shopping > All; "Clear all" resets it. Home has the four fixed price choices |
| Currency switch, "n in other currencies hidden" | **N** small currency chip in the price box, only with 2 or more currencies; note under the box |
| In stock, Sold out, Missing price | **N** filter "Stock" after "More tags" |
| Subfolders of Products | Type, Occasion, More tags |
| Sold out, discount, old price, "~" on the card | **N** in the price badge: "₹385 −23%", "~₹385", "Sold out"; the old price is struck through on the options sheet and, at 2 per row, on the badge |
| Add to cart on the card, "View cart" | **N** row on the three-dot sheet of products; toast with "View cart"; a card in the cart shows a small cart mark before the shop name |
| Cart button with count | **N** cart icon with a number in the top bar, only on Shopping and Home > Shopping; also a row on Profile |
| Orders | **N** row on Profile; button inside Cart as now |
| Cart and Orders pages (total, checkout, open shop, ordered date, remove) | Same functions, Theva rows and buttons |
| Refresh missing prices | Refresh in the top bar; also Settings > Tidy up |

### 3.4 Others (was Websites)

| Now | In Theva |
|---|---|
| Websites, articles, pages | Type Websites; first letter in the tile. A saved picture link shows its picture in the tile |
| Shop price range "₹99–₹15K" | **N** after the site name in the second line |
| Filter by shop price | **N** chip "Shop prices" beside Favourites, only for type Websites when ranges are known; opens a sheet with the slider |
| Search by site name only | Search covers name, tags, site (design rule replaces F15) |
| New: maps, phone numbers, emails, files | New kinds of saved things (5.1) |

### 3.5 Creators

| Now | In Theva |
|---|---|
| One creator list per app | Videos > Creator: one list for all apps; **N** chips above it: sort, App, Followers |
| Sort by followers, saved, name | **N** sort chip (Most saved first, as drawn) |
| Followers slider | **N** chip "Followers" opens a sheet with the slider |
| Followers in the row | **N** end of the second line: "8 videos on Pinterest · 1.2M followers" |
| Creator page: photo, counts, posts | Creator profile, picture 07; real photo when known, else initials |
| Followers per app, Open profile | **N** each app name under the title shows its count and opens the real profile. "More on …" opens the profile if known, else a search |
| Share profile | Share button |
| Same creator? join, separate, join by hand (P4-09) | **N** card under the buttons for the question; Join and Separate in a three-dot menu at the top right |
| Creator websites, add one (P4-09) | **N** line of chips under "You save: …", last chip "Add website" |
| "Social/…/Users" folder opens the list | Opens Videos > Creator with that app chosen |

### 3.6 The three-dot sheet (also press and hold)

Order: **Edit name and tags** · **Copy** (Others only) · Add to cart / Remove from cart (**N**, products only) · **Share** · **More options** (**N**) · **Remove from Theva**.

"More options" slides to a second page of the same sheet, all **N**: Mark as watched / not watched (or read) · Open in the web browser · Add to a collection · Move to folder · Add to other folders ·
Remove from <folder> · Send to AI · Move to Shopping / Move to Others · Read the page again (reprocess) · Refresh price · Mark as ordered / Remove from orders · Select several.
The existing rules for when each one shows (`LinkActions.kt`) do not change. "Edit title" is part of Edit.
Delete is now **Remove**: asks first (unless switched off), and can be undone from Recently removed.
Select several: the top bar becomes "3 selected" with Share, Tags, Folder, Collection, Cart, Remove, All, Close.

### 3.7 Profile page and Settings

Profile page (picture 16, without the account parts): card with picture, name, "On this phone" and Edit profile. Box 1 as drawn: Favourites (n), Not watched yet (n), Recently removed, Keep a copy of my links ("None made yet" or the date), Settings.
Box 2, **N**: Folders, My collections, Received collections, Cart (n), Orders, Browser.

| Settings (picture 18) | Holds | Extra rows, **N** |
|---|---|---|
| Your treasure | count per kind; tap for all numbers (links, folders, waiting, cart, orders) | |
| Easier to see | Language (from T6-15), Text size, Items in each row, Dark mode | "Same as the phone" switch above Dark mode (today's System choice); Less motion |
| Saving | How to save, Open Theva on, Video preferences | AI sorting; My details for forms; Tidy up |
| Keep your links safe | Keep a copy, Bring back a copy, Import or export links, Ask before removing, Recently removed | App lock; Hide in recent apps |
| Help and privacy | Get help, Your privacy ("and ads" returns with ads) | About: version, "Made by Kandregula Sharvin", licences, what's new, report a problem |
| Your account → "You" | Edit profile | |
| Delete | Delete all saved items | Choose what to delete (the Shred page) |

| Existing option | Place |
|---|---|
| AI: on/off, new links, Reels, keys (add, test, order, off, remove), model per job, use today | Settings > AI sorting; same page, new look. **The reserved slot sits on top of it** |
| Personal details for Fill | Settings > My details for forms |
| Browser history, open browser | Profile > Browser; History inside it, as now |
| Refresh missing prices, Re-check types, Process waiting now, how duplicates are found, clear pictures | Settings > Tidy up |
| Open links in their own app | Settings > Video preferences |
| Settings search (planned, never built) | **N** search icon at the right of the Settings title |
| Palette, accent, Girly, grid density | Dropped (question 4); density is now Items in each row |

Video preferences is not drawn. Build it from Settings rows: favourite apps (tick boxes; ticked apps come first among the source chips), first sorting for Videos, open videos in their own app.

### 3.8 Folders and tags

Theva has tags, the app has folders, and a link can already be in many folders. So **a tag is the name of a folder**; nothing moves in the database.
- The tags of a link are the last names of all its folders, main folder last. Folders the app makes for itself never show as tags: Social, Social/<app>, Reels, Users and Channels, Shopping, Shopping/Products, Websites, Websites/<site>, Maps, Phone numbers, Emails, Files.
- The same name in two places ("Social/Instagram/Reels/Food", "Websites/Food") is one tag.
- Adding tag "Food" puts the link in the folder "Food" of its own area; if there is none it is made, as an automatic folder that disappears when empty.
- Taking off a tag removes the link from that folder. If it was the main folder, the link goes back to the standard folder of its type.
- The Folders page keeps everything it has: tree, open and close all, empty folders, new, rename, move, delete with its two choices, search, sort, subfolder filter, price filter, breadcrumb, Tidy up, Send to AI.

---

## 4. Screens

Rules for all of them: one `ViewModel` and one state object per screen (PLAN 4.9); filter and sort off the main thread; choices survive process death. Each task adds **one light and one dark screenshot** of the filled screen and no other
picture tests. Before a task is done the builder looks once, by hand or in a throwaway test, at 360 dp width, 136% text and long text.

**States every list has:** *loading*: grey blocks in the real layout after 150 ms; *empty*: title, one sentence, at most one button; *no match*: "No matches", "Try another word." or "Clear some filters to see more.", with buttons like "7 found in Shopping";
*error*: "Your links could not be loaded." and Try again, other tabs keep working; *long text*: card title 3 lines then "…", names in rows wrap, page titles 1 line then "…"; *136% text*: heights grow, nothing has a fixed text height, the grid drops to 2 columns by itself, chips scroll sideways.

**TalkBack for all:** a card is one stop: "Name, YouTube, 1 minute 8 seconds, tags Food and Snack, favourite", with custom actions Open, Options, Favourite and one per tag. Chips say chosen or not; the count in a heading is announced politely when it changes; the switch is a tab group; pictures without meaning are skipped. Focus goes back to the button that opened a sheet.

### 4.1 Home (pictures 01, 02, 03, 19) — `:feature:home`
Top to bottom: header (scrolls away), search (stays), switch, source chips, sort and filter chips (stay), strip for waiting links, heading with count, "Prices are from the day you saved or last checked." (Shopping), list.
- Videos: All + the 5 drawn apps, then any other app that has items. Filters Unwatched, Short videos, Favourites. Sort Newest, Oldest, Longest, Shortest.
- Shopping: All + the 5 drawn shops, then the fullest 10 others. Price (Any, under 500, 1,000, 2,000, 2,000 and above), Favourites. Sort Newest, Oldest, Price up, Price down.
- Others: types. Favourites. Sort Newest, Oldest, Name, Site.
- Changing the switch clears filters and tag; each list remembers its source and sort. A tapped tag becomes a chip with an X beside Sort, clears the other filters and starts at the top; removing it returns to the old place.
- Unknown lengths come last under the line "Length unknown".
- Data: `links.observeAll()`, `creators.observeAll()`, `pipeline.state`, `pending.observeCount()`, `settings`. Empty: "Nothing saved yet", "In any app, tap Share and choose Theva.", button "How to save".

### 4.2 Videos: All, App, Tags (05, 08) — `:feature:videos`
Switch All, App, Creator, Tags. *All*: chips sort, App, Creator, Tags, Length, Unwatched, Short videos, Favourites; matching creators as chips while searching; grid. *App*: heading "Your video apps", tiles. *Tags*: "Most used tags", 8 tiles, then "More tags, A to Z" as chips with counts.
A tile or chip opens All with that one filter and its name as heading. Typing always goes to All and keeps the filters.
Data: as Home; groups from `ShelfQuery.groups`. Tile pictures: up to 4, side by side at their own shape, never cropped (`CoverStrip`).

### 4.3 Creators and creator profile (06, 07) — `:feature:videos`
*List*: chips (3.5), "Creators you save", "38 creators", rows; "Creator not known" last, with a person icon. *Profile*: title bar, round picture 86 with yellow ring, three numbers, name, apps, "You save: …", websites, two buttons, question card, round topics (60, cropped, up to 10, tap = filter), tabs All videos / Not watched / Favourites (stay on top), grid.
"Creator not known" has no buttons and explains how to add a name. Opening a creator refreshes old data without AI (I10). Data: `creators.observeAll`, `observeSavedCounts`, `observeSites`, `observeOpenMatches`, `creatorService.refreshSoon`.

### 4.4 Shopping (09, 10) — `:feature:products`
Switch All, Shop, Brand, Tags. *All*: chips sort, Shop, Type, Brand, Occasion, More tags, Stock, Favourites; price box; grid. *Filter sheet* (10): tick boxes, count per choice, chosen rows yellow with bold text and tick, button "Show 15 items" stays at the bottom.
*Price box*: "Price", "₹86 to ₹3,465", two handles, end labels, middle label only when it fits. Handles are 18 drawn, 48 touch; they never cross; volume keys and TalkBack move one step. The box hides with fewer than 3 stops. Products without a price show only while both handles rest at the ends.
Orders stay out of this list. Data: `links.observeProducts()`, `prices.state`, `links.observeCart()` for the number.

### 4.5 Others (11) — `:feature:websites`
Type chips, then Sort (each tap: Newest, Oldest, Name, Site), "Not read yet" (Websites only), Favourites, "Shop prices" (3.4). Rows: tile, name, second line, tags, button Open map / Open / Call / Email / Open, dots, heart. Opening marks a page as read. Call opens the dialler with the number, it never calls by itself.
Data: `links.observeAll()` filtered by `Shelves`, `sitePrices.observeAll()`; `prices.refreshShopRangesSoon` after 700 ms for visible shops, no AI (F18).

### 4.6 Add and Edit (12, 13, 14) — `:feature:add`
One sheet over any page; `:app` shows it. Steps in one state object: `Empty`, `Recognised`, `Unknown` ("What is this?"), `Several`, `Saved`, `Edit`.
- *Empty*: box with Paste (the clipboard is read only on tap), 7 types, the "Even faster: tap Share" note (opens How to save). The "Try one" chips are for the design preview only and are not built.
- *Recognised*: type with Change, picture, name; videos: creator; products: price and brand; places: address; phones: number; emails: address; tags (suggested ones ticked, "You can skip this", own tag up to 20 characters); "Save to Videos".
- The name comes from the link at once. If there is internet, `pipeline.peek` then fills **only fields the user has not touched**: name, picture, creator, price, brand. A small spinner sits on the picture; Save never waits for it.
- *Already saved*: "You already have this", See it. "Save again" updates the saved one (the app never stores a link twice).
- *Several*: up to 50 links, each can be left out, same tags. *Saved*: animation, "It is in your treasure", count, See it, Add another, Undo. While the page is still being read or there is no internet, the second line says "The picture and name come when the page is read." and See it appears when the link is in the list.
- Closing keeps what was typed until the app closes. *File*: system file picker. Keyboard: the button stays above it.
- *Edit*: same sheet without the box; "Save changes" is one write (`links.edit`). Data: `pipeline`, `links`, `TagHints`, `SmartInput`.

### 4.7 Share card (15) — `:app`
A see-through activity over the other app: logo, "Saved to Theva", name, tick, "Add a tag?" with up to 2 suggested and 2 common tags, "Done". "Done, back to my video" is used for video links. States: saving, saved, already saved ("You already have this"), no link found, failed. A tap outside or Back closes it; the link is already safe in the queue. More than 20 links in 10 s: the card asks once (C11, T6-12).
Tags tapped here are written through `pipeline.addExtras`. With app lock on, no name and no tags are shown.

### 4.8 Profile, Edit profile, first start, Favourites, Recently removed (16) — `:feature:you`
*Profile*: 3.7. *Edit profile*: name (3 to 20 letters, numbers, dot, underline: it is also the name on things you share), picture from the gallery, from a profile link, or drawn (avatar builder, already built). *First start*: same fields on one page with the tree logo, "Continue" and "Later". *Favourites*: grid with the three kinds under headings. *Recently removed*: rows with Bring back; **N** "Delete for ever" per row and "Empty" in the title bar, both ask.
Data: `settings`, `photos.clean`, `creatorService.fetchProfilePhoto`, `links.observeRemoved`, `restore`, `purgeRemoved`.

### 4.9 Settings and its pages (18) — `:feature:settings`
Rows as in 3.7. Choice rows open a sheet; Text size shows a sample line and stays open until Done. *Delete* (sheet): text, tick box "I understand my things will be gone", yellow "Keep my things", red outlined "Delete all n" that works only after the tick; then fingerprint or phone PIN (T6-10). Rows for things not built yet are not shown; each arrives with its task.
Pages: How to save (3 numbered steps), Get help, Your privacy (true texts only: what stays on the phone, what a page visit shows, what AI sends), Tidy up, AI sorting, My details for forms (protected from screenshots), Video preferences, About.

### 4.10 Kept pages in the new look
Folders, folder page, Cart, Orders, Browser, History, collections (T6-03), previews of received links and files (T6-03): same functions and view models. They use the page title bar, boxes with rows, cards, chips, sheets and buttons of 4.1 to 4.9. In the browser the Save button is the yellow one.

### 4.11 Words
Simple English, "you", no jargon: "link" stays, "canonical key", "classification", "stash", "vault" go. Theva in every visible text; the file ending `.stashista`, the scheme `stashista://` and the web address stay. No sample names in strings.

---

## 5. Data and contracts

`:core:model` is the only place two builders share. T5-01 writes these types and fakes first; the blocks move into PLAN section 4 in the same commit.

### 5.1 Database version 2 (one additive step)

```sql
ALTER TABLE links ADD COLUMN kind TEXT NOT NULL DEFAULT 'LINK';      -- LINK, MAP, PHONE, EMAIL, FILE
ALTER TABLE links ADD COLUMN detail TEXT NOT NULL DEFAULT '';        -- address, number, email, "PDF, 2 MB"
ALTER TABLE links ADD COLUMN favourite INTEGER NOT NULL DEFAULT 0;
ALTER TABLE links ADD COLUMN seen_at INTEGER;                        -- opened; NULL = not watched / not read
ALTER TABLE links ADD COLUMN duration_s INTEGER;                     -- NULL = length not known
ALTER TABLE links ADD COLUMN brand TEXT;
ALTER TABLE links ADD COLUMN creator_name TEXT;                      -- typed by the user; wins over creator_id
ALTER TABLE pending ADD COLUMN extras TEXT;                          -- JSON of SaveExtras
CREATE TABLE removed_links(
  id INTEGER PRIMARY KEY, canonical_key TEXT NOT NULL, link TEXT NOT NULL, profiles TEXT NOT NULL DEFAULT '[]', removed_at INTEGER NOT NULL);
CREATE INDEX idx_removed_at ON removed_links(removed_at);
```
- A fresh install runs version 1 and then this step, so both ways give the same schema text (`MigrationTest` compares it). `v1.db` is never changed; `v2.db` and `schema-v2.txt` are added and frozen at the phase check (T5-28).
- **Removed things are a separate table, not a mark on `links`.** Then no existing query, count or duplicate check can show a removed link by mistake, and the same address can be saved again. IDs are never reused, so Bring back puts the row in under its old ID with tags, cart, order and collections. If the address was saved again meanwhile, `LinkMerge.mergeDuplicates` joins the two into the newer saved row's ID.
- Old links start as not favourite and not watched.
- Settings need no column (they are name and value): `items_per_row` (3), `start_tab`, `ask_before_removing` (true), `video_apps`, `video_sort`, `language`. `themeMode` stays. `style`, `palette_id`, `accent` and `grid_density` are no longer read or written; stored values are left alone.
- Things that are not web links: `url` is `tel:`, `mailto:`, `geo:0,0?q=` or `kept:<random id>` (not `file:`, which stays refused everywhere); `canonical_key` is `tel:` + digits (a leading 0 or 91 is dropped when 10 digits remain), `mailto:` + lower-case address, `geo:` + lower-case text with single spaces, `kept:` + SHA-256. `category` is WEBSITE, the folder is Maps, Phone numbers, Emails or Files.
  **They are never fetched, never sent to AI, never opened in the browser**: every such path checks `kind == LINK` and `UrlSafety` keeps refusing these schemes. A Google Maps web link is kind MAP with its https address and goes through the normal pipeline.

### 5.2 Types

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
// SaveRequest gains: extras = SaveExtras().  SaveResult gains: data class Saved(val linkId: Long).
data class LinkPeek(val title: String?, val imageUrl: String?, val creatorName: String?, val price: String?, val brand: String?, val durationSec: Int?)
data class ItemDraft(val kind: LinkKind, val title: String, val detail: String, val tags: List<String>, val fileSource: String? = null)   // content:// for FILE
interface SavePipeline {                                            // added members
    suspend fun peek(url: String): Outcome<LinkPeek>                // user asked; GuardedHttp, one page, at most 10 s; kept 10 min so the worker does not read it again
    suspend fun addExtras(url: String, since: Long, extras: SaveExtras): Boolean   // waiting row, or the link created at or after since
    suspend fun saveItem(draft: ItemDraft): SaveResult              // phone, email, place, file: Saved or AlreadySaved, no queue
}
interface LinkOpener { fun openItem(link: LinkItem): Outcome<Unit> }   // added: page, map, dialler (ACTION_DIAL), email (SENDTO), file
interface FileKeeper {                                              // :core:data; files in filesDir/saved_files/<random>
    suspend fun keep(source: String): Outcome<KeptFile>             // TOO_LARGE above 25 MB, counted while copying
    suspend fun delete(id: String)                                  // called by purgeRemoved, after commit
}
data class KeptFile(val id: String, val name: String, val mime: String, val size: Long, val sha256: String)
```
`links.save(link, finishedPendingId, …)` reads `pending.extras` **inside its own transaction**, just before it deletes the row, so a tag tapped while the page is being read cannot be lost. Tags chosen while saving have source USER but do not set `userSorted`: AI may still add to such a link.
`seenAt` merges as the later time; `favourite`, `brand`, `creatorName` and `detail` join `LinkMerge.threeWay` (a value changed meanwhile wins); joining duplicates keeps a favourite.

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
- Inside one filter any choice may match; different filters must all match; a choice's count ignores its own filter. Search looks in name, description, tags, app, shop or site, brand, creator, address and number.
- Short video: under 2 minutes, an Instagram link, or a YouTube Shorts link. Length groups: under 1 minute, 1 to 5, 5 to 20, over 20, not known.
- Brand: typed or read from the page (JSON-LD `brand`, `product:brand`), else the longest brand already in the library that the name starts with, else "Brand not known". No brand list in the app.
- `TagHints` takes over the keyword table of `FolderSimilarity.ruleTopics` and adds product types and occasions; the domain rule calls it, so new products also get such tags without AI. Limit stays 2 per link; words are general ones, written by us.
- `LinkMatcher` and `StepRange` stay for Folders, followers and shop prices until T5-27 removes what nobody uses.

### 5.3 Navigation, shared UI logic, modules

```kotlin
enum class MainTab { HOME, VIDEOS, OTHERS, SHOPPING }
interface AppNavigator {   // openCreators(platform) and openCreator(id) stay and go to :feature:videos; added:
    fun openAdd(text: String? = null); fun editItem(id: Long); fun openShelf(shelf: Shelf, filter: ShelfFilter? = null, glowId: Long? = null)
    fun openProfilePage(); fun openFavourites(); fun openRemoved(); fun openHowToSave()
}
```
- Modules: new `:feature:videos`, `:feature:add`, `:feature:you`; the empty `:feature:onboarding` is deleted. `:feature:products` is Shopping and `:feature:websites` is Others (module names stay). Rule unchanged: features never depend on features.
- `:core:ui` `ShelfHolder(services, shelf, saved: SavedStateHandle, scope)` owns a `ShelfFilter`, gives `StateFlow<Load<ShelfList>>` and choices, and saves itself. Home (three of them), Videos, Shopping and Others use it, so filter code exists once.
- `:core:ui` `ItemMenuHost` runs every action of 3.6 through `LocalAppServices`, with toasts and Undo. It replaces the same code now copied in five view models. Writes run in a scope that outlives the screen.
- Every `:core:ui` and feature task puts its texts in its own `strings_<name>.xml`, so parallel tasks never edit the same file.

### 5.4 Risks

| Risk | Guard |
|---|---|
| **Data loss** in the version 2 step or in Remove | Additive only; `MigrationTest` with the frozen `v1.db`; update test over the signed 1.1.0; remove and bring back in one transaction each |
| **Lost updates**: tags tapped during saving, edit during a page read | Extras read inside the save transaction; `edit` is one transaction; three-way merge covers the new fields |
| **Main thread** | Shelf queries on `Default`, file copy on IO; measured again with 5,000 links (T6-19) |
| **Module coupling**: four parallel `:core:ui` tasks | Own package and string file each; no shared file |
| **Untrusted input**: share card, pasted text, files, new schemes | Same parser and `UrlSafety`; text capped at 10,000 characters; `kind` check before any fetch; opus builds or reviews |
| **Testers before backup exists** | The Phase 5 app has no backup yet. Give it to testers only after Phase 6, or tell them so |

---

## 6. Tasks

Builders: **opus** = the second Opus agent, **sonnet**, **haiku**; "+review" = the supervising Opus reads the change before merge. Branches `task/T5-xx` from `phase/5`, merged into `phase/5`; one merge into `develop` at the end of the phase. Tests: only what is listed, plus the two screenshots per
screen (S). When a screen is replaced, its old screen tests and pictures are deleted with it; tests of logic that survives stay. Every task also runs `checkModuleRules` and its module's tests, and updates its PARITY rows.

### 6.1 Phase 5: Theva look and every screen

**Wave 1: base** (T5-01 and T5-02 first, together; the rest of the wave after T5-01)

| ID | Module, files | Work | Needs | Builder | Tests |
|---|---|---|---|---|---|
| T5-01 | core:model, fakes | All types of 5.2 and 5.3, `AppSettings` changes, `LinkMerge` for the new fields, PLAN section 4. New interface members get a default body and old enum values, settings and tabs stay until T5-27, so every module still compiles; it may touch other modules only to add a missing `when` branch | – | opus | `LinkMergeTest` new fields |
| T5-02 | build-logic, settings.gradle, 3 new modules | Modules of 5.3 with empty graphs, `ModuleRules` | – | haiku | `ModuleRulesTest` |
| T5-03 | core:designsystem | Section 2, and the one `StashistaTheme(…)` call in `StashistaApp.kt`. Old field names stay so old screens compile | – | sonnet | `ContrastTest`; gallery S |
| T5-04 | app/res | Name, launcher icon, splash, window colours, share labels | – | haiku | build |
| T5-05a | core:model `shelf/ShelfQuery`, `WordSearch`, `Shelves` | Pure rules of 5.2 | T5-01 | sonnet | `ShelfQueryTest`, `WordSearchTest` (tables from the design's rules) |
| T5-05b | core:model `shelf/TagNames`, `TagHints`, `SmartInput` | Pure rules of 5.2, 3.8, detection order | T5-01 | sonnet | `TagNamesTest`, `SmartInputTest` |
| T5-06 | core:data | Version 2, new repository members, removed links, `FileKeeper`, extras inside `save`, settings | T5-01, T5-05b | opus | `MigrationTest`, `RemovedLinksTest`, `SaveExtrasTest` (tag during save), `LinkEditTest` |
| T5-07 | core:domain | `peek`, `addExtras`, `saveItem`, `cancel` (was P4-11a), length and brand from pages, map links, `openItem`, hints from `TagHints`, kind check on every fetch and AI path | T5-05b | sonnet +review | `PeekTest`, `UndoTest`, `NonLinkNeverFetchedTest` |
| T5-08 | core:security | `PhotoSanitizer` (was P4-04, PHASE4_DESIGN 7; HEIC on Android 9+) | – | opus | as there, both parts |
| T5-29 | core:ai; then `PriceRefresher`, `AiQueueWorker` in core:domain | Pacing, section 7 | T5-07 for the domain half | sonnet +review | `PacingTest` |

**Wave 2: shared parts**, all in `:core:ui`, four builders at once, after T5-01 and T5-03

| ID | Files | Work | Needs | Builder | Tests |
|---|---|---|---|---|---|
| T5-09 | `shell/` | Header, search, switch, chips, heading, title bar, bottom bar, sheet, buttons, text field, rows and boxes, toast, empty and error, waiting strip | T5-03 | sonnet | S of one gallery |
| T5-10 | `cards/` | `MediaCard`, `OtherRow`, `GroupTile` with `CoverStrip`, `GroupRow`, topic circle, grid, glow, card as one TalkBack stop. No ad space (question 2) | T5-03 | sonnet | `MediaCardTest` (actions, badge texts); S |
| T5-11 | `filter/` | Sort sheet, filter sheet, price box, slider sheet for followers and shop prices | T5-05a | sonnet | `PriceBoxTest` (never cross, TalkBack step); S of the sheet |
| T5-12 | `menu/` and existing dialogs | `ItemMenuHost`, options sheet, remove question, selection bar; folder, picker, share and collection dialogs in the new look | T5-05b | sonnet | `ItemMenuTest` (which rows for which item) |
| T5-13 | `shelf/` | `ShelfHolder` | T5-05a | sonnet | `ShelfHolderTest` (state restored) |

**Wave 3: screens**, all at once, one module each, after wave 2, against `FakeAppServices`

| ID | Module | Work | Needs beyond wave 2 | Builder | Tests |
|---|---|---|---|---|---|
| T5-14 | feature:home | 4.1 | – | sonnet | tag chip returns to the old place; 3 × S |
| T5-15 | feature:videos `all/`, graph | 4.2 | – | sonnet | S for All and Tags |
| T5-16 | feature:videos `creator/` | 4.3 without join and websites (T6-04); logic copied from feature:folders | – | sonnet | `CreatorListTest` (order, followers); 2 × S |
| T5-17 | feature:products | 4.4 | – | sonnet | S; badge number |
| T5-18 | feature:websites | 4.5 | – | sonnet | S; opening marks as read |
| T5-19 | feature:add | 4.6 | – | sonnet +review | `AddStateTest` (peek never overwrites typed text; several; already saved); S for 12, 13, 14 |
| T5-20 | feature:you | 4.8 (takes over P4-07) | – | sonnet | `UsernameTest`; bring back; 2 × S |
| T5-21 | feature:settings | 4.9 rows that work now; AI, details, Tidy up, Video preferences, How to save, Help, Privacy | – | sonnet | existing AI and details logic tests; 2 × S |
| T5-22 | feature:folders | New look; creators code removed; question before Organize (P4-13c) | T5-16 | sonnet | question shown before any call; S |
| T5-23 | feature:cart | New look, same logic | – | haiku | existing logic tests; S |
| T5-24 | feature:browser | New look, same logic; hide Fill values from screenshots; check that short messages stay visible | – | sonnet | existing safety tests; S |

**Wave 4: joining it**

| ID | Module | Work | Needs | Builder | Tests |
|---|---|---|---|---|---|
| T5-25 | app | Tabs, routes, Add and Edit over any page, start page, text size, real services, "made by a newer version" message (was P5-10), first start | wave 3, T5-06 to T5-08 | sonnet +review | `NavigationTest`, `DatabaseTooNewScreenTest` |
| T5-26 | app | Share card activity 4.7: takes the `SEND text/plain` filter from `MainActivity`; second exported activity, so SECURITY_PLAN 7 and `ManifestSecurityTest` change with it; no recents entry, no result, no received Intent started | T5-25 | opus | `ManifestSecurityTest`, `ShareCardTest` |
| T5-27 | all | Old look removed: unused components, old tabs and settings fields, `AddLinkDialog`, `LinkMatcher` scopes, palettes, Figtree; every visible "Stashista" checked; `design/DESIGN.md` points here | T5-25 | haiku | whole build; `grep` list |
| T5-30 | core:ai, settings | **RESERVED: shared AI key.** Not planned here | user's decision | – | – |
| T5-28 | all | Phase check: all 19 pictures side by side with the emulator; `v2.db` frozen; signed 1.2.0 (code 4) over 1.1.0 keeps links; PARITY, PROGRESS; then the one merge | all | supervisor | full build |

Longest chain: T5-01 → T5-05b → T5-06 → T5-25 → T5-26 → T5-28. Up to 9 builders in wave 3 without a shared file (T5-22 starts after T5-16).

### 6.2 Phase 6: share, protect, release

| ID | Module | Work | Needs | Builder | Tests |
|---|---|---|---|---|---|
| T6-01 | core:share | Link payload (P4-02) | – | opus | as PHASE4_DESIGN 5.4 |
| T6-02 | core:share | `.stashista` files, staging, planner (P4-03). Things that are not web links are left out and counted | T6-01 | opus | as PHASE4_DESIGN 6 |
| T6-03 | feature:profiles | Collections, share page, link and file previews (P4-08) in Theva look | T6-02 | sonnet +review | `PreviewLoadsNothingTest`, `ImportPreviewTest`; 3 × S |
| T6-04 | feature:videos, then feature:folders | Join, separate, "Same creator?", creator websites; Folders menu: Share all, New collection, My and Received collections (P4-09) | – | sonnet | question answered once |
| T6-05 | web repo | Link page in Theva look, `assetlinks.json` (P4-10) | T6-01 | opus | golden file in the browser |
| T6-06 | core:domain | AI gives creator and shop range (P4-13b) | – | sonnet +review | as PHASE4_DESIGN 15 |
| T6-07 | core:model | Names strip hidden characters in every folder source (P3-03 follow-up); look-alike hosts decided | – | haiku | `FolderNormalizerTest` |
| T6-08 | core:data | `BackupContent` for every table and version 2 column, removed links too; write gate; `ShredTarget` (P5-01) | – | sonnet +review | `BackupContentTest`, `BackupMergeTest` |
| T6-09 | core:security | `BackupService` (P5-02) | T6-08 | opus | SECURITY_PLAN 11, phase 5 rows |
| T6-10 | core:security | `ShredService`; "Links and folders" also deletes removed links and kept files (P5-03) | T6-09 | opus | `ShredSelectedTest`, `ShredCrashResumeTest`, `ShredKeystoreTest` |
| T6-11 | feature:settings | Keep a copy, Bring back, Delete, Choose what to delete, App lock, Hide in recents, About, search, last-copy date on Profile (P5-06) | T6-09, T6-10 | sonnet | `BackupScreenTest`, `ShredScreenTest`; 2 × S |
| T6-12 | app | Own links and files in, FileProvider, WhatsApp and other apps out, flood question with extras kept in the waiting queue, Undo for Open with, PDF and picture shares into Files (P4-11) | T6-02, T6-03 | opus | `IncomingIntentParserTest`, `FloodGateTest`, `ManifestSecurityTest`, `ShareSenderTest` |
| T6-13 | app | App lock on every activity and the share card, hide in recents, shred of WebView, pictures and workers (P5-07) | T6-10, T6-12 | opus | `AppLockCoversEveryActivityTest`, `LockedShareHidesTitleTest`, `ShredWebViewTest` |
| T6-14 | core:share, then settings row | Import or export links as a plain bookmarks file (HTML) or table (CSV): name, address, tags. At most 5 MB and 5,000 links in; goes through the normal pipeline; warns that the file is not protected; formulas in CSV are made harmless | T6-02 | sonnet +review | `PlainLinksTest` (hostile file, round trip) |
| T6-15 | all `values-hi`, `values-mr`; app | Hindi and Marathi, language row and switch (Android 8 and newer) | T6-03, T6-11, T6-14 | haiku texts, sonnet switch | same text names and placeholders in all languages |
| T6-16 | core:ui | Folder icon by name, 22 word groups, line icons (P5-09) | – | haiku | `FolderIconTest` |
| T6-17 | docs, small tests | Every PARITY row checked by someone who did not build it; missing small tests named there (P6-01) | T6-01 to T6-16 | sonnet | no `todo` left |
| T6-18 | all | Security review; Fill in an isolated script world (`androidx.webkit`) (P6-02) | T6-13 | opus | `ReleaseApkScanTest` |
| T6-19 | app | Speed with 5,000 links, 20,000-link file, picture memory, start time (P6-03) | T6-13 | sonnet | numbers in PROGRESS |
| T6-20 | core:ui, features | TalkBack walk, 200% text, landscape, tablet, reduced motion (P6-04, F20) | T6-15 | sonnet | hand list |
| T6-21 | docs | Privacy policy, Play answers, permissions, what's new (P6-05) | T6-18 | haiku | Play policy check |
| T6-22 | all | Authorship line (P6-07) | T6-18 | haiku | only first lines change |
| T6-23 | – | Real-phone list, PLAN section 11 (P6-06) | user, phone | supervisor | filled-in list |
| T6-24 | all | Phase check, signed APK, update test from 1.2.0, GitHub release (P6-08, with P4-12 and P5-08) | all, user's OK | supervisor, haiku for GitHub | installs and updates |

At once from the start: T6-01, T6-04, T6-06, T6-07, T6-08, T6-16. Then T6-02 with T6-05 and T6-09; then T6-03, T6-10, T6-14; then T6-11 and T6-12; then T6-13, T6-15; the rest in order.
P5-04 (Girly, palettes) and the Girly half of P5-05 and P5-09 are dropped if question 4 is answered yes. If not, add one task in `:core:designsystem` with a second colour pair and one row under Easier to see.

---

## 7. Groq limits: corrected fact

Groq's free limits, as given by the project lead from Groq's rate-limit page: **10 requests a minute, 100 requests a day, 8,000 tokens a minute, 200,000 tokens a day**, for each model, counted per organisation, not per key. Our notes said "100 requests a minute". The live test had printed the header
`x-ratelimit-limit-requests: 100` without a period, and we read it as per minute.

What it means: at most 100 batches a day per model. 20 links use about 5,200 tokens, so one batch a minute and about 38 full batches (770 links) a day on one model; single links use far more of the 100 requests.

| Code in or used by `:core:ai` | What it assumed | Effect |
|---|---|---|
| `DefaultAiJobs.ask` / `count` | Nothing limits requests per minute; every send is counted, also one that is refused with 429 | Refused requests use up the daily 100 |
| `DefaultAiJobs.count`, `AppSettings.aiDailyLimit = 100` | One counter for all models | Safe but too strict: the limit is per model |
| `AiQueueWorker.drain` (core:domain) | Sends the next batch at once | The second batch in a minute exceeds 8,000 tokens and is refused |
| `PriceRefresher.run` (core:domain) | One AI request per product, 700 ms apart | Can go over 10 a minute, and uses the whole day's 100 with 100 products |
| `GroqProvider.resetSeconds` | With no `retry-after`, takes the sooner reset | Right for tokens; when the daily count is used up it already takes the request reset |
| `GroqLiveTest` | 15 s pause "so batches do not share a minute" | Too short; must be 60 s |

**T5-29 (`:core:ai`, then two domain classes and the live test).** Before a send, `DefaultAiJobs` asks a small in-memory `Pace` per model: at most 9 sends and 7,500 estimated tokens in any 60 s (characters / 3 plus the answer limit, corrected by the real number afterwards). If it must wait, `run` returns `AiStop.Resting(until)` without counting a request; callers already handle that.
Count per model and day through the existing store: `tryUseRequest(day, "groq/<model>", 100)`; the user's own daily limit stays as a second, total counter. A 429 gives the count back only if `retry-after` is 60 s or less. Prices go through AI in groups of up to 5 products per request and stop at `Resting`. No database change.
Numbers live in one object, `GroqLimits`, so the reserved slot can change them.

---

## 8. What cannot be built exactly as drawn

1. **Log in, Saved online, ads, Delete my account**: not real yet, so not shown (questions 1 and 2).
2. **48 dp touch on everything**: the drawn chip rows are 41 to 44 dp apart. Drawn sizes stay; rows move 4 to 7 dp further apart. Tags on a card can only be 24 dp high and the dots and heart 44 dp in a 3-column card; TalkBack gets them as actions, and 2 per row gives more room.
3. **Length of a video**: read from the page when the site gives it (YouTube mostly). Others show no length and fall under "Length not known".
4. **Name, picture, creator, price at once in Add**: some sites refuse to be read; then the person types them. Earlier decision: the app does not pretend to be another service.
5. **Creator photos**: shown only when the site allows reading them; else initials, as drawn.
6. **"Not watched"**: the app knows only that you opened a video from Theva, not that you watched it.
7. **"Save again"** for a link you already have updates it; the app never keeps the same link twice.
8. **The saved moment without internet**: the link is safe, but its picture and name come later.
