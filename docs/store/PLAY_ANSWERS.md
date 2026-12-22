# Play Console answers for Link Nest

Answers for the Play Console forms. Based on the merged debug manifest (`app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml`, built 22 Dec 2026) and the code. Re-check the release manifest before filling in the forms. OPEN items must be decided by the developer.

## Data safety form

**Does the app collect or share any of the required user data types?** Yes, only when the person turns on AI and agrees. Otherwise no data leaves the phone.

Play counts data that leaves the phone as "shared". Link Nest itself collects nothing.

| Question | Answer |
|---|---|
| Does the app have an account? | No |
| Is all user data encrypted in transit? | OPEN. AI calls and page loads use HTTPS. The app also allows plain `http` for saved links (old shops need it), so "yes" is not true for every request. Decide the wording before answering. |
| Can users ask for their data to be deleted? | Yes, on the phone: uninstall, or erase in the app. Data held by an AI company follows that company's rules. OPEN: confirm the erase option wording. |
| Is the data required or optional? | Optional. AI is off until the person says yes. |
| Is the data shared with third parties? | Yes, only with AI companies, only after the person says yes (see below). |
| Is any data sold? | No |
| Ads | No ads |
| Analytics | None |

### Data types

| Play type | Collected | Shared | Why | Optional |
|---|---|---|---|---|
| Web links (URLs) | Yes (on the phone) | Yes, the address without query or fragment, to AI when on | App functionality | Yes (AI) |
| Page text, titles, descriptions | Yes (on the phone) | Yes, a short part, to AI when on | App functionality | Yes (AI) |
| Other user content (folder names) | Yes (on the phone) | Yes, to AI when on | App functionality | Yes (AI) |
| Personal info, financial info, health, location, contacts, photos, files, messages, calendar, app activity, device IDs | No | No | | |

OPEN: Play asks for a category for each type. The table above proposes "Web links", "Other user content". Check the wording when filling in the form.

Notes for the answer boxes:
- Purpose for all shared data: App functionality. Not advertising, not analytics, not personalisation.
- The data stays in the phone's own storage until the person saves it or chooses AI.
- Personal details and API keys are not sent to AI (see the privacy policy).

## Permissions (from the merged manifest, one by one)

| Permission | Why the app needs it | Declared by |
|---|---|---|
| `android.permission.INTERNET` | Opens the web pages and pictures you save; calls an AI company when you say yes | App |
| `android.permission.ACCESS_NETWORK_STATE` | Sees whether the phone is online, so saved links wait until it is | App |
| `android.permission.FOREGROUND_SERVICE` | Lets the background-work library finish waiting saves. The app itself starts no foreground service | Library (WorkManager). OPEN: confirm |
| `android.permission.WAKE_LOCK` | Keeps the phone awake while a waiting save runs | Library (WorkManager). OPEN: confirm |
| `android.permission.RECEIVE_BOOT_COMPLETED` | Carries on waiting saves after the phone restarts | Library (WorkManager). OPEN: confirm |

Not in the manifest, so not requested: camera, microphone, location, contacts, calendar, storage or media read permissions, notifications (not declared), phone state, Bluetooth.

The debug manifest also has `com.stashista.app.debug.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. This is an internal, app-only permission, not a user permission. OPEN: confirm it is absent from the release manifest and not listed in the forms.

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
