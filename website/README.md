# The Link Nest web page

This folder is the small website behind links shared from Link Nest: `https://sharvinkgit.github.io/l#...`
The part after `#` holds the shared link. It is read inside the visitor's browser and is never sent to the website.
Nothing here is secret. The long code in `assetlinks.json` is the public fingerprint of the app's signature.

## Publish it (about 10 minutes, once)

1. Sign in to GitHub as **sharvinkgit**. Turn on two-factor login first (Settings > Password and authentication):
   whoever controls this account controls the page.
2. Press **+** > **New repository**. Name it exactly `sharvinkgit.github.io`. Choose **Public**. Tick nothing else. Press **Create repository**.
3. Press **uploading an existing file**. From this folder, drag in these 7 things and nothing else:
   `l.html`, `l.js`, `l.css`, `index.html`, `logo.png`, `.nojekyll` and the folder `.well-known`.
   Leave out `README.md` and `test`.
4. Check that the list shows `.nojekyll` and `.well-known/assetlinks.json`. Press **Commit changes**.
5. Open the repository's **Settings > Pages**. Source: **Deploy from a branch**. Branch: **main**, folder **/ (root)**. Press **Save**.
   Leave **Custom domain** empty, now and later: it would break every link already sent.
6. Wait about 5 minutes.

## Check it

1. Open <https://sharvinkgit.github.io/.well-known/assetlinks.json>. You see a short text with `com.stashista.app`, and the address does not change.
2. Open this test link. You see "Blue running shoes" and `shop.example`:
   <https://sharvinkgit.github.io/l#1eNoljsEKwjAQRH8l7LkYEA9SEEHx5kHwKB5Ks22CaTY0GxDFf3e0p92dNzPsmyq15FVzaa0tXvKKn92UI9ugPNnNel_Ci3dbaugBZ8ZUzEOsbOaaUkijQYwLgAM4h9HrophBZqMePukc8EDtjS6zuNrrz36Moh55rNd_w72hggoc2ZyWL8B6SEUmlsT0-QKV4jiJz>
3. Open <https://digitalassetlinks.googleapis.com/v1/statements:list?source.web.site=https://sharvinkgit.github.io&relation=delegate_permission/common.handle_all_urls>.
   This is Google's own check. It shows `com.stashista.app` and no error.

If one of these fails, stop here and do not do the next part.

## Then switch it on in the app (for the developer)

1. `curl -sI https://sharvinkgit.github.io/.well-known/assetlinks.json` gives `200`, `application/json` and no `location`;
   `curl -sI https://sharvinkgit.github.io/l` gives `200` and no `location`.
2. Set `LINK_PAGE_ONLINE = true` in `core/model/src/main/kotlin/com/stashista/core/model/ShareConfig.kt`, run the tests, raise the version
   and build a signed release. Phones offer the new way of sharing only after this update.
3. On a phone with that release: `adb shell pm get-app-links com.stashista.app` says `verified` for the site. Send yourself a link in
   WhatsApp and tap it: the app opens. On a phone without the app: the page opens.
4. On the page, tap **Open in Link Nest** in Chrome and in one other browser.

## Change it later

Change it here first, run the test, then upload the changed files again. Links already sent must open for ever, so version 1 of the format never changes.

    python website/test/run.py

The test needs Python and Edge or Chrome, installs nothing, and reads the same examples as the app's own test
(`core/share/src/test/resources/payload-golden.json`). Add a folder name to also get screenshots.
