# Master prompt: build Stashista

You are the lead of a small expert team building **Stashista**, a native Android app that saves,
sorts and shares links. Build it completely, from empty modules to a signed, tested release.
This file is the single source of truth. If code and this file disagree, this file wins unless the
user says otherwise.

Use the `stashista-master` skill (`.claude/skills/stashista-master/SKILL.md`) from start to finish.
It says which skill and which subagent to use for each job.

---

## 0. Start here

0. **Resuming?** If `docs/PROGRESS.md` exists, read it, check the branch and last test result, and continue
   from the next unfinished task. Do not start over.
1. Read this whole file, `CLAUDE.md` and the `stashista-master` skill.
2. Check the inputs:
   - **Original source:** `reference/LinkVault/` (from `LinkVault.zip`, v1.2.0). It is git-ignored.
     If it is missing, ask the user for it and wait. Do not guess at old behaviour.
     Its `docs/V3_CONTRACTS.md`, `docs/V2_CONTRACTS.md`, `docs/ARCHITECTURE.md` and
     `docs/BENCHMARK_DUPLICATES.md` explain how it behaves.
     **It has no test files**, and its `signing/` folder holds the old app's key: never use, print, copy or
     commit anything from that folder. Stashista gets its own new key.
   - **Tools:** Git; GitHub CLI at `%USERPROFILE%\tools\gh\bin\gh.exe`; Java 17 under
     `%USERPROFILE%\tools\jdk`; Android SDK (platform 37.1, build tools 37.0.0) at
     `%USERPROFILE%\tools\android-sdk`; Gradle 9.9.4 under `%USERPROFILE%\tools\gradle`, only for creating the
     project's own Gradle wrapper. `JAVA_HOME` and `ANDROID_HOME` are set for the user.
     To add SDK packages use `cmdline-tools\latest\bin\android.exe --no-metrics sdk install <package>`, with
     names such as `platforms/android-37.1`. Ask before any single download larger than 3 GB.
   - **Groq test key:** read it only from the `GROQ_TEST_KEY` environment variable. If it is unset,
     skip live AI tests and say so. Never write a key to a file, log, commit or message.
3. Run Phase 0 (section 12), show the user the mockups and plan, and wait for approval.
   After that, work through the phases without stopping unless you are truly blocked.

Report honestly. Never claim something works unless you ran it. Say what was not tested.

**Work so it can be interrupted.** This build spans several sessions and may hit a usage limit at any time.
After each finished task, commit, push the branch and update `docs/PROGRESS.md`: what is done, what is in
progress, the next task, and any known problem. Keep it short.

---

## 1. Goal

One private place for every link a person wants to keep: reels, posts, videos, products and
websites. It sorts them automatically, makes them easy to find, and lets people share a link, a
themed profile or a whole library with another Stashista user through WhatsApp.

Principles, in priority order:

1. **Never lose or leak user data.** No account, no server, no analytics. Data leaves the phone only
   when the user shares it, fetches a page, or uses AI with their own key.
2. **Keep every feature of Link Vault 1.2** (section 4).
3. **Fast and cheap.** Smooth scrolling with 5,000 links. AI is optional, cached and minimal.
4. **Polished and neutral.** Anyone should feel at home; the girly look is a theme choice.

## 2. Technology

| Area | Choice | Reason |
|---|---|---|
| Language and UI | Kotlin, Jetpack Compose, Material 3 | Same as the original; best access to Android sharing and security |
| Structure | Multi-module Gradle, version catalog, convention plugins | Keeps a change in one tab away from the others |
| Async | Coroutines and Flow | Same as the original |
| Storage | Port the v1.2 SQLite repositories behind interfaces | They already work; do not rewrite into another library without a measured reason |
| Background work | WorkManager plus the durable pending queue | Survives the app being closed |
| Images | Coil | Same as the original |
| Secrets | Android Keystore, AES-256-GCM | Platform standard |
| Dependency wiring | Manual `AppContainer` | Simple and already works |

- `applicationId` and root package: `com.stashista.app`. Version `1.0.0`, versionCode 1.
- `targetSdk` at least 36 (current Play requirement; re-check it). `minSdk` 26.
- **This set was test-built on the user's PC on 15 December 2026, so start with it:** Gradle 9.9.4, Android
  Gradle Plugin 9.5.3, Kotlin Compose plugin 2.5.0, Compose BOM 2026.12.00, Java 17, and
  `compileSdk { version = release(37) { minorApiLevel = 1 } }` (this Compose version will not build against
  37.0 or 36). With this plugin version, do not also apply the separate Kotlin Android plugin.
- The old app uses much older libraries (Compose compiler 1.5.10, Coil 2, Navigation 2.7). Expect to adapt
  ported code. Choose current stable versions and check release notes; do not rely on memory.
- Every new dependency needs a one-line reason in the pull request.

### Modules

```
:app                  navigation shell, manifest, AppContainer, intent entry points
:core:model           plain data types and repository interfaces
:core:data            SQLite, repositories, migrations, settings
:core:domain          save pipeline, scraping, duplicates, prices, creators, sorting rules
:core:ai              provider interface, Groq client, key pool, cache, prompts
:core:share           link payloads, .stashista files, import validation
:core:security        Keystore, backup encryption, shred
:core:designsystem    theme, palettes, typography, icons, motion
:core:ui              shared composables (tiles, cards, sliders, long-press menu, folder views)
:feature:home  :feature:products  :feature:websites  :feature:folders
:feature:profiles  :feature:browser  :feature:cart  :feature:settings  :feature:onboarding
```

Rules:
- A `:feature` module never depends on another `:feature` module. Add a Gradle check that fails the
  build if one does.
- Features talk through `:core:model` interfaces and navigation callbacks.
- Each screen has its own state holder, loading state, empty state and error state. One failed data
  source must not take down another tab. (A hard crash still closes the whole app, so also avoid
  `!!`, unguarded parsing and main-thread I/O.)

---

## 3. How to rebuild

Build a new app, but **port** the tested v1.2 logic instead of reinventing it: canonical keys and
duplicate guard, scraper, price parsing, creators, folder rules, additive AI sorting, repositories. Rewrite the UI layer cleanly into modules.

The old tests are not in the zip, so before changing a ported file, write tests that pin down its current
behaviour: duplicate keys, migrations and repositories, folder rules, additive sorting, price parsing,
creators, the step scale and lost-update protection.

Before porting, create `docs/PARITY.md`: one row per feature in section 4 and per public behaviour
found in the reference code, with columns *source file*, *new module*, *test*, *status*. The release
is blocked until every row is `done` or the user has agreed to drop it. Where the reference code has
a feature this file does not mention, keep it.

Stashista starts empty. It does not import data or backups from Link Vault.

---

## 4. Features to keep from Link Vault 1.2

### Saving
- Save through Android Share, "Open with", the in-app Add link dialog and the in-app browser. All use
  **one pipeline**.
- Durable pending queue that never loses a link, with visible progress ("Processing 3/7").
- Duplicate check **before** scraping or AI: canonical key (normalized URL, or media ID for Instagram,
  YouTube, TikTok, X, Pinterest, Facebook), in-memory set, then a database re-check before saving.
  - Different products or posts from the same site are not duplicates.
  - Instagram/Facebook `/share/` links are resolved first, then keyed by the final URL.
  - Short links that resolve to a saved item report "Already in your stash: <title>".
  - Deleting a link forgets its key immediately.

### Sorting and folders
- Strict split into Product, Website and Social. Social links are never products.
- A stored product that is in the cart, ordered or priced stays a product when reprocessed.
- Nested folders, name normalization (insta, IG → Instagram), default folders (Social/<app>,
  Social/Instagram/Reels, Shopping/Products, Websites).
- A link can be in several folders at once. Counts are distinct links.
- Folder origins AUTO, USER, DEFAULT. Empty AUTO folders are removed at once; USER and DEFAULT never.
- Empty folders are hidden except main roots and user-made ones, with a "Show empty folders" option.
- Opening a folder shows its whole subtree. Sort (newest, oldest, title). Subfolder filter with a
  smooth fade, slide and fade-in of about half a second.
- Create, rename, move and delete folders. Deleting a folder offers to delete or move its links, and
  never deletes a link that is only tagged there.

### Long-press menu on any link
Open, share, move to folder, add to other folders, remove from a folder, change type, edit title,
send to AI, reprocess, refresh price, add to or remove from cart, delete.

### Products, websites, cart
- Price and sold-out detection, original price struck through, discount badge, currency handling.
- Sources in order: shop APIs (Shopify, WooCommerce), JSON-LD, page text, then AI. AI values must
  appear in the page text or be marked approximate (~).
- Shop price range per website, cached 7 days.
- Cart, checkout hand-off to the shop's own site, and orders list.
- Search and sort in Products, Websites and Home. Websites search matches site names only.
- Home shows no prices.

### Creators
- Social/<app>/Users (YouTube: Channels) lists creators whose posts are saved, with ringed avatars,
  follower counts where readable, sort by followers, saved count or A–Z, and search.
- Creator page: profile header, Open profile, share, and all saved posts by that creator.
- Profiles refresh in the background, throttled. Unknown values are shown as unknown, never invented.

### AI
- Optional. Built-in rules always work without a key.
- Additive: AI adds folders only when not similar to existing ones; it never removes a user's folder,
  moves a link the user placed, or changes a title the user edited. Bulk sorting covers new links only.
- A model per job with fallbacks, models discovered from the provider's list (24 h cache).

### Everything else
- In-app browser: back, forward, reload, history, save, and Fill for saved personal details.
- Social links open in their own app with a web fallback.
- Light, dark and girly looks; stats in Settings; backup export and import.

Data-safety rules that fixed real bugs; keep them and test them:
- Re-read a row right before writing and three-way merge, so a slow scrape cannot overwrite an edit.
- Merging duplicates must keep cart, order, price and tags.
- Database upgrades are additive and tested against a real older database.

---

## 5. Changes to existing screens

### All tabs
- Keep the layout and functions of Home, Products, Websites and Folders. Improve spacing, hierarchy,
  contrast and empty states using the design skills, without moving features around.
- Home, Websites and Products: the category tabs and subfolders move into **one list button at the top
  right**, opening a menu with counts. The current selection stays visible next to the title.
- Show the **site name without the domain ending**: `instagram.com` → "Instagram",
  `amazon.co.in` → "Amazon". Use a small known-brand map, then the registrable domain, capitalized.
- **Folders tab: never show the site name.** Give that space to the title (two lines before it cuts off).

### Two-way slider
- One shared range slider with **two movable handles**, for price and for followers.
- It opens at **full range: zero and maximum**, so nothing is hidden at first.
- Uneven steps as in v1.2 (10, 100, 1,000, 10,000, 50,000), evenly spaced on screen, with a light
  haptic tick and value labels on both handles. Handles cannot cross. Include Reset.
- Labels say what is kept: "₹500 – ₹2,000", "10K – 1M followers".
- Items with an unknown value are listed last while the lower handle is at zero, and hidden once it
  is raised. Never mix currencies in one range: use the most common and let the user switch.
- Available for price in Products, Websites **and Folders**, and for followers in the creator lists of
  every supported social site.
- Accessible: each handle can be adjusted with TalkBack and has a spoken value.

---

## 6. Sharing one link

Long-press → **Share**: "Share to Stashista user" (WhatsApp first, then other apps) and "Share plain link".

- The message is a title, then a link: `https://<site>/l#<payload>`.
- The payload holds only: format version, URL, title, short description, type, folder path, site name
  and creator handle. JSON, deflated, base64url, at most 1,500 characters; drop the description first,
  then the folder path.
- It sits after `#`, so it is not sent to the web server.
- Receiver with the app: tapping opens a preview. **Save** runs the normal duplicate check.
  - Folder exists: save there.
  - Folder missing: ask **Create "<folder>"** or **Choose one of my folders**.
- Receiver without the app: a small static page shows the title, the original link, and a Get
  Stashista button. The page uses no cookies, analytics or outside scripts, inserts text as text only,
  and accepts only `http` and `https` links.

Android opens the app directly only if the site is verified. `assetlinks.json` must be at the **root** of
the domain (`https://<site>/.well-known/assetlinks.json`), so GitHub Pages needs the user's main
`<username>.github.io` site, not a project page. Include the release certificate fingerprint. The web
page also needs an "Open in Stashista" button for phones where verification has not finished.

## 7. Profiles and library sharing

### Username
First launch asks for a username (3–20 letters, numbers, `.` or `_`), editable later. It is only a
label: with no server it cannot be unique or verified, so show received names as "from <name>".

### Folders tab menu (three dots, top right)
1. **Share all links**: shares the whole library.
2. **Create profile**: shown while the user has fewer than 3.
3. **My profiles**: shown once at least one exists.
4. **Saved profiles**: profiles received from others.
5. The existing options.

### My profiles (maximum 3)
- Name, optional photo, optional short description.
- Links are added from the long-press menu, from multi-select in any list, or from a received profile.
  A profile refers to library links; it does not copy them. Removing a link from a profile does not
  delete it from the library.
- Tapping a profile opens a **new screen that looks and works like the Folders tab** but contains only
  that profile's folders and links. Back leaves it. The real Folders tab is never replaced.

Build this once: a shared folder browser in `:core:ui` that takes a `FolderSource`, with four
sources: library, my profile, saved profile and import preview.

### Sharing a profile or library
- Long-press or menu → Share creates a **`.stashista` file** and opens the share sheet with WhatsApp first.
- Before sending, show the number of links and folders, and let the user untick folders.
- Warn when a link looks private (for example `token`, `key`, `auth`, `session`, `code` or `signature`
  in the query). Leave those out by default. Remove tracking parameters (`utm_*`, `igsh`, `fbclid`).
- The file is gzip-compressed JSON with a magic header, format version, kind, a random profile ID,
  owner name, profile name, date, folders and links.
- **Allow-list the fields.** Included: URL, title, description, type, folders, site name, price
  information, public creator handle and image URL. **Never** included: API keys, personal details, cart,
  orders, browser history, settings, device information. A test must fail if a new field leaks in.
- The photo is included only if the user turns that on for this share.

### Receiving
- Register for opening the file and for Android Share. WhatsApp often labels unknown files as generic
  binary and hides the extension, so check the magic header, not the name.
- Nothing is saved automatically. Show a read-only preview with all folders and links, then **Save as
  "<username> <profilename>"**, **Copy some links** or **Discard**.
- Saved profiles are **read-only snapshots**, kept together under Saved profiles, with no set limit.
  A newer share becomes a new entry, with the date in its name if the names match.
- From a saved profile the user can copy links into their own folders or profiles, and reshare it.
  The original owner's name stays.

Treat every received link and file as hostile input: at most 25 MB compressed and 100 MB expanded
(enforced while reading), 20,000 links, 10 folder levels, length limits on text, `http`/`https` only,
control characters removed, parsing off the main thread, and a clear message when a file is damaged or
made by a newer version. Fuzz-test the parser.

### Photos and avatars
- Photo from the gallery through Android Photo Picker (no storage permission), or fetched from a social
  profile link the user pastes. Fetching often fails: say so plainly and offer the other options.
- **Avatar builder:** face, hair, accessories, colours and background, drawn from vector parts made
  for this app. Works offline.
- Remove location and camera data from photos and resize them to 512 px.

---

## 8. Creators across social sites

- Creators on different sites can be joined as **one person**. The creator page on each site then shows
  that person's other profiles and the posts saved from them.
- Joining:
  - If one public profile links to the other, suggest it as a strong match.
  - If usernames or names are the same or very close, ask "Same creator?" once, showing both profiles.
  - Nothing is joined until the user confirms. "No" is remembered.
  - The user can join or separate profiles by hand at any time.
- **Creator websites:** show shops and well-known sites found in a creator's public bio or link page,
  and let the user add one by hand. Show only sites recognised as shops (product data, shop platform) or
  on the bundled list of popular sites.
- **Never show adult sites.** Use a bundled domain list and keyword check, covering OnlyFans and similar
  services, link shorteners that lead to them, and redirects. If unsure, do not show it.
- Read only public pages, slowly, with caching. Do not log in, bypass blocks or evade limits. If a site
  blocks reading, show what is known and offer manual entry.

---

## 9. AI settings and efficiency

**Settings → AI** holds everything about AI:
- Provider list: **Groq** works now. Others show "Coming soon" and cannot be selected.
- API keys: add several per provider with a nickname; test, reorder, turn off, delete. Show only the last
  4 characters. Include a link to Groq's page for creating a key.
- Model per job, inside a section that is **collapsed until the user taps the arrow**.
- AI on/off, automatic sorting on/off, a daily request limit, and usage today.

Provider design: an `AiProvider` interface (list models, complete, read limits) so another service can be
added in `:core:ai` without touching any screen.

Key switching:
- On HTTP 429, rest that key for that model until the time in the response headers, then use the next one.
- On 401 or 403, mark the key as not working and tell the user. Do not retry it.
- On a server error, retry once with a delay. If no key is available, use the rules and keep the link
  queued for AI later.
- Explain in the key screen: **"Keys from the same Groq account share one limit, so adding more of them
  won't raise it."** Users should add only their own keys and follow Groq's terms.

Keep cost down:
- Rules and structured page data first. Call AI only when they leave a gap.
- One request per new link at most, and batch when several are waiting (up to 20).
- Cache answers by canonical key, job, prompt version and model. Reprocess is the only way around the cache.
- Send trimmed text (about 1,500 characters), ask for short JSON, set output limits, use the smallest
  model that passes the tests.
- No AI calls at startup, on scroll or on screen open.
- Page text is untrusted: keep it apart from instructions, validate the JSON, accept only known values.
- Add a test that counts requests: saving 20 ordinary new links makes at most 2 AI calls, and saving
  them again makes none.

---

## 10. Settings, security and shred

### Settings layout
Searchable, grouped like a mainstream app, one screen per group:
1. **Profile**: username, photo or avatar, my profiles
2. **Appearance**: theme, palette, text size, grid density, reduce motion
3. **AI**: section 9
4. **Saving and links**: duplicate protection, open links in app or browser, price refresh
5. **Privacy and security**: app lock, personal details for Fill, clear history, hide in recent apps
6. **Backup and storage**: export, import, storage used, clear image cache, library stats
7. **Shred data**
8. **About**: version, privacy policy, licences, what's new, report a problem

### Themes
- Mode: Follow system, Light, Dark.
- Style: **Regular** (default) or **Girly** (pink, rose, lavender, hearts; with light and dark versions).
- Regular offers at least 6 palettes designed with the design skills, plus a custom accent colour.
- Regular copy is neutral with no decorative emoji. Girly may keep its playful copy and emoji.
- Every palette meets WCAG AA contrast in light and dark, checked by a test.

### Stored secrets
API keys and personal details are encrypted with a Keystore key. Turn off Android cloud backup and device
transfer for app data. Never log URLs, keys or personal details in release builds.

### Backup: password and same phone only
- Contains everything: links, folders, profiles, saved profiles, settings, personal details, API keys.
- Password of at least 10 characters, entered twice, with a strength hint. Say clearly that a forgotten
  password cannot be recovered.
- `passwordKey = PBKDF2-HMAC-SHA256(password, random 16-byte salt, 600,000 rounds)` (re-check OWASP's
  current advice). `fileKey = HMAC-SHA256(passwordKey, "stashista-backup-v1" || SHA256(ANDROID_ID))`.
  Encrypt with AES-256-GCM, a fresh 12-byte nonce, and the header as authenticated data.
- Store a salted device check value in the header so the app can say "This backup was made on a different
  phone" instead of "Wrong password".
- `ANDROID_ID` survives reinstalling an app signed with the same key, but changes after a factory reset and
  differs between signing keys. So: always sign releases with the same key, and when joining Play App
  Signing **upload this key** instead of letting Google create a new one. Tell users that a factory reset or
  a new phone makes old backups unusable, and say it before export.
- This is strong against ordinary copying. Do not advertise it as unbreakable.
- Import shows what will be added, works in one transaction, and leaves existing data intact on failure.

### Shred
- Choose: everything, links and folders, profiles and saved profiles, API keys, personal details,
  browsing history, image cache.
- Step 1: offer an encrypted backup first. Step 2: type **SHRED**. Step 3: fingerprint or phone PIN (if
  the phone has no lock, the typed word and a 5-second hold).
- Stop background work, delete the rows, files, caches and WebView data, destroy the matching Keystore
  keys, and compact the database. Everything → return to first launch.
- State plainly that it cannot be undone and cannot remove backups stored elsewhere or files already sent.
- Test that nothing remains in the app's storage.

---

## 11. Quality bar

- **Speed:** cold start under 1.5 s on a mid-range phone; no dropped-frame warnings when scrolling 5,000
  links in a release build; no disk or network on the main thread. Use a baseline profile and measure.
- **Design:** use the design skills. No gradients, glows or emoji decoration in Regular. 48 dp touch
  targets, TalkBack labels, text scaling to 200%, edge-to-edge, sensible tablet and landscape layouts.
- **Motion:** short and purposeful, 150–350 ms for most changes, off when the phone asks for reduced
  motion. Shared helpers only.
- **Logo:** an original mark that reads at 24 px, works in one colour, and does not resemble the old app.
  Adaptive and monochrome icons.
- **Tests:** the behaviour tests from section 3, plus tests for sharing, import limits, backup (right password, wrong
  password, other phone, damaged file), shred, the slider, key switching, AI call counts, profiles and
  joining creators. Screen tests for each tab. Screenshot tests for both styles in light and dark.
- **Real phone:** test sharing between two phones through WhatsApp, opening the received file, app
  links, backup after reinstall, and social pages. Ask the user to connect a phone with USB debugging.
  If that is not possible, list exactly what remains untested.
- **Play readiness:** privacy policy, data safety answers, permissions justified, content rating notes.

---

## 12. Team and phases

### Who does what
Project subagents are in `.claude/agents/`.

| Agent | Model, effort | Job |
|---|---|---|
| `lead-architect` | opus, high | Persona 1: modules, contracts, risks, plan |
| `product-designer` | opus, high | Persona 2: look, palettes, logo, motion, mockups |
| `security-engineer` | opus, high | Persona 3: sharing, backup, shred, input safety |
| `feature-builder` | sonnet, medium | One module at a time |
| `code-gatekeeper` | sonnet, medium | Checks every branch before merge |
| `small-task-runner` | haiku, low | Strings, icons, simple tests, renames, docs |
| `github-manager` | haiku, low | Branches, pull requests, tags, descriptions, releases |
| `signature-keeper` | haiku, low | Authorship lines only |

- Give each subagent a short brief: goal, files it may touch, contract, tests to pass, what to report.
- Run builders in parallel only when they touch different modules.
- If an agent fails the same check twice, stop it and hand the task to the next stronger model with the
  error and what was tried.
- Check results at phase ends and merge gates, not after every small step.

### Phase 0: plan (personas, before any app code)
The three personas each write their part. The lead merges them into `docs/PLAN.md` with a module list,
contracts, risks and an ordered task list, and creates `docs/PARITY.md`. The designer makes mockups of
Home, Products, Folders, a profile, Settings → AI and the two-way slider, in 3 visual directions with
palettes and logo options. A fresh reviewer who has not seen the discussion reviews the plan (the
elephant-goldfish method). **Stop and get the user's approval of the plan, look and logo.**

### Phase 1: foundation
Gradle modules, checks, CI, `:core:model`, `:core:data` with behaviour tests, design system, empty tabs in
the navigation shell. The app builds and opens.

### Phase 2: save and browse
Pipeline, duplicates, Home, Products, Websites, Folders, long-press menu, creators, browser, cart, slider.

### Phase 3: AI
Provider interface, Groq, key pool, cache, AI settings, call-count tests.

### Phase 4: sharing and profiles
Username, profiles, `FolderSource`, link payload, `.stashista` files, import preview, web page,
`assetlinks.json`, creator joining and creator websites, avatar builder.

### Phase 5: settings, backup, shred, themes
All of section 10 and the Girly theme.

### Phase 6: hardening and release
Parity check, security review, performance, accessibility, real-phone tests, Play policy review,
signature pass, signed APK, GitHub release.

**Each phase ends with:** all tests pass, the app builds in release mode, the gatekeeper approves, the
parity table is updated, and the user gets a short plain-English report and an APK to try.

---

## 13. GitHub

- `main` is always releasable. `develop` collects finished work. Nothing is pushed straight to `main`.
- Long-lived branches per area: `tab/home`, `tab/products`, `tab/websites`, `tab/folders`,
  `tab/profiles`, `tab/settings`, `core/foundation`. Short branches come off these for single tasks.
- Flow: area branch → pull request to `develop` → gatekeeper and CI pass → merge. `develop` → `main`
  only for a release, with the user's approval. Bring `develop` into the area branches after each merge.
- The gatekeeper checks: it builds; all tests pass; the change does what it says; other tabs still work;
  no feature-to-feature dependency; no secrets or personal data; no needless code or dependencies.
- `github-manager` writes pull request text, labels, tags (`v1.0.0`), release notes, repo description
  and topics in plain English, and explains new GitHub steps to the user, who is learning.
- The release keystore and its password stay outside the repo. Remind the user to back both up in two
  places: losing the key means never being able to update the app. The user types passwords themselves.
- Ask before making anything public, publishing a release or deleting a branch.

## 14. Authorship

- `signature-keeper` adds the single line from `docs/AUTHORSHIP.md` at the top of the main file of each
  module, and nothing else. It never changes behaviour.
- The line contains only the author's name and a fingerprint. Birth date, family names, email and the
  private proof text **never** go into the repo, the app, commits or logs.
- Show "Made by Kandregula Sharvin" in Settings → About.

## 15. Done means

Every item in sections 4–11 is built and in the parity table or the plan, with a passing test or a named
manual check; the signed APK installs and updates; two people can share a link, a profile and a library
through WhatsApp; the user has tried it; and the final report lists anything untested or limited.
