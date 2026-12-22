# Play Console answers for Link Nest

Answers for the Play Console forms. Based on the merged release manifest of 22 Dec 2026 and the code. The build stops when a release APK asks for anything else (`checkReleaseApk`). OPEN items must be decided by the developer.

## Data safety form

**Does the app collect or share any of the required user data types?** Yes, only when the person turns on AI and agrees. Otherwise no data leaves the phone.

Play counts only data that leaves the phone. Link Nest has no server and collects nothing itself; the rows below are what goes to AI companies. Backups are encrypted files the person keeps; they hold the AI keys and personal details the person added.

| Question | Answer |
|---|---|
| Does the app have an account? | No |
| Is all user data encrypted in transit? | **No.** AI calls always use HTTPS. Pages are read over HTTPS first, but an old website without it is read over plain `http`, and the in-app browser opens `http` pages too. |
| Can users ask for their data to be deleted? | Yes, on the phone: uninstall, or erase in the app. Data held by an AI company follows that company's rules. In the app: Settings, "Delete everything" or "Choose what to delete". |
| Is the data required or optional? | Optional. AI is off until the person says yes. |
| Is the data shared with third parties? | Yes, only with AI companies, only after the person says yes: Groq, Google Gemini, OpenRouter with Decart. Cloudflare only with a key the person adds. |
| Is any data sold? | No |
| Ads | No ads |
| Analytics | None |

### Data types

| Play type | Collected | Shared | Why | Optional |
|---|---|---|---|---|
| Web links (URLs) | Yes, to AI when on | Yes, the address without query or fragment, to AI when on | App functionality | Yes (AI) |
| Page text, titles, descriptions | Yes, to AI when on | Yes, a short part, to AI when on | App functionality | Yes (AI) |
| Other user content (folder names) | Yes, to AI when on | Yes, to AI when on | App functionality | Yes (AI) |
| Personal info, financial info, health, location, contacts, photos, files, messages, calendar, app activity, device IDs | No | No | | |

OPEN: Play asks for a category for each type. The table above proposes "Web links", "Other user content". Check the wording when filling in the form.

Notes for the answer boxes:
- Purpose for all shared data: App functionality. Not advertising, not analytics, not personalisation.
- The data stays in the phone's own storage until the person saves it or chooses AI.
- Personal details and API keys are not sent to AI (see the privacy policy).

## Permissions (from the merged release manifest, one by one)

| Permission | Why the app needs it | Declared by |
|---|---|---|
| `android.permission.INTERNET` | Opens the web pages and pictures you save; calls an AI company when you say yes | App |
| `android.permission.ACCESS_NETWORK_STATE` | Sees whether the phone is online, so saved links wait until it is | App |
| `android.permission.FOREGROUND_SERVICE` | Lets the background-work library finish waiting saves. The app itself starts no foreground service | Library (WorkManager) |
| `android.permission.WAKE_LOCK` | Keeps the phone awake while a waiting save runs | Library (WorkManager) |
| `android.permission.RECEIVE_BOOT_COMPLETED` | Carries on waiting saves after the phone restarts | Library (WorkManager) |

Not in the manifest, so not requested: camera, microphone, location, contacts, calendar, storage or media read permissions, notifications (not declared), phone state, Bluetooth.

The release manifest also has `com.stashista.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. A library adds it to keep other apps out; it is ours alone (signature), asks the person nothing and does not go into the forms.

## Target audience and content

- Target age group: **18 and over** only. Do not pick any younger group.
- Not made for children. Not in the Designed for Families programme.
- Content rating: answer the questionnaire honestly. The app shows no adult content of its own; it opens websites the person chooses. The adult-site filter for creator pages is a safety feature. OPEN: rating answers for user-generated and web-link content.
- Government app, news app, health app, financial app: No.

## Other form answers

- App access: no login needed for any feature.
- Ads: No.
- Data deletion URL: OPEN. Play may ask for a web link. Say "delete in the app" if no web page is made.
- Privacy policy URL: OPEN. The policy in `docs/store/PRIVACY_POLICY.md` must be published at a public address first.
- Developer contact: `<contact address>` OPEN.
