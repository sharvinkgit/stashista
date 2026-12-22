# Stashista security plan (Phase 0)

Covers sharing, import, backup, shred, secrets, the browser and fetching. Nothing here is built yet.
Platform facts marked **[checked]** were read in official docs or source on 15 December 2026. Facts marked
**[phone]** still need a real-phone test. `<site>` is the user's main GitHub Pages domain.

Rules for every part:
1. Anything from outside (link, file, web page, AI answer, other app) is hostile until a parser accepts it.
2. Limits are enforced **while reading**. A size reported by another app is only a hint.
3. Platform cryptography only. No home-made ciphers.
4. The attack test is written first, then the fix.

## 1. Threats

| # | Who | Attack | Defence |
|---|---|---|---|
| T1 | Sender of a `.stashista` file | Huge, deeply nested or broken file that fills memory or storage | §3 streaming limits, staging database, fuzz tests |
| T2 | Sender of a link or file | `javascript:`, `intent:`, `file:` links; fake names; hidden text characters | `UrlSafety` and `TextSafety` (§2.1), show the real host |
| T3 | Sender | Remote pictures in a file tell the sender when and where it was opened | No picture is loaded in a preview until the user taps **Load pictures** |
| T4 | Our own mistake | Keys, personal details, cart or history leak into a share | Separate share types, allow-list test (§3.4) |
| T5 | Other app on the phone | Forged intents, asking us to read our own private files, floods of links | §7 table, own-provider check, rate limit |
| T6 | Web page in our browser | Steals personal details through Fill, opens other apps | §8 two-step Fill, rebuilt intents |
| T7 | Web page being fetched | Redirect to the home router or another local device, endless page | §9 guarded HTTP client |
| T8 | Web page being sorted | Text that gives orders to the AI | §9.4 |
| T9 | Someone who copies a backup | Guesses the password | §5 slow key, phone value |
| T10 | Someone holding the unlocked phone | Opens the app, reads keys | App lock, masked keys, hidden recents |
| T11 | Someone with the phone after Shred | Recovers deleted rows | §6 |
| T12 | Someone who takes over the GitHub account | Changes the web page or `assetlinks.json` | Two-factor login, nothing secret on the site |

Not defended against: a rooted or infected phone, a forced unlock, screenshots by the receiver.

## 2. Single link

### 2.1 Shared safety checks (`:core:model`, pure Kotlin, used everywhere)

`UrlSafety.parse(text): SafeUrl?` accepts only:
- scheme `http` or `https`, at most 2,048 characters, a real host;
- no user name or password part (`https://google.com@evil.example`): rejected in received data, removed
  from the user's own links only after a warning;
- no control characters, spaces or backslashes.

The host shown to the user is the real one. If it mixes alphabets, show its `xn--` form.

`TextSafety.clean(text, max)` removes control characters, direction-changing characters (U+202A–202E,
U+2066–2069, U+200E/F) and U+FEFF, normalises to NFC, then cuts by code point. Keep U+200C and U+200D:
Indian languages and emoji need them.

### 2.2 Payload format, version 1 (`LinkPayloadCodec`, `:core:share`)

```
https://<site>/l#<payload>
payload = "1" + base64url-no-padding( zlib( UTF-8 JSON ) ) + "z"      at most 1,500 characters in total
```

- `1` is the format version and the only place it is stored. Any other digit or letter there: "made by a
  newer version". The app can say so without unpacking.
- The last letter `z` makes the link end in a letter. Chat apps often cut `-` or `_` from the end of a link.
  It also shows when a link was cut short.
- zlib (RFC 1950), not raw deflate: Java and browsers both support it (`DecompressionStream("deflate")`) and
  its checksum detects damage.

| Key | Meaning | Limit (code points) |
|---|---|---|
| `u` | URL, required | 2,048 ASCII characters |
| `t` | title | 200 |
| `d` | short description | 300 |
| `k` | type: `p` product, `w` website, `s` social. Required | 1 |
| `f` | folder path, array of names | 10 levels, 60 each |
| `s` | site name | 60 |
| `c` | creator handle | 60 |

No other key is ever written. Unknown keys are ignored when reading. A repeated key or wrong type is an error.

**Making it fit:** drop `d`, then `f`, then `c`, then `s`, then cut `t` to 80, then drop `t`. If it still does
not fit, share the plain link and say "This link is too long for a Stashista link." (Measured: a random URL
of about 1,400 characters is the limit. A normal product link with all fields is about 320 characters.)

**Reading, in this order:** length ≤ 1,500 → first character → `^[A-Za-z0-9_-]+$` → base64url → inflate with
a hard stop at **8,192 bytes** (largest legal JSON is about 5,700) → strict UTF-8 → JSON depth ≤ 3 → field
checks → `UrlSafety`. Trailing data is an error.

Before creating a link, run the same private-link warning and tracker removal as §3.5.

**Receiving:** show a preview and fetch nothing until **Save**. Then use the normal duplicate check and
pipeline. If a user *shares* a `https://<site>/l#…` link into Stashista, open the preview too; do not save
our own web page as a link.

Messages: "This Stashista link is damaged or was cut off." / "This link was made by a newer version of
Stashista. Update the app to open it." / "This link points to an address Stashista does not open."

### 2.3 Web page

Files on the user's `<username>.github.io` repo: `l.html`, `l.js`, `l.css`, `.nojekyll` (otherwise GitHub hides
`.well-known`), `.well-known/assetlinks.json`.

```html
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'self'; style-src 'self';
  img-src 'self'; connect-src 'none'; base-uri 'none'; form-action 'none';
  require-trusted-types-for 'script'; trusted-types 'none'">
<meta name="referrer" content="no-referrer">
<meta name="robots" content="noindex">
```

- GitHub Pages cannot send our own headers, and `frame-ancestors` does not work in a `<meta>` tag. So another
  site can put the page in a frame. Accepted: the page has no login and no private action.
- The CSP tag is the first thing in `<head>`. No inline script or style.
- Same decoding order and the same 8,192-byte stop, reading from the stream.
- All text uses `textContent`. Never `innerHTML`, `document.write`, `eval` or a template library.
- Link: `new URL(u)`, protocol must be `http:` or `https:`, no user name. Set `href` only after that, with
  `rel="noopener noreferrer nofollow"`.
- No automatic redirect. Show the host in large text and "Someone shared this link. Stashista has not checked it."
- No cookies, storage, analytics, outside fonts or outside images.
- If the browser has no `DecompressionStream`, still show the two app buttons.

**Open in Stashista** is shown only if the whole payload passes `^1[A-Za-z0-9_-]{1,1498}z$`, and is built as:

```
intent://l/<payload>#Intent;scheme=stashista;package=com.stashista.app;S.browser_fallback_url=<fixed, encoded https page>;end
```

The payload moves into the path because `#` already has a meaning in `intent:` links. The package name stops
another app from catching it. The safe alphabet cannot contain `;` or `#`, so nothing can be added to the
intent. The fallback address is a constant, never taken from the payload.

**As built (T6-05, 22 Dec 2026), in `website/`:** the files are ready but not online. The test is `python website/test/run.py` (Edge or Chrome
without a window, nothing installed). It uses the app's own `payload-golden.json`, so the two decoders cannot drift apart. Differences from the
text above: the visible name is Link Nest; the host is always shown in its `xn--` form; local addresses get a warning; folder, site name and
creator are checked but not shown, because they are only the sender's words.

### 2.4 `assetlinks.json`

```json
[{ "relation": ["delegate_permission/common.handle_all_urls"],
   "target": { "namespace": "android_app", "package_name": "com.stashista.app",
               "sha256_cert_fingerprints": ["<release certificate SHA-256>"] } }]
```

- The field accepts several fingerprints **[checked]**. With "upload this key" to Play, GitHub and Play builds
  share one fingerprint. If Google ever signs with another key, add its fingerprint from Play Console.
- Never list the debug fingerprint. For tests use `adb shell pm set-app-links --package com.stashista.app 1 all`.
- It must be served over HTTPS as `application/json` with **no redirect** **[checked]**. Adding a custom domain
  to the GitHub site later would cause a redirect and break old links.
- Filter: `android:path="/l"`, not `pathPrefix` (which would also catch `/login`).
- On Android 11 and lower, verification needs a match for **all hosts in the manifest** **[checked]**. "Open with"
  names no host, so it may not matter, but test on Android 8–11 **[phone]**.

## 3. `.stashista` files (`StashistaFileWriter` / `StashistaFileReader`, `:core:share`)

### 3.1 Bytes

| Offset | Size | Value |
|---|---|---|
| 0 | 8 | Magic `89 53 54 53 48 0D 0A 1A` (`\x89STSH\r\n\x1A`) |
| 8 | 2 | Format version, big-endian, `0001` |
| 10 | 2 | Reserved, must be `0000` |
| 12 | to end | gzip of one UTF-8 JSON object |

The file is **not** encrypted or signed. Anyone who gets it can read it, and the owner name can be faked.

### 3.2 JSON (allow-list)

Order is fixed: header fields, `folders`, then `links`.

```json
{ "kind": "profile", "id": "32 random hex", "owner": "asha", "name": "Skincare", "about": "optional",
  "date": "2026-12-15", "photo": "base64 JPEG, only if switched on",
  "folders": [ {"n":"Shopping","p":-1}, {"n":"Beauty","p":0} ],
  "links": [ {"u":"https://…","t":"…","d":"…","k":"p","f":[1],"s":"Nykaa",
              "price":{"now":"499.00","was":"799.00","cur":"INR","sold":false,"approx":false},
              "by":{"site":"instagram","handle":"…"}, "img":"https://…"} ] }
```

- `kind` is `profile` or `library`. A library has no `name`, `about` or `photo`.
- `p` is the position of the parent folder and must be **smaller** than its own position. Loops are impossible
  and depth is easy to count.
- `id` is random for each profile, never made from the phone. A library share gets a new one every time.
- `about` is the profile description. Section 7 lists the file fields without it; see §13.

### 3.3 Limits and how they are enforced

| Limit | Value | Enforced by |
|---|---|---|
| File size | 25 MB | Counting stream under gzip; stops at byte 25 MB + 1 |
| Expanded size | 100 MB | Counting stream above gzip |
| One JSON string | 400,000 bytes | `JsonGuardInputStream`, **before** the JSON reader |
| JSON depth | 8 | `JsonGuardInputStream` |
| Links / folders | 20,000 / 5,000 | Counter in the read loop |
| Folder levels / folders per link | 10 / 20 | Parent check |
| Owner; profile name; about | 20; 60; 300 | `TextSafety` |
| Title; description; folder or site name; handle | 300; 1,000; 60; 60 | `TextSafety` |
| Link and image URL | 2,048 | `UrlSafety`; a bad image URL is dropped |
| Price | decimal 0–1,000,000,000, at most 4 decimals; 3-letter currency | Parser |
| Photo | 300 KB decoded, JPEG only, at most 1,024 × 1,024, then re-encoded | §10 |

Why the JSON guard is needed: `JsonReader.nextString()` builds the whole string in memory before we could
check it. One 100 MB string would crash the app. The guard follows quotes and escapes byte by byte and
throws first.

Reading steps:
1. `content://` only. Reject our own authority, also in the form `user@authority`.
2. Copy to a randomly named file in `cache/import/` while counting. Never use the name given by the sender.
3. Check the magic bytes, version and reserved bytes.
4. Parse with `android.util.JsonReader` in strict mode, on an I/O thread, cancellable. Reject repeated keys, wrong
   types and data after the end.
5. Write rows to a separate staging database, not a list: 20,000 full links can fill a small phone's memory.
   The import preview `FolderSource` reads the staging database.
6. **Save** copies it in one transaction. Discard, failure, or the next app start deletes staging files.

A bad link is skipped and counted ("3 links were skipped because they are not web links"). A structural error
rejects the whole file.

| Case | Message |
|---|---|
| Wrong magic | "This is not a Stashista file." |
| Backup magic (§5) | "This is a Stashista backup. Open it from Settings → Backup." |
| Newer version | "This file was made by a newer version of Stashista. Update the app to open it." |
| Too big or too many | "This file is too large to open safely." |
| Broken gzip, JSON or early end | "This file is damaged. Ask the sender to share it again." |
| No links left | "This file has no links Stashista can open." |

### 3.4 Allow-list test

The writer accepts only `SharedLink`, `SharedFolder` and `SharedProfile`, never `LinkItem`. Two tests:
- **Canary:** fill every stored field with its own marker, export, unpack, and search for each marker.
- **New field:** list the properties of each stored type by reflection. Each must be marked `SHARED` or
  `NEVER_SHARED` in the test. A new, unmarked property fails the build.

### 3.5 Private links

`LinkPrivacyScanner` checks the query, the fragment and the user-name part for `token`, `access_token`, `key`,
`apikey`, `auth`, `session`, `sid`, `code`, `sig`, `signature`, `password`, `otp`, `invite`, `jwt`. Names match
whole words, so `keyboard` is not flagged. It also flags local network addresses. Such links are unticked by
default. False alarms are fine: the user can tick them. Tracker removal reuses the v1.2 list and
keeps needed parts (YouTube `v`, `t`). It cannot spot a secret in a path, for example a private document link.

## 4. Data in transit

Shared files and links are protected only by the chat app that carries them. Stashista adds no encryption of its own, and
never says it does. Only backups (§5) are encrypted.

## 5. Backup (`BackupService`, `:core:security`)

### 5.1 One change to the encryption wording

The prompt says one AES-256-GCM encryption with one 12-byte nonce. On Android that does not stream:
Android's provider (Conscrypt) keeps the **whole input in memory until the end** **[checked in source]**, and text
must not be used before the final check passes. A big backup could crash.

So use the published **STREAM** method (the same nonce layout as Google Tink's AES-GCM-HKDF streaming
**[checked]**): many small AES-256-GCM pieces made with the platform `Cipher`. Password, phone value, key
derivation and header protection stay as the prompt says. Review the code against Tink's description.

### 5.2 File layout

| Offset | Size | Field |
|---|---|---|
| 0 | 8 | Magic `89 53 54 42 4B 0D 0A 1A` (`\x89STBK\r\n\x1A`) |
| 8 | 1 | Format version `01` |
| 9 | 1 | Key method `01` = PBKDF2-HMAC-SHA256 |
| 10 | 4 | Rounds (600,000). Reader accepts 600,000–2,000,000 only |
| 14 | 16 | Password salt, random |
| 30 | 16 | Device salt, random |
| 46 | 4 | Device check |
| 50 | 7 | Nonce prefix, random |
| 57 | 4 | Piece size, `65536`. Reader accepts only this in version 1 |
| 61 | 3 | Reserved `000000` |
| **64** | … | Pieces: up to 65,536 bytes of ciphertext plus a 16-byte tag each |
| last 32 | 32 | SHA-256 of everything before it. Detects damage only; it is not a security check |

Numbers are big-endian. The data inside is gzip JSON with its own schema version.

```
password    = NFKC(password), UTF-8
passwordKey = PBKDF2-HMAC-SHA256(password, passwordSalt, rounds, 32 bytes)
fileKey     = HMAC-SHA256(passwordKey, "stashista-backup-v1" || SHA-256(ANDROID_ID))
nonce(i)    = noncePrefix(7) || i as 4 bytes || (last piece ? 01 : 00)
piece(i)    = AES-256-GCM(fileKey, nonce(i), AAD = all 64 header bytes)
deviceCheck = first 4 bytes of PBKDF2-HMAC-SHA256(ANDROID_ID, deviceSalt, rounds, 32 bytes)
```

`ANDROID_ID` is its lower-case hex text in ASCII. If it is missing, or is the known faulty value
`9774d56d682e549c`, refuse to export. The new salt gives a new key for every file, so nonces never repeat under
one key. The piece number and last mark stop pieces being swapped, dropped or cut.

**Is the device check safe?**
- It does not use the password, so it gives no quick way to test password guesses. The only test is opening the
  first piece, which costs all 600,000 rounds.
- `ANDROID_ID` is a 64-bit number. A plain salted SHA-256 of it could be searched: about 29 years on one fast
  graphics card, but days on a large farm (estimate). That would remove the phone's protection. The slow function
  makes the search about a million times harder, and 4 bytes cannot identify one exact value.
- A new device salt each time means two backups cannot be linked to the same phone.
- Cost: export and import each run PBKDF2 twice. Time it on a real phone and show progress.

**PBKDF2 advice [checked 15 Dec 2026]:** the OWASP Password Storage Cheat Sheet (file last changed 13 Dec 2026)
recommends **600,000** rounds for PBKDF2-HMAC-SHA256. It prefers Argon2id, which Android does not include.
600,000 stays. The count is in the header, so it can rise later.

### 5.3 Export

1. Say first: works only on this phone; a factory reset, a new phone or a forgotten password makes it useless.
2. Password of at least 10 characters (code points), typed twice, with a strength hint. Reject very common ones.
3. Stream: database → JSON → gzip → pieces → SHA-256 → chosen file. **Never write plain data to disk.**
4. Reopen the file and check the SHA-256 and all tags before saying "Backup saved".
5. On failure, delete the part-written file and say so. An older backup under the chosen name stays if nothing was
   written to it yet.
6. Apply the import limits too, so the app never makes a backup it cannot read: 256 MB file, 1 GB expanded.

Secrets are decrypted from Keystore one at a time. Keep the password in a `CharArray` and wipe it. Honest limit:
the text field and Kotlin strings may leave copies in memory until they are reused.

### 5.4 Import

Order of checks, with messages:

| Step | Failure message |
|---|---|
| Magic | "This is not a Stashista backup." |
| Version or method | "This backup was made by a newer version of Stashista. Update the app first." |
| SHA-256 at the end | "This backup file is damaged or incomplete. Try another copy." |
| Device check, **before asking for the password** | "This backup was made on a different phone, or before this phone was reset. It cannot be opened here." |
| First piece | "Wrong password. Check capital letters and try again." |
| Later piece or JSON | "This backup file is damaged. Nothing was changed." |

A factory reset, another user profile, or an app signed with another key also looks like a different phone.

1. Copy the encrypted file to `cache/import/` so it cannot change between the two passes.
2. Pass 1: check every piece, apply `JsonGuardInputStream`, count and preview what will be added.
3. Pass 2: after **Import**, encrypt secrets for Keystore again and write everything in **one SQLite transaction**.
   An error, missing last piece or cancel rolls back.
4. Settings are in SQLite and join the same transaction. Photos are files: write them to a staging folder and put an
   `import_journal` row in the transaction. After commit move the files, then delete the row. If the app dies,
   finish from the journal at next start.
5. Keep the v1.2 merge rules. Never overwrite an existing key or personal detail without showing it.
6. Data from the user's own backup still goes through `UrlSafety` and the normal repositories.

## 6. Secrets, app lock, shred

### 6.1 `SecretStore`

- Two AES-256-GCM Keystore keys: `stashista.apikeys.v1` and `stashista.personal.v1`, so Shred can destroy one only.
  Encrypt and decrypt only, GCM, no padding, randomised encryption required.
- Stored value: `version(1) | nonce(12) | ciphertext + tag`. AAD is the table, a random `secret_id` made before the row, and the column, so values
  cannot be swapped between rows. Let the Keystore choose the nonce.
- **No** `setUserAuthenticationRequired`: adding a fingerprint or removing the screen lock would destroy the key and
  the user's data. **No** `setUnlockedDeviceRequired`: background AI work would fail. No StrongBox: slow, not on all phones.
- Personal details are encrypted too. v1.2 stored them as plain text.
- **Errors:** a temporary Keystore error → retry, then "Try again". Never delete on a temporary error. If the key is
  gone, or a value fails its tag check → mark it "Can't be read. Enter it again", keep the row, and make a new key
  only when the user saves a new value.
- Show only the last 4 characters of an API key. Remove `gsk_…` patterns from error text.

### 6.2 App lock and recent apps

- Use AndroidX Biometric with `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`. `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` is not
  supported on Android 10 and lower **[checked]**.
- It is a screen gate, **not** encryption. Say "Asks for your fingerprint or PIN when Stashista opens."
- Every activity checks it, including the browser. While locked: a shared link is still queued, with a neutral
  message (never "Already in your stash: <title>"). Previews wait until unlock.
- If the phone's screen lock is removed later, open the app and say that app lock is off. Do not lock the user out.
- Hide in recent apps: `setRecentsScreenshotEnabled(false)` on Android 13+, `FLAG_SECURE` below. Always use
  `FLAG_SECURE` on the API key, personal details and backup password screens.

As built (T6-13), in `AppLock.kt`:
- **The check** is the system's own screen (`KeyguardManager.createConfirmDeviceCredentialIntent`), as on the Delete page, not AndroidX
  Biometric: it needs no new library and works from Android 8. Switching app lock on or off needs one passed check.
- **When:** a new process starts locked. After that the app locks when it was out of sight for 60 seconds or more (this plan named no
  number). The time counts from the start of the phone, so the clock does not matter. Turning the phone and split screen do not lock.
- **While locked** the pages are not composed at all. Links are saved, files and own links wait; the lock screen says only that something was
  sent. A picked file or photo waits too and reaches its page after unlocking. A web page that was open loads again.
- **Share card:** with app lock on it is always neutral, also while the app itself is open, and a link that was there already looks new.
- **App lock also hides the picture in recents**, whatever the other switch says: that picture would show what the lock hides. Below
  Android 13 this blocks screenshots too.
- The page that finishes a cut-off erase comes before the lock. It names only the kinds of data, and that erase was confirmed already.

### 6.3 Manifest and logging

- `allowBackup="false"` **and** `dataExtractionRules`. From Android 12 the first alone does **not** stop
  phone-to-phone transfer **[checked]**. Exclude every domain (`root`, `file`, `database`, `sharedpref`, `external` and
  the `device_*` ones) under `cloud-backup`, `device-transfer` and the new `cross-platform-transfer`. Add
  `fullBackupContent` for Android 11 and lower.
- Release: R8 on, not debuggable, WebView debugging off, never signed with the debug key.
- `SafeLog` in `:core:model` takes fixed text and an error class name, never an exception or a URL: OkHttp errors can
  contain hosts. A build check bans `android.util.Log`, `println` and `printStackTrace` elsewhere.
- `onConsoleMessage` returns `true`, so pages do not write to the phone log.
- Do not put URLs or secrets in WorkManager input: it keeps them in its own database. Pass row IDs.
- "Report a problem" shows its full text before sending and contains no links.

### 6.4 `ShredService`

`ShredTarget` is defined in `:core:model` ([PLAN 4.7](PLAN.md)). Each module registers what it owns, so nothing is forgotten.
After the backup offer and typing **SHRED**, the user confirms with fingerprint or phone PIN. If the phone has no lock, they hold
the button for 5 seconds instead; letting go early cancels.

**Everything**
1. Write a marker file (`shred.pending`, with the choices) to `noBackupFilesDir`. Flush it to disk.
2. Close the write gate: all repositories refuse writes. Cancel the app scope and WorkManager; wait up to 5 s.
3. Delete both Keystore keys.
4. Close the browser and the database.
5. Call `ActivityManager.clearApplicationUserData()`. Android deletes all databases, settings, files, caches, WebView
   data, jobs, alarms and Keystore entries, then stops the app **[checked in source; phone test needed]**.
6. If it returns `false`, delete each target by hand, remove the marker last and restart.

The app **closes**; the next open is first launch. Say so before the last tap.

**A selected part**
1. Marker, write gate and stopped work, as above.
2. Delete the matching Keystore key, if any.
3. `PRAGMA secure_delete = ON` and read it back. Delete the rows in one transaction.
4. Delete the files, temporary files and memory caches in the table.
5. Close other database connections. `VACUUM`, then `PRAGMA wal_checkpoint(TRUNCATE)`; require `busy = 0`.
6. Reset in-memory state, remove the marker, then call `resume()` on every target (opens the gate, restarts work). The marker
   goes first: from `resume()` on new things can be saved, and a crash must not have them erased.

As built (T6-10), different from the steps above: for a selected part the Keystore key goes after rows and files. A part that no
target owns, or whose owner fails or does not stop within 5 s, is reported as not erased, and the marker goes, so a later start
never erases what was saved since. If Android refuses `clearApplicationUserData()`, or a shred of everything was cut off, every file
of the app is deleted by hand and the app closes.

As built (T6-10b): at every start the database answers nobody until `finishInterrupted()` is over, so no screen, job, worker or shared
link can get in between. A link shared during an erase waits and is saved after it; after a shred of everything it goes into the new,
empty database before the app closes. If something is still left, the first screen lists it with "Try again"; links that
arrived meanwhile are saved again when that page closes, because "Try again" may have erased them.

| Choice | Deletes |
|---|---|
| Links and folders | Links, tags, folders, cart, orders, pending queue, duplicate keys, creators and joined people, shop prices, AI cache, image cache, share and import files. My profiles stay but become empty: say so |
| Profiles and saved profiles | Profiles, snapshots, photos, share and import files |
| API keys | Key rows, Keystore key, key status, model list |
| Personal details | Rows and Keystore key |
| Browsing history | History rows, cookies, site storage, WebView cache, HTTP passwords, location choices. This signs the user out of websites: say so |
| Image cache | Coil disk and memory cache |

- **Crash in the middle:** every step can run twice. At start, before opening the database or a WebView, look for the
  marker and finish the job.
- **WebView:** call the clear APIs, then at the next cold start delete the `app_webview*` folders before any WebView loads.
  The clear APIs alone leave files behind.
- **SQLite:** Android builds SQLite with secure delete on **[checked in source]**, but phone makers can change it, so set
  and check it. The `-wal` file can hold old rows until step 5. If `VACUUM` fails because storage is full, the deleted
  rows were still overwritten; report the part that failed.
- **Honest limit:** flash storage can keep old blocks that no app can erase. Android's file encryption and the
  destroyed keys make them very hard to use. Do not claim "unrecoverable".

## 7. Ways into the app

Two exported activities: `MainActivity` (`singleTask`, `taskAffinity=""`) and the share card, `ShareCardActivity` (`singleTop`,
`taskAffinity=""`, `excludeFromRecents`, see-through). Everything else of ours is `exported="false"`.
Libraries such as WorkManager add a few permission-protected parts and permissions to the final manifest; `ManifestSecurityTest`
has a short list of exactly those and fails on anything new.
`IncomingIntentParser` (`:app`) turns an intent into `SaveUrl`, `KeepFile`, `PreviewLink`, `PreviewFile`, `NoLink` or `Ignore`. It runs in
`onCreate` **and** `onNewIntent` of both, ignores unknown extras, catches `BadParcelableException`, and skips launches from history.

| Entry | Filter | Accepts | Action |
|---|---|---|---|
| Launcher | `MAIN` | nothing | Open |
| Share text | `SEND` `text/plain` | First 10,000 characters of `EXTRA_TEXT`, 500 of `EXTRA_SUBJECT` | Share card: `UrlSafety`, then pipeline. Own `/l#` link → preview |
| Open with | `VIEW`, `BROWSABLE`, `http`/`https` | `data` only | Same pipeline, visible message with Undo |
| App link | `VIEW`, `autoVerify`, `https`, `<site>`, path `/l` | Fragment only | `LinkPayloadCodec` → preview |
| App button | `VIEW`, `BROWSABLE`, `stashista://l/…` | Path only | Same codec → preview |
| Open file | `VIEW`, `content`, `application/octet-stream`, `application/x-stashista` | `data` | Reader → preview |
| Share file | `SEND`, same types | One `EXTRA_STREAM` `Uri` | Reader → preview |
| Share picture or PDF | `SEND`, `image/*`, `application/pdf` | One `EXTRA_STREAM` `Uri` | Share card: own copy in Files, at most 25 MB |
| Two FileProviders | `exported="false"`, `grantUriPermissions="true"` | `.files`: only `cache/share_out/`; `.kept`: only `files/saved_files/` | Read grant for one file |

- **Our own links** are opened as a preview when the payload has the right letters and length; the codec then says what is wrong with
  it. Our page is never saved as a link. Shared as text, the card hands only the payload to `MainActivity`, in a new intent of ours.
- **Shared pictures and PDFs** are kept at once, like links, because the person chose Link Nest. The address must belong to another app. The name
  and type come from that app, so after the copy the file's ending is checked: anything Android knows as another type (an app, a
  web page) is deleted again. More than 5 files in 10 seconds are refused, because files have no waiting queue and fill the phone.
- **After an erase that was cut off** nothing from outside is copied or opened before the settings can be read; the database answers only
  when the erase is finished.
- **Share card:** takes only `SEND` of text, one picture or one PDF; `MainActivity` ignores shared text even when it is named directly. The link is
  checked and queued before anything is drawn, once per share (a rotation or a restored card saves nothing). It sets no result,
  starts nothing it received, and closes when another app or the home screen covers it. The text is parsed off the main thread. Several links in one
  text: only the first is saved and the card says how many there were. Ticked tags are written when the card goes away.
- **Share card and app lock:** `cardIsLocked` is the one place that decides. Locked, or settings not read yet = no name and no tags,
  and the library is not read for tags. "You already have this" is not shown either: the card says "Saved" (6.2).
- While the card is the newest screen, Android still shows it in recents with the shared name on it, unless app lock or Hide in recent apps is
  on; it is gone once the card closes.
- Text and file shares never save before a check. Files never save without a tap.
- **Flood limit:** more than 20 outside links in 10 seconds: all go into the waiting queue, and the card or the app asks once if the extra
  ones stay (`IncomingBox`). "Do not keep them" removes only those. Without an answer, or when the app ends, they stay.
- Reject `file:` addresses. Never start an `Intent` received from another app.
- Outgoing files: random folder, simple safe name, type `application/octet-stream`, `ClipData` plus a read-only grant.
  Delete after 24 hours. Also keep **Import a file** inside the app, in case a chat app uses another type.
- `AndroidShareSender` sends only addresses of our two providers, read-only, and takes our own app off Android's list.
- Android's share sheet cannot be told to put WhatsApp first. Show our own **WhatsApp** button (explicit package,
  listed under `<queries>`) next to **More apps**.
- Every `PendingIntent` is `FLAG_IMMUTABLE` and names its target.
- Permissions we ask for ourselves: `INTERNET`, `ACCESS_NETWORK_STATE`, `USE_BIOMETRIC`. No storage, contacts or location. Do not add
  `ACCESS_LOCAL_NETWORK`: with target SDK 37, Android itself then blocks local devices, also in WebView **[checked]**.

**"Open with" needs a clear description.** On Android 12 and newer, normal taps on web links go to the default browser
**[checked]**, so the entry mostly appears in apps that offer a chooser. The same filter can list Stashista as a possible *default
browser*. If chosen, every tapped link would be saved. When Stashista holds that role, open the link in the in-app
browser instead of saving it **[phone]**.

## 8. In-app browser

| Setting | Value |
|---|---|
| JavaScript, DOM storage | On, sites need them |
| File and content access | Off |
| Mixed content | `NEVER_ALLOW` |
| Third-party cookies | Off by default; test shop checkout |
| Safe Browsing | On. State it in the privacy policy |
| New windows without a tap | Off |
| Certificate errors | Always stop. Never override `onReceivedSslError` |
| Camera, microphone, location | Deny |
| JavaScript bridge | **None** for pages. A build check bans `addJavascriptInterface` everywhere and `addWebMessageListener` outside `WebViewFillPage.kt` |
| Files a page asks for | Only `content:` files of other apps. The picker app is not trusted: `file:` and our own addresses are dropped |

- The start address must pass `UrlSafety`. In `shouldOverrideUrlLoading` only `http`/`https` load. Block `file`, `content`,
  `javascript`, top-level `data` and `stashista`.
- **Opening other apps:** only after a tap, after asking "Open in <app>?". Never start the intent from the page: build a
  new `ACTION_VIEW` with the data and package only. No extras, flags, selector or component. Never our own package.
  A fallback address must pass `UrlSafety`.
- **Opening saved links:** v1.2 falls back to the raw text when a URL is invalid. The new opener refuses.

**Fill.** v1.2 puts *all* personal details into the page's own JavaScript. A hostile page can replace `JSON.parse` and
read everything, even with no form visible. New design:
1. `https` main page only. Tap **Fill**.
2. A first script, **without personal data**, returns a list of form fields.
3. Matching runs in Kotlin. The list is untrusted: at most 100 fields and 200 characters of text each.
4. Show "Fill on **shop.example**?" with each field and value, all tickable.
5. A second script carries **only the ticked values** for those fields, and first checks that `location.origin` and the
   page are unchanged.
6. Skip fields that are hidden, transparent, off-screen or under 8 px, and frames. Never fill passwords, card numbers or codes.

Use an isolated JavaScript world where `androidx.webkit` supports it **[checked: available in stable releases]**; otherwise
the steps above still limit the damage. After filling, the page can read what was filled. That is what Fill does.

As built (T6-18), in `WebViewFillPage.kt` with `androidx.webkit` 1.18.0: where the WebView supports `JS_INJECTION_IN_FRAME_AND_WORLD`, both scripts run in the
world `fill`. Android hands that world over only when a script in it calls first, so one line of ours does that in every new document; the object
it uses does not exist for the page. An older WebView runs the same two scripts in the page's world, as before. A page cannot force that.

## 9. Fetching pages, prices, pictures and AI

### 9.1 One guarded client
All page, price, creator and Coil image requests use `GuardedHttp` (`:core:domain`). The AI client is separate.

- **Local addresses are refused:** loopback, private, link-local, `0.0.0.0/8`, `100.64.0.0/10`, `198.18.0.0/15`, multicast,
  IPv6 `::1`, `fc00::/7`, `fe80::/10`, and IPv4 addresses hidden inside IPv6. Also `localhost`, `.local`, `.internal`.
- For NAT64 (`64:ff9b::/96`), check the IPv4 address **inside**. Do not block the whole range: many mobile networks
  use it for every normal site.
- Check in **three places**: the URL host; a custom `Dns`; and a network interceptor that reads the address really
  connected to. `Dns` alone is not enough: OkHttp skips it when the host is already an IP address **[checked in source]**.
- Ports 80 and 443 only.
- A local link can still be saved and opened by the user. It only gets no preview.
- No cookies, no saved logins, no `Referer`.

### 9.2 Redirects and plain `http`
- Automatic redirects off. Follow by hand, at most **5**, with all checks on each hop. Never go from `https` to `http`.
- Saved `http` links: try `https` first, then `http`.
- Cleartext stays allowed in the app because old shops need it and the rule cannot be changed per tap. The network security
  config forbids it for the AI service and `<site>`. Trust system certificates only.

### 9.3 Caps (counted **after** unpacking gzip)
| What | Limit |
|---|---|
| HTML page | 2 MB, 20 s in total |
| Shop JSON | 2 MB, 10 s |
| Picture | 10 MB, 20 s, 50 megapixels, decoded at the size shown |
| AI answer | 256 KB |
| Same host | 1 request per second, as in v1.2 |

Only HTML, XML, JSON and images are read. No SVG from the web. Regular expressions run on cut text only.

### 9.4 AI
- The key goes only to its own company's fixed `https` host (`AiService`), with redirects off.
- Built-in keys (T5-30, [AI_PROVIDERS.md](AI_PROVIDERS.md)) are plain strings in the APK: anyone can extract them. Billing stays off on those accounts.
  They are never shown in Settings, logs, errors, backups or shares.
- Send fixed rules in the system message. Send page data as JSON in the user message, named as untrusted, at most
  1,500 characters. Remove the query and fragment from URLs. Never send personal details, keys, history or cart.
- The model has no tools and starts no action. Treat its answer like any stranger's input: strict JSON, known values,
  folder rules, limits, no URLs, prices only if they are in the page text.
- In a batch, accept only IDs that were sent, and check each one alone. One bad page can still push a *wrong folder* onto
  others in its batch. Harm is low: sorting only adds folders.
- Tell users: "AI sends the page title, the link address (without anything after ? or #), a short part of its text and the names of your folders to <every company in `AiJobs.reach`>." The list follows the
  build and the saved keys: a new company may receive links only after this text names it.

### 9.5 Adult sites (creator websites only; never applied to links the user saves)
- Bundled list with exact and sub-domain match, plus whole-word checks on host, path and title.
- Check every redirect hop. If a short link cannot be followed, or the check fails, do not show it.

## 10. Photos

`PhotoSanitizer` (`:core:security`) handles gallery photos, fetched profile pictures and received photos:
1. At most 20 MB, real type JPEG, PNG, WebP or (Android 9 and newer) HEIC. Read the size first; refuse above 50
   megapixels, or when the long side is over 10 times the short side (a thin strip would need 200 MB once decoded).
   Never read our own content provider: another app could name one of our private files.
2. Decode at reduced size, turn the image upright, crop and draw into a **new** 512 × 512 sRGB bitmap.
3. Save as a new JPEG. Never copy the original file. This removes EXIF, GPS, camera data, thumbnails and video parts.
4. The test uses a photo with GPS, XMP, an embedded thumbnail and a motion part, then searches the output.

Photos are off by default in each share.

## 11. Security tests

| Test | Module | Phase |
|---|---|---|
| `UrlSafetyTest` (schemes, user part, look-alike hosts, length) | `:core:model` | 1 |
| `TextSafetyTest` (hidden characters, Indian scripts, emoji) | `:core:model` | 1 |
| `ManifestSecurityTest` (exported list, backup rules, permissions) | `:app` | 1, again 6 |
| `NoUnsafeLogOrBridgeCheck` (build check) | build logic | 1 |
| `SecretStoreTest` (round trip, row swap, lost key, temporary error keeps data) | `:core:security` | 1 |
| `NoPlainSecretsOnDiskTest` | `:core:security` | 2, again 3 |
| `IncomingIntentParserTest` (bad extras, own provider, `file:`, flood, new intent) | `:app` | 2, again 4 |
| `LinkOpenerRejectsNonWebTest` | `:core:domain` | 2 |
| `GuardedHttpPrivateAddressTest` (literals, DNS, IPv6, NAT64, redirect to local) | `:core:domain` | 2 |
| `GuardedHttpLimitsTest` (gzip bomb, slow server, 6 redirects, https → http) | `:core:domain` | 2 |
| `BrowserIntentRebuildTest`, `BrowserSettingsTest` | `:feature:browser` | 2 |
| `FillHostilePageTest` (replaced `JSON.parse`, hidden fields, page change, `http`) | `:feature:browser` | 2 |
| `AiInjectionTest`, `AiBatchIsolationTest`, `AiKeyNeverInErrorTest`, `AiRequestContentsTest` | `:core:ai` | 3 |
| `LinkPayloadCodecTest`, `LinkPayloadDropOrderTest`, `LinkPayloadInflateCapTest`, `LinkPayloadFuzzTest` | `:core:share` | 4 |
| `LinkPayloadGoldenTest` (same samples in Kotlin and in `l.js`) | `:core:share`, web | 4 |
| `WebPageSafetyTest` (script text, bad scheme, CSP, no outside request) | web | 4 |
| `StashistaFileReaderLimitsTest`, `StashistaFileFuzzTest` (cut, bit flips, nesting, giant string) | `:core:share` | 4 |
| `StashistaFileAllowListTest`, `NewFieldMustBeClassifiedTest` | `:core:share` | 4 |
| `LinkPrivacyScannerTest`, `PreviewLoadsNothingTest` | `:core:share`, `:feature:profiles` | 4 |
| `PhotoSanitizerTest` | `:core:security` | 4 |
| `AdultSiteFilterTest` (short links, redirects, unsure → hidden) | `:core:domain` | 4 |
| `BackupFormatVectorTest` (fixed values from another program; PC and phone) | `:core:security` | 5 |
| `BackupServiceTest`: wrong password, other phone, damaged (every header byte, swapped, missing last piece), new salts and no raw ID, 200 MB, no plain text on disk, faults while saving | `:core:security` | 5 |
| `BackupMergeTest` (a failure in the middle of an import changes nothing) | `:core:data` | 5 |
| `BackupOnPhoneTest` (another app's file, real cryptography) | `:core:security`, phone | 5 |
| `BackupShredRestoreTest` (the real parts together, 5,000 links) | `:app` | 5 |
| `ShredSelectedTest` (search all files, `-wal` and free pages for markers) | `:core:data` | 5 |
| `ShredCrashResumeTest` (stop at each step), `WipeAppFoldersTest`, `ShredKeystoreTest` (phone) | `:core:security` | 5 |
| `ShredWebViewTest`; `EraseWiredTest` (every owner is asked, start order after a cut-off erase) | `:app` | 5 |
| `ShareCardTest` (forged extras, wrong type, huge text, second share, rotation, no result, lock hides name and tags) | `:app` | 5 |
| `AppLockCoversEveryActivityTest`, `LockedShareHidesTitleTest` | `:app` | 5 |
| `FillIsolatedWorldTest` (a page that replaces the functions Fill uses learns nothing) | `:feature:browser`, phone | 6 |
| `ReleaseApkScanTest` and the task `checkReleaseApk`, part of every `assembleRelease` (permissions, ways in, debug settings, secrets other than the AI keys, test code, debug certificate) | build logic, CI | 6 |

By hand on real phones, Phase 6: WhatsApp link tap and file open, type shown by WhatsApp, app-link check on Android 8–11 and
12+, backup after reinstall and from a second phone, Shred everything, default-browser behaviour.

## 12. Do not port from v1.2

Paths are under `reference/LinkVault/app/src/main/java/com/linkvault/app/` unless shown in full.

| Where | Problem | Replace with |
|---|---|---|
| `ui/browser/BrowserScreen.kt:211-224`, `ui/browser/FormFiller.kt:23-37,80` | All personal details go into any page, also `http` | §8 Fill |
| `ui/browser/FormFiller.kt:259-268` | A transparent or off-screen field counts as visible | §8 step 6 |
| `data/SqlitePersonalDataRepository.kt:23-28` | Personal details stored as plain text | `SecretStore` |
| `data/BackupManager.kt:115-129,174` | Backup is plain JSON with personal details and history | §5 |
| `data/BackupManager.kt:197` | Whole file read with no limit | Streaming |
| `data/BackupManager.kt:371,393,481` | Imported URLs accept any scheme | `UrlSafety` |
| `domain/LinkOpener.kt:26,44`, `ui/browser/BrowserActivity.kt:31` | Invalid URL is opened as raw text. Together with the row above, a crafted backup can open any scheme | Refuse |
| `data/SecureKeyStore.kt:38-41,61-64` | Any error deletes the key or the saved secret | §6.1 |
| `data/SecureKeyStore.kt:69-73` | Clear keeps the Keystore key; no AAD | §6.1 |
| `data/SettingsStore.kt:122` | Shows the first 4 and last 4 key characters | Last 4 |
| `ui/browser/BrowserWebView.kt:94` | A page can open another app without a tap | Tap and ask |
| `ui/browser/BrowserWebView.kt:178-191,217-218` | Page's extras, flags and package are kept; any scheme is opened | Build a new intent |
| `ui/browser/BrowserWebView.kt:71,80,163` | Mixed content, third-party cookies, `javascript:` and `data:` allowed | §8 table |
| `AppContainer.kt:54-61` | One client for pages and the AI key; redirects `https` → `http`; no local-address check | §9 |
| `domain/UrlUtils.kt:170-177` | `localhost` and IP addresses count as normal sites and are fetched | Save, do not fetch |
| `domain/AiClient.kt:375,747` | AI answer read with no limit | 256 KB |
| `domain/AiClient.kt:810` | Provider error text shown to the user as it is | Remove key patterns |
| `domain/Scraper.kt:378-379`, `domain/LinkProcessor.kt:710` | Sends every saved domain to Google for its icon | The site's own icon, else a letter |
| `domain/Scraper.kt:67`, `domain/CreatorResolver.kt:66` | Pretends to be Facebook's crawler | See §13 |
| `ui/MainActivity.kt:46-70` | Other apps can queue unlimited links | Flood limit |
| `LinkVaultApp.kt:26,33,49,55` | Full exceptions logged in release | `SafeLog` |
| `ui/browser/HistoryScreen.kt:145` | Clear history keeps cookies and site data | §6.4 |
| `app/src/main/AndroidManifest.xml:20,25` | No transfer rules; cleartext for everything | §6.3, §9.2 |
| `app/build.gradle.kts:41-47` | No R8; release may use the debug key | Fail the build without the release key |

Good parts to keep: size-limited page reading (`Scraper.kt:366-376`), parameterised SQL, one import transaction,
file access off in WebView, no JavaScript bridge, no nested intents.

## 13. Points to confirm or watch

1. **Backup encryption uses pieces** instead of one encryption (§5.1). Needed for safe memory use.
2. **`about` in shared profiles:** section 10 gives profiles a description, section 7 does not list it as shared. This plan
   includes it and shows it before sending. The user decides (PLAN Q4).
3. **Facebook crawler name:** v1.2 gets some social previews by pretending to be Facebook. Section 8 of the prompt says not to
   bypass blocks. Recommendation: use an honest browser name; some social titles and follower counts will then be missing.
4. **Favicons:** section 1 says data leaves only when needed. Stop using Google's icon service.
5. **"Same phone only"** depends on one Android value. Never change the signing key, also not by key rotation, until tested.
   Uploading the key to Play means Google also holds a copy.
6. **"Not sent to the web server"** is true for the part after `#`, but the chat app, the receiver's browser history and browser
   sync can see it. Never call the link private or encrypted.
7. `SecretStore` is needed in **Phase 2**, because Fill uses personal details. Do not leave it to Phase 5.

## 14. Remaining risks to tell the user

- A forgotten password, a factory reset, a new phone or a lost signing key makes a backup useless. There is no recovery.
- A weak backup password can still be guessed if both the file and this phone's ID are known.
- Anyone with your phone unlocked can read your library unless app lock is on. App lock does not stop a rooted phone.
- Shared links and files are not encrypted by Stashista and cannot be called back.
- "From asha" is only a label. Anyone can use any name.
- Websites see your internet address when Stashista reads a page. Groq sees the text you let AI sort.
- The adult-site filter can miss new sites and can hide harmless ones.
- The private-link warning checks common words only.
- Shred cannot remove backups stored elsewhere, files already sent, or every trace inside flash storage.
- Whoever controls the GitHub account controls the web page and the app-link file. Use two-factor login.

## 15. Not verified yet

- How WhatsApp handles a 1,500-character link, and the file type it gives to the receiver.
- App-link checks on Android 8–11 next to the broad "Open with" filter, and whether GitHub serves `l.html` as `/l`
  (it serves `/index` from `index.html` on another site without a redirect; check ours after publishing, `website/README.md`).
- Time for two PBKDF2 runs on a mid-range phone.
- `ANDROID_ID` after app signing key rotation, and on phones with unusual firmware.
- That "Shred everything" removes Keystore entries on major phone brands.
