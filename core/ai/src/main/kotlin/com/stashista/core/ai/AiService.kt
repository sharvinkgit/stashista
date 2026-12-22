package com.stashista.core.ai


/**
 * The AI companies the app may talk to. Terms, limits and dates are in docs/AI_PROVIDERS.md: check them there before adding or
 * changing a row, and keep network_security_config.xml in step (a test compares them).
 *
 * One company, one key: several accounts at one company to get around its limits are never supported.
 * [companies] is everyone who receives the text, for the settings page. [models] is what the built-in key uses, best first.
 */
enum class AiService(
    val id: String,
    val companies: List<String>,
    val host: String,
    private val path: String,
    val keyPageUrl: String,
    val models: List<String>,
    val requestsPerMinute: Int, // just under the published limit
    val tokensPerMinute: Int?, // null = the company publishes none
    val maxTokensField: String = "max_completion_tokens",
    val extraBody: String = "{}",
    val keyPrefix: String? = null, // only a prefix the company itself documents
    val consentNote: String? = null, // shown when asking to send links there, e.g. that the text may be read or trained on
) {
    GROQ(
        "groq", listOf("Groq"), "api.groq.com", "/openai/v1", "https://console.groq.com/keys",
        listOf(ModelPick.GPT_OSS_20B, ModelPick.GPT_OSS_120B), // its qwen model is "preview, for evaluation only"
        requestsPerMinute = 9, tokensPerMinute = 7_500, keyPrefix = "gsk_",
    ),
    CLOUDFLARE(
        "cloudflare", listOf("Cloudflare"), "api.cloudflare.com", "/client/v4/accounts/$ACCOUNT/ai/v1",
        "https://dash.cloudflare.com/?to=/:account/ai/workers-ai", listOf("@cf/google/gemma-4-26b-a4b-it"),
        requestsPerMinute = 270, tokensPerMinute = null,
        extraBody = """{"chat_template_kwargs":{"enable_thinking":false}}""",
    ),
    OPENROUTER(
        "openrouter", listOf("OpenRouter", "Decart"), "openrouter.ai", "/api/v1", "https://openrouter.ai/settings/keys",
        listOf("z-ai/glm-5.3:free"),
        requestsPerMinute = 18, tokensPerMinute = null, maxTokensField = "max_tokens",
        // Only the named company may run the model, and only without keeping or training on the text.
        extraBody = """{"reasoning":{"effort":"low"},"provider":{"only":["decart"],"zdr":true,"data_collection":"deny"}}""",
        keyPrefix = "sk-or-v1-",
    ),
    ;

    val needsAccount: Boolean get() = ACCOUNT in path

    /** Cloudflare's account id becomes part of the address and so may hold only letters and digits. */
    fun accepts(account: String): Boolean =
        !needsAccount || (account.isNotEmpty() && account.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' })

    /** Always https on this company's own host. */
    fun baseUrl(account: String = ""): String {
        require(accepts(account)) { "account id needed for $id" }
        return "https://$host" + path.replace(ACCOUNT, account)
    }

    companion object {
        fun byId(id: String): AiService? = entries.firstOrNull { it.id == id }
    }
}

/** A key together with the only company it may be sent to. It is never shown, logged or put in a message. */
class CompanyKey(val service: AiService, internal val secret: String, internal val account: String = "") {
    override fun toString() = "CompanyKey(${service.id})"

    companion object {
        /** Reads a key saved on the phone, see `AiKeyChoice.secret`. Null when the part that names the account is missing or odd. */
        fun of(service: AiService, saved: String): CompanyKey? {
            if (!service.needsAccount) return CompanyKey(service, saved)
            val account = saved.substringBefore(':', "")
            return if (service.accepts(account)) CompanyKey(service, saved.substringAfter(':'), account) else null
        }
    }
}

private const val ACCOUNT = "{account}"
