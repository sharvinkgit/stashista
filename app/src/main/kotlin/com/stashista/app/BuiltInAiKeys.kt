package com.stashista.app

import android.content.Context
import com.stashista.core.ai.AiNotes
import com.stashista.core.ai.AiService
import com.stashista.core.ai.CompanyKey

/**
 * The AI keys packed into this build (docs/AI_PROVIDERS.md); empty when the build had no key file. Only Groq may have several.
 * These are plain strings in the APK: anyone can extract them, and hiding them better would only pretend otherwise. So billing
 * stays off on these accounts, and a key can be replaced on the phone (hidden key page) or in the next build.
 */
internal fun builtInAiKeys(): List<CompanyKey> = BuildConfig.AI_GROQ.split(',').mapNotNull { builtInKey(AiService.GROQ, it) } + listOfNotNull(
    builtInKey(AiService.GEMINI, BuildConfig.AI_GEMINI),
    builtInKey(AiService.CLOUDFLARE, BuildConfig.AI_CLOUDFLARE, BuildConfig.AI_CLOUDFLARE_ACCOUNT),
    builtInKey(AiService.OPENROUTER, BuildConfig.AI_OPENROUTER),
)

internal fun builtInKey(service: AiService, key: String, account: String = ""): CompanyKey? =
    if (key.isBlank() || !service.accepts(account)) null else CompanyKey(service, key, account)

/** Rest times and today's counts of the built-in keys. A file of its own: it holds no key, link or personal data. */
internal class PrefsAiNotes(context: Context) : AiNotes {
    private val prefs by lazy { context.getSharedPreferences("ai_notes", Context.MODE_PRIVATE) } // read on first use, off the main thread
    override fun get(name: String): Long = prefs.getLong(name, 0)
    override fun put(name: String, value: Long) = prefs.edit().putLong(name, value).apply()
}
