# AI companies behind the built-in keys (T5-30)

Checked 22 Dec 2026 on each company's own pages. Limits and terms change: check again before a release and before adding a company.
The one table in code is `AiService` (`:core:ai`). `network_security_config.xml` must list the same hosts; a test compares them.

## Where to put the keys

File `~/.stashista/ai-keys.properties` (on Windows `C:\Users\<name>\.stashista\ai-keys.properties`), outside the repository:

```
GROQ=
CLOUDFLARE=
CLOUDFLARE_ACCOUNT=
OPENROUTER=
```

- Paste only the key after `=`. An empty or missing line leaves that company out. Without the file the app builds, and AI needs a person's own key.
- **One account and one key per company.** If a name appears twice, the build uses the last one and says so. More Groq keys do not help: the limit
  belongs to the account, and Groq forbids several accounts to get around it ([policy](https://console.groq.com/docs/legal/ai-policy)).
- `GEMINI`, `CEREBRAS` and `MISTRAL` lines are ignored, so those keys never reach the APK. The reasons are below.
- **Cloudflare:** make the token with "Create a Workers AI API Token" ([guide](https://developers.cloudflare.com/workers-ai/get-started/rest-api/)).
  Never paste a wider token or the global key: whoever extracts it could change the whole Cloudflare account. Stay on the Workers **Free** plan.
- **Billing stays off everywhere.** Anyone can extract these keys from the APK. With billing off the worst case is that AI stops until the key is replaced.
- Another file for a test build: `-Pstashista.aiKeys=<path>`. The build output and Gradle's cache on this computer contain the keys; do not share them.

## Used

| | Groq | Cloudflare Workers AI | OpenRouter |
|---|---|---|---|
| Address | `api.groq.com/openai/v1` | `api.cloudflare.com/client/v4/accounts/<id>/ai/v1` | `openrouter.ai/api/v1` |
| Model for built-in keys | `openai/gpt-oss-20b`, then `openai/gpt-oss-120b` | `@cf/google/gemma-4-26b-a4b-it`, thinking off | `z-ai/glm-5.3:free`, run by Decart |
| JSON mode | yes | in the model's input schema; not on the JSON mode page | yes |
| Free limit, for the whole account | per model: 10 requests a minute, 100 a day, 8,000 tokens a minute, 200,000 a day ([limits](https://console.groq.com/docs/rate-limits)) | 10,000 neurons a day until 00:00 UTC, 300 requests a minute ([price](https://developers.cloudflare.com/workers-ai/platform/pricing/), [limits](https://developers.cloudflare.com/workers-ai/platform/limits/)) | 20 requests a minute, 50 a day ([limits](https://openrouter.ai/docs/api/reference/limits)) |
| May an app's users use it? | yes: agreement 3.1, "make the Cloud Services … available to End Users through your Customer Applications" ([agreement](https://console.groq.com/docs/legal/services-agreement)) | yes: you answer for "your agents and end users" ([terms](https://www.cloudflare.com/service-specific-terms-developer-platform/)) | yes: terms 5.1 speak of "your customers (to the extent you incorporate the Service into your own products and services)" ([terms](https://openrouter.ai/terms)) |
| Trains on the text? | no; may be logged up to 30 days to look into faults or abuse ([data](https://console.groq.com/docs/your-data)). Switch on Zero Data Retention in the account | no, and not kept ([data](https://developers.cloudflare.com/workers-ai/platform/data-usage/)) | the app allows only Decart and only without storing or training (`provider` in the request); OpenRouter lists that endpoint as zero retention ([list](https://openrouter.ai/api/v1/endpoints/zdr)) |

**What the terms say about keys inside an app.** Not one of the three forbids it in its contract, and none recommends it:
Groq's guide says "Never embed keys in frontend code" ([guide](https://console.groq.com/docs/production-readiness/security-onboarding)) and its agreement
makes the customer responsible for the key; Cloudflare (2.3) and OpenRouter make the customer responsible for keeping keys confidential. Any of
them may switch off a key it finds in an APK. The clean way is a small server that holds the keys.

**Not read:** Decart's own terms (<https://cogito.decart.ai/legal/terms>) load only in a browser. OpenRouter makes its customer responsible for them, so
read them before a release with an OpenRouter key.

Groq marks `qwen/qwen3.8-27b` as preview, "for evaluation purposes only"; built-in keys leave it out. A person's own Groq key still uses it.

## Left out

| Company | Why |
|---|---|
| Google Gemini | "not for consumer use", not for apps "likely to be accessed by individuals under the age of 18", and free text is used for training and may be read by people ([terms](https://ai.google.dev/gemini-api/terms)). Keys must be kept confidential ([API terms](https://developers.google.com/terms), 4b), and the key page says not to put them in mobile apps. The free limits are shown only inside an account |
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
| Groq and Cloudflare | about 1,000 | about 2,800 | 10 to 20 each | 2 to 5 each |
| all three | about 1,100 | about 3,000 | 11 to 20 each | 2 to 6 each |

Fair use holds each phone to 20 links a day and 5 a minute (`BuiltInAi.kt`). What does not fit waits in the queue with its basic sorting; saving is never held back.

## How a key is chosen

1. Keys saved on the phone, in the person's order, for any company above. No fair-use limit.
2. Built-in keys. Each phone draws a random order of companies once and keeps it.
3. 429: that model rests until the time the company names, plus a random extra. No time named, or a server error: 1, 2, 4 … minutes, up to 6 hours, also random.
   Rejected key: off for a day. Then the next company. No connection to any: try again later.
4. Nothing left: the links wait and lose no attempt.

A saved key uses the existing `provider` column of `api_keys`; no database change is needed. Cloudflare's account id is sealed together with the key as `account:key`
(`AiKeyChoice.secret`).
