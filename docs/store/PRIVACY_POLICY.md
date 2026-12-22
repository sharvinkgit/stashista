# Privacy policy for Link Nest

Last updated: <date> OPEN

Link Nest is an Android app. It saves, sorts and shares links. This page says what the app does with your data.

**Short version:** Link Nest has no account and no server of its own. Your links, folders and settings stay on your phone. The app does not show ads and does not measure you. Some features send some text to outside AI companies, but only if you say yes first.

## Who is responsible

The developer of Link Nest. Contact: `<contact address>` OPEN (a real address must be added before publishing).

## No account

You do not sign up and do not give an email address or phone number to use the app.

## What stays on your phone

- Your links, titles, pictures you save, folders, profiles and settings.
- Personal details you type in the app, which are stored encrypted.
- API keys you paste into the app, which are stored encrypted with the Android Keystore.

The developer cannot see this data. We do not run a server that stores it.

## What the app loads from the internet

- To save a link, the app opens the web page itself, the same way your browser would. It reads the title, description, prices and pictures from that page.
- Pictures you see in the app are loaded from the websites themselves.
- The app does not send your links or data to us to do this.
- The app does not keep cookies or saved logins for the sites it opens.

## AI features (off until you say yes)

AI is off when you install the app. You can turn it on in Settings. Before it runs for the first time, the app asks you to agree.

If you agree, the app sends these things to the AI companies named on the screen:

- the page title,
- the link address, without anything after `?` or `#`,
- the page description,
- a short part of the page text,
- the names of your folders.

The app does not send your personal details, API keys, browsing history or shopping cart.

The companies that receive this depend on the version and on your settings. OPEN: confirm the list before release.

- **Groq:** the app's built-in AI. Groq does not use this text to train its models. Groq may keep the text for up to 30 days to look into faults or abuse.
- **Google Gemini:** only if the build includes it. On Google's free plan, Google may use the text to improve its products, and people at Google may read it. The app tells you this before you say yes. If you want to avoid this, do not turn on AI, or use a paid key of your own. OPEN: whether Gemini is in the release.
- **OpenRouter, with Decart as the model provider:** only if the build includes it. The app asks only for the provider that does not store or train on the text.
- OPEN: Cloudflare Workers AI is listed in the AI notes but not in the list above. Decide whether it is in the release before publishing.

If you paste your own AI key, the text goes to that company under its own rules.

## Your own API keys

Keys you paste are stored encrypted on your phone. The app shows only the last 4 characters and does not write keys to its logs. OPEN: confirm whether saved keys go into a backup file.

## Backups

- A backup is made only when you choose it. It is protected by a password you choose (at least 10 characters).
- A backup can be opened only on the same phone it was made on. It does not open on a new phone or after a factory reset.
- The backup file is saved where you choose. Once it leaves the phone, it is your job to keep it safe.
- Forgetting the password means the backup cannot be opened. We cannot recover it.

## Sharing

- When you share a link or file to another app, that app gets it. Link Nest does not control what that app does with it.
- Link Nest does not add encryption to what you share. The chat or file app you use decides how it is protected.
- Links that Link Nest makes for sharing may point to a page on the developer's website. OPEN: confirm what that page records, and say so here.

## App lock

App lock asks for your fingerprint or your phone PIN when Link Nest opens. It is a screen lock, not encryption. Link Nest hides its screen in the recent apps list.

## Ads, analytics and tracking

Link Nest has no ads. It has no analytics and no crash-reporting service that sends data to us. It does not track you across other apps or websites.

## Permissions

- **Internet:** to open web pages and pictures you save, and to call an AI company when you say yes.
- **Network state:** to see if the phone is online, so saved links wait until it is.
- **Background work, wake lock, run after restart:** to finish saving links that are waiting, even when the app is closed, and to carry on after the phone restarts. These come from the background-work library the app uses. OPEN: confirm this wording against the release build.

Link Nest does not ask for your location, contacts, camera, microphone, or photos and files on your phone. Pictures are chosen with the phone's own picker.

## Children

Link Nest is for adults aged 18 and over. Do not use it if you are under 18.

## Deleting your data

- Uninstalling the app deletes the data on your phone.
- Inside the app you can erase your data (Settings, Shred). OPEN: confirm the exact wording of this option in the release.
- Data sent to an AI company is kept by that company under its own rules. Ask that company, or turn off AI.

## Changes

If this policy changes, the new version is shown here and in the app before the change applies. OPEN: say how the app tells people.
