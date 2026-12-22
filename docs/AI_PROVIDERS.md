# AI companies behind the built-in keys (T5-30, T5-31)

Checked 22 Dec 2026 on each company's own pages. Limits and terms change: check again before a release and before adding a company.
**The app is a private test for under 50 invited adults. Read every company's rules again before any wider release**, Google's first.
The one table in code is `AiService` (`:core:ai`). `network_security_config.xml` must list the same hosts; a test compares them.

## Where to put the keys

File `~/.stashista/ai-keys.properties` (on Windows `C:\Users\<name>\.stashista\ai-keys.properties`), outside the repository:

```
GROQ=
GROQ=
GEMINI=
CLOUDFLARE=
CLOUDFLARE_ACCOUNT=
OPENROUTER=
```

- Paste only the key after `=`. An empty or missing line leaves that company out. Without the file the app builds, and AI needs a person's own key.
- **Groq may have several keys**: repeat the `GROQ=` line, or write `GROQ_1`, `GROQ_2` … Empty and repeated values are skipped. A value that is not
  `gsk_` and at least 20 letters or digits is skipped too; the build then names the line number, never the value.
- **All Groq keys must belong to one Groq organisation.** They are spares for a key that is switched off, not more limit: the limit belongs to the
  organisation ([limits](https://console.groq.com/docs/rate-limits)), and Groq forbids going past it "by registering multiple accounts or orchestrating
  usage between multiple organizations" ([policy](https://console.groq.com/docs/legal/ai-policy)).
- **One key for every other company.** If a name appears twice, the build uses the last one and says so. `CEREBRAS` and `MISTRAL` lines are
  ignored, so those keys never reach the APK. The reasons are below.
- **Gemini:** make the key in [AI Studio](https://aistudio.google.com/apikey) in a project of its own **without a billing account**.
- **Cloudflare:** make the token with "Create a Workers AI API Token" ([guide](https://developers.cloudflare.com/workers-ai/get-started/rest-api/)).
  Never paste a wider token or the global key: whoever extracts it could change the whole Cloudflare account. Stay on the Workers **Free** plan.
- **Billing stays off everywhere.** Anyone can extract these keys from the APK. With billing off the worst case is that AI stops until the key is replaced.
- Another file for a test build: `-Pstashista.aiKeys=<path>`. The build output and Gradle's cache on this computer contain the keys; do not share them.

## Used

| | Groq | Google Gemini | Cloudflare Workers AI | OpenRouter |
|---|---|---|---|---|
| Address | `api.groq.com/openai/v1` | `generativelanguage.googleapis.com/v1beta`, Google's own `generateContent` | `api.cloudflare.com/client/v4/accounts/<id>/ai/v1` | `openrouter.ai/api/v1` |
| Model for built-in keys | `openai/gpt-oss-20b`, then `openai/gpt-oss-120b` | `gemini-3.5-flash-lite`: stable, free of charge on the free tier ([price](https://ai.google.dev/gemini-api/docs/pricing)), no shutdown date announced ([list](https://ai.google.dev/gemini-api/docs/deprecations)) | `@cf/google/gemma-4-26b-a4b-it`, thinking off | `z-ai/glm-5.3:free`, run by Decart |
| JSON mode | yes | yes, `responseMimeType` ([reference](https://ai.google.dev/api/generate-content)) | in the model's input schema; not on the JSON mode page | yes |
| Free limit, for the whole account | per model: 10 requests a minute, 100 a day, 8,000 tokens a minute, 200,000 a day ([limits](https://console.groq.com/docs/rate-limits)) | **not published**: shown only inside the account; per project, not per key; the day ends at midnight Pacific time ([limits](https://ai.google.dev/gemini-api/docs/rate-limits)). The app sends at most 5 requests a minute per phone (our guess) and rests after a 429 | 10,000 neurons a day until 00:00 UTC, 300 requests a minute ([price](https://developers.cloudflare.com/workers-ai/platform/pricing/), [limits](https://developers.cloudflare.com/workers-ai/platform/limits/)) | 20 requests a minute, 50 a day ([limits](https://openrouter.ai/docs/api/reference/limits)) |
| May an app's users use it? | yes: agreement 3.1, "make the Cloud Services … available to End Users through your Customer Applications" ([agreement](https://console.groq.com/docs/legal/services-agreement)) | **not for this kind of app in general**, see below | yes: you answer for "your agents and end users" ([terms](https://www.cloudflare.com/service-specific-terms-developer-platform/)) | yes: terms 5.1 speak of "your customers (to the extent you incorporate the Service into your own products and services)" ([terms](https://openrouter.ai/terms)) |
| Trains on the text? | no; may be logged up to 30 days to look into faults or abuse ([data](https://console.groq.com/docs/your-data)). Switch on Zero Data Retention in the account | **yes**: free use may "improve, and develop Google products", and "human reviewers may read" it ([terms](https://ai.google.dev/gemini-api/terms#data-use-unpaid)). The app says so before it asks for a yes | no, and not kept ([data](https://developers.cloudflare.com/workers-ai/platform/data-usage/)) | the app allows only Decart and only without storing or training (`provider` in the request); OpenRouter lists that endpoint as zero retention ([list](https://openrouter.ai/api/v1/endpoints/zdr)) |

### Gemini: what its rules say

Google's terms (effective 23 March 2026, [text](https://ai.google.dev/gemini-api/terms)) do not fit a public app. The user chose
Gemini for the private test only (REDESIGN, answer 10). A small test does not change the first point below; Google may still switch the key off for it.

- **Consumer use:** the API "is for developers building with Google AI models for professional or business purposes, **not for consumer use**".
- **18+:** the person who makes the key must be 18, and the app may not be "directed towards or … likely to be accessed by individuals under the age
  of 18". The app does not check anyone's age: invite adults only.
- **Personal data:** "Do not submit sensitive, confidential, or personal information to the Unpaid Services." The app sends only what `AiItem` holds
  (title, address without query, description, a short page text, folder names), but a title or folder name can still be personal.
- **Regions:** India is on the list ([regions](https://ai.google.dev/gemini-api/docs/available-regions)). For people in the European Economic Area,
  Switzerland or the United Kingdom only the paid service is allowed: do not give the test app to anyone there.
- **Key in the app:** "Do not hardcode API keys directly in web or mobile apps" ([key page](https://ai.google.dev/gemini-api/docs/api-key)). Google
  blocks keys it finds leaked. Gemini then stops and the other companies go on.

**Why not Google's OpenAI-compatible address:** its page shows JSON answers only with a full schema, and new keys (they start with `AQ.`) were
[refused there](https://discuss.ai.google.dev/t/140545) with no fix announced. `generateContent` takes the key in the `x-goog-api-key` header, never in the address.

### Keys inside an app

Not one of the other three forbids it in its contract, and none recommends it:
Groq's guide says "Never embed keys in frontend code" ([guide](https://console.groq.com/docs/production-readiness/security-onboarding)) and its agreement
makes the customer responsible for the key; Cloudflare (2.3) and OpenRouter make the customer responsible for keeping keys confidential. Any of
them may switch off a key it finds in an APK. The clean way is a small server that holds the keys.

**Not read:** Decart's own terms (<https://cogito.decart.ai/legal/terms>) load only in a browser. OpenRouter makes its customer responsible for them, so
read them before a release with an OpenRouter key.

Groq marks `qwen/qwen3.8-27b` as preview, "for evaluation purposes only"; built-in keys leave it out. A person's own Groq key still uses it.

## Left out

| Company | Why |
|---|---|
| Cerebras | No free plan: 5 dollars of credit for 30 days, after adding a payment method ([limits](https://inference-docs.cerebras.ai/support/rate-limits)) |
| Mistral | The free mode has "no API usage"; requests fail with 402 ([limits](https://docs.mistral.ai/admin/billing-usage/usage-limits)) |
| Z.ai (GLM-4.7-Flash is free) | Terms: "do not expose your key(s) in browser or other client-side code" ([terms](https://docs.z.ai/legal-agreement/terms-of-use)) |
| SambaNova | 20 requests a day; "evaluation purposes … should not be used in production" ([limits](https://docs.sambanova.ai/docs/en/models/rate-limits)) |
| NVIDIA | Trial only, "without use … in production" ([terms](https://assets.ngc.nvidia.com/products/api-catalog/legal/NVIDIA%20API%20Trial%20Terms%20of%20Service.pdf)) |
| Cohere | Trial keys: 1,000 calls a month ([limits](https://docs.cohere.com/docs/rate-limits)) |

**Best next step, needs a decision: OVHcloud AI Endpoints.** It answers without any key, 2 requests a minute **per internet address** and model, and does not
store the text ([guide](https://docs.ovhcloud.com/en/guides/public-cloud/ai-machine-learning/ai-endpoints-getting-started)). So the limit grows with the
number of phones and there is nothing to extract. Its conditions (6.4) require each user to accept them first
([conditions](https://storage.gra.cloud.ovh.net/v1/AUTH_325716a587c64897acbef9a4a4726e38/contracts/48743bf-AI_Endpoints-ALL-1.1.pdf)), so it needs a
clear "I accept" with a link on the AI page. Not built.

## What the limits give per day

Measured on 16 Dec 2026: 5 links use about 2,000 tokens, 20 links about 5,200. The Cloudflare numbers are worked out from its price list with an
assumed split of those tokens (three quarters sent, one quarter answered), so treat them as rough.

| Keys in the build | Every link sent alone | Links in groups of 5 | 100 people | 500 people |
|---|---|---|---|---|
| Groq only | about 200 links | about 1,000 links | 2 to 10 links each | 0 to 2 each |
| Groq and Cloudflare | about 900 | about 2,300 | 9 to 20 each | 2 to 5 each |
| Groq, Cloudflare, OpenRouter | about 1,000 | about 2,500 | 10 to 20 each | 2 to 5 each |

Gemini adds to each row, but nobody can say how much: see the limit in AI Studio. The Groq row counts both
of its models, because Groq limits each model on its own.

Fair use holds each phone to 20 links a day and 5 a minute (`BuiltInAi.kt`). What does not fit waits in the queue with its basic sorting; saving is never held back.

## How a key is chosen

1. Keys saved on the phone, in the person's order, for any company above. No fair-use limit.
2. Built-in keys. **Groq first**, then the other companies the person agreed to, in an order each phone draws once and keeps.
3. What happens after a refusal:
   - **Key rejected (401, or an answer that names the key):** that key is off for a day. **403 without a reason:** off for 1, 2, 4 … minutes, up to
     6 hours, because it can also be the network. Either way the **next key of the same company** is tried.
   - **Limit reached (429, or our own count for the minute): the whole company rests with all its keys**, until the time it names plus a random
     extra, else 1, 2, 4 … minutes up to 6 hours. Then the **next company**.
     Groq publishes a limit for each model, so there its second model is asked first, with the same key. Never another key of the same company: that would be getting around the limit.
   - Server error: that model rests in the same growing way, then the next company. No connection to any: try again later.
4. Nothing left: the links wait and lose no attempt. A group of 5 that no company could answer loses one attempt; the links behind it lose none.

A person's **own** keys still work as in v1.2: after a 429 their next saved key is tried (MASTER_PROMPT section 9).

A saved key uses the existing `provider` column of `api_keys`; no database change is needed. Cloudflare's account id is sealed together with the key as `account:key`
(`AiKeyChoice.secret`).

## Decart's own terms (read 22 Dec 2026, [API terms](https://cogito.decart.ai/legal/terms.pdf), 1 June 2026)

- Building the API into an app for its end users is allowed; reselling the API is not. No ban on consumer use and no age or region rule was found.
- It says input and output are not used for training and not kept for other commercial purposes.
- The developer must keep keys safe (ours can be read from the APK: known risk), keep sensitive data out, get consent for personal data, and tell end
  users that AI can be wrong and that Decart is not responsible for the app. The AI page and first start must say this in all three languages.
