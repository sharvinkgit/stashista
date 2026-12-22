# Privacy policy for Link Nest

Last updated: <date> OPEN

Link Nest is an Android app. It saves, sorts and shares links. This page says what the app does with your data.

**Short version:** Link Nest has no account and no server of its own. Your links, folders and settings stay on your phone. The app does not show ads and does not measure you. Some features send some text to outside AI companies, but only if you say yes first.

## Who is responsible

The developer of Link Nest. Contact: `<contact address>` OPEN (a real address must be added before publishing).

## No account

You do not sign up and do not give an email address or phone number to use the app.

## What stays on your phone

- Your links, titles, folders, collections and settings, and your own copies of the pictures and files you add.
- The pages you visited in the in-app browser (the newest 1,000), and the cookies and data those websites store.
- Personal details you type in the app, which are stored encrypted.
- API keys you paste into the app, which are stored encrypted with the Android Keystore.

The developer cannot see this data. We do not run a server that stores it.

## What the app loads from the internet

- To save a link, the app opens the web page itself, the same way your browser would. It reads the title, description, prices and pictures from that page. Later it may read public pages of shops and creators you saved again, to refresh prices, names and pictures.
- Pictures you see in the app are loaded from the websites themselves.
- The app does not send your links or data to us to do this.
- For this reading the app sends no cookies and no logins. It tries the secure address (`https`) first. An old website that has none is read over plain `http`; others on the same network can see that.
- **In-app browser:** works like any browser. Websites you open there can keep cookies and logins until you clear the history. Words you type that are not an address are searched with DuckDuckGo. Android's Safe Browsing (by Google) checks pages for known dangers.
- **Fill:** puts the details you typed into a form only on a secure page, only after you see and confirm each value. That website then has them.

## AI features (off until you say yes)

AI is off when you install the app. You can turn it on in Settings. Before it runs for the first time, the app asks you to agree.

If you agree, the app sends these things to the AI companies named on the screen:

- the page title,
- the link address, without anything after `?` or `#`,
- the page description,
- a short part of the page text,
- the names of your folders.

The app does not send your personal details, API keys, browsing history or shopping cart.

The companies that receive this depend on the version and on your settings. Each company is named on the screen before you say yes, and the AI sorting page lets you switch off every company except Groq.

- **Groq:** the app's built-in AI. Groq does not use this text to train its models. Groq may keep the text for up to 30 days to look into faults or abuse.
- **Google Gemini:** part of the app's built-in AI. On Google's free plan, Google may use the text to improve its products, and people at Google may read it. The app tells you this before you say yes. If you want to avoid this, do not turn on AI, or switch Google Gemini off on the AI sorting page.
- **OpenRouter, with Decart as the model provider:** only if the build includes it. The app asks only for the provider that does not store or train on the text.
- **Cloudflare Workers AI:** supported, but this version has no built-in key for it, so it gets nothing unless you add a key of your own. Cloudflare does not keep the text or train on it.

If you paste your own AI key, the text goes to that company under its own rules.

## Your own API keys

Keys you paste are stored encrypted on your phone. The app never shows a saved key again and does not write keys to its logs. If you make a backup, your keys are in it, encrypted (see Backups).

## Backups

- A backup is made only when you choose it. It is encrypted with a password you choose (at least 10 characters).
- It holds everything except the files you added: links, folders, collections, settings, browsing history, the personal details for forms and the AI keys you added. The keys built into the app are not in it.
- Exporting links as a bookmarks or table file is different: that file is **not** encrypted and holds your links, names and tags.
- Android's own cloud backup and phone-to-phone copy are switched off for this app.
- A backup can be opened only on the same phone it was made on. It does not open on a new phone or after a factory reset.
- The backup file is saved where you choose. Once it leaves the phone, it is your job to keep it safe.
- Forgetting the password means the backup cannot be opened. We cannot recover it.

## Sharing

- When you share a link or file to another app, that app gets it. Link Nest does not control what that app does with it.
- Link Nest does not add encryption to what you share. The chat or file app you use decides how it is protected.
- This version shares the plain link. It does not yet make links to a page of the developer's website. OPEN: when that page goes online, say here that its host (GitHub Pages) sees the visitor's internet address; the page itself has no cookies and no tracking.

## App lock

App lock is off until you switch it on. It asks for your fingerprint or your phone PIN when Link Nest opens. It is a screen lock, not encryption. While it is on, or when you switch on "Hide in recent apps", the picture in the recent apps list is hidden.

## Ads, analytics and tracking

Link Nest has no ads. It has no analytics and no crash-reporting service that sends data to us. It does not track you across other apps or websites.

## Permissions

- **Internet:** to open web pages and pictures you save, and to call an AI company when you say yes.
- **Network state:** to see if the phone is online, so saved links wait until it is.
- **Foreground service, wake lock, run after restart:** to finish saving links that are waiting, even when the app is closed, and to carry on after the phone restarts. These come from the background-work library the app uses. The app shows no permission questions.

Link Nest does not ask for your location, contacts, camera, microphone, or photos and files on your phone. Pictures are chosen with the phone's own picker.

## Children

Link Nest is for adults aged 18 and over. Do not use it if you are under 18.

## Deleting your data

- Uninstalling the app deletes the data on your phone.
- Inside the app: Settings, "Delete everything" or "Choose what to delete".
- Data sent to an AI company is kept by that company under its own rules. Ask that company, or turn off AI.

## Changes

If this policy changes, the new version is shown here and in the app before the change applies. OPEN: say how the app tells people.
