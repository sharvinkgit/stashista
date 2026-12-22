import org.gradle.api.GradleException

/**
 * The AI keys file (docs/AI_PROVIDERS.md). java.util.Properties would keep only the last of several GROQ lines, so it is read here.
 * Messages hold fixed names and line numbers only, never a value or an unknown name: a key pasted without its name would be one.
 */
class AiKeyFile(text: String, private val warn: (String) -> Unit) {
    private class Line(val number: Int, val name: String, val value: String)

    private val lines = text.removePrefix("\uFEFF").lines().mapIndexedNotNull { i, line ->
        LINE.matchEntire(line)?.let { Line(i + 1, it.groupValues[1], it.groupValues[2].trim().trim('"').trim()) }
    }.filter { it.value.isNotEmpty() }

    /** What the build packs, by name. GROQ holds all its keys with a comma between them. */
    val values: Map<String, String> = mapOf("GROQ" to groq().joinToString(",")) + SINGLE.associateWith(::single)

    private fun groq() = lines.filter { GROQ_NAME.matches(it.name) }
        .filter { line -> GROQ_KEY.matches(line.value).also { if (!it) warn("AI keys file, line ${line.number}: not the shape of a Groq key, skipped") } }
        .map { it.value }.distinct()

    private fun single(name: String): String {
        val found = lines.filter { it.name == name }
        if (found.size > 1) warn("$name appears more than once; the last one is used")
        val value = found.lastOrNull()?.value.orEmpty()
        // Only characters a key can have, so nothing can break out of the string in BuildConfig.
        if (!KEY.matches(value)) throw GradleException("$name in the AI keys file has a character that no key has. Paste only the key.")
        return value
    }

    private companion object {
        val SINGLE = listOf("GEMINI", "CLOUDFLARE", "CLOUDFLARE_ACCOUNT", "OPENROUTER")
        val LINE = Regex("""\s*([A-Z]+(?:_[A-Z0-9]+)*)(?:\s*[=:]|\s)(.*)""")
        val GROQ_NAME = Regex("""GROQ(_\d+)?""")
        val GROQ_KEY = Regex("gsk_[A-Za-z0-9]{20,}")
        val KEY = Regex("[A-Za-z0-9._-]*")
    }
}
