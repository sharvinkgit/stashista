package com.stashista.core.ai

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.PriceText
import com.stashista.core.model.UrlUtils
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

/**
 * Reads a provider's answer like any stranger's input (SECURITY_PLAN 9.4): one JSON object, only the fields asked for,
 * only the item numbers that were sent, every item checked alone. A field that fails is dropped; an item with nothing
 * left gets no answer and stays queued.
 */
internal object AiAnswerCheck {
    const val MAX_FOLDERS = 2
    private const val MAX_TITLE_WORDS = 8
    private const val MAX_TITLE_CHARS = 80
    private const val MAX_DESCRIPTION_WORDS = 15
    private const val MAX_DESCRIPTION_CHARS = 200
    private const val MAX_CONTENT = 100_000
    private const val MAX_DEPTH = 16
    private const val MAX_STARTS = 8
    private const val MAX_RESULTS = 40 // twice the largest batch: more than that is not an answer to our question
    private val HANDLE = Regex("""[A-Za-z0-9._\-]{1,40}""")
    private val ODD = Regex("""[\p{Cc}\p{Cf}\p{Zl}\p{Zp}\p{Co}\p{Cn}]""")
    private val INDIC_JOINER = Regex("(?<=[\u0900-\u0DFF])[\u200C\u200D]") // Hindi and Marathi spelling
    private val CURRENCY = Regex("""[A-Z]{3}""")
    private const val MAX_SHOP_PRICE = 10_000_000.0

    class Checked(val answer: AiAnswer, val raw: String)

    /** Answer number (1-based position in the request) to its checked answer. */
    fun check(job: AiJob, content: String, items: List<AiItem>, knownFolders: List<String>): Map<Int, Checked> {
        val results = extractObject(content)?.optJSONArray("results") ?: return emptyMap()
        val out = HashMap<Int, Checked>()
        for (i in 0 until minOf(results.length(), MAX_RESULTS)) {
            val o = results.optJSONObject(i) ?: continue
            val raw = o.opt("n")
            val n = (if (raw is Int || raw is Long) (raw as Number).toLong() else null)?.takeIf { it in 1..items.size }?.toInt() ?: continue
            if (n in out) continue // an unknown, odd or repeated number is ignored
            checkOne(job, o, items[n - 1], knownFolders, items.size)?.let { out[n] = Checked(it, o.toString()) }
        }
        return out
    }

    /** One item, alone: nothing another item says can change the result. Null = nothing usable. */
    fun checkOne(job: AiJob, o: JSONObject, item: AiItem, knownFolders: List<String>, batchSize: Int = 1): AiAnswer? = try {
        val text = sentText(job, item, batchSize) // only what was sent counts as "written in the page"
        val amounts = writtenAmounts(text)
        val priceOk = item.category != LinkCategory.SOCIAL
        val hint = PriceText.dominantCurrency(text)
        val price = if (priceOk) price(o.opt("price"), amounts, hint) else null
        val answer = if (job == AiJob.PRICE) {
            AiAnswer(
                price = price,
                originalPrice = price?.let { p -> price(o.opt("originalPrice"), amounts, PriceText.symbolIn(p) ?: hint)?.takeIf { PriceText.isHigher(it, p) } },
                soldOut = o.opt("soldOut") as? Boolean,
            )
        } else {
            val shop = o.optJSONObject("shop")?.takeIf { item.wantsShopRange }
            val creator = o.optJSONObject("creator")?.takeIf { item.wantsCreator }
            val range = shop?.let { shopRange(it, amounts) }
            val handle = creator?.let { handle(it.opt("handle"), text) }
            AiAnswer(
                title = words(o.opt("title"), MAX_TITLE_WORDS, MAX_TITLE_CHARS),
                description = words(o.opt("description"), MAX_DESCRIPTION_WORDS, MAX_DESCRIPTION_CHARS),
                folders = folders(o.opt("folders"), item, knownFolders),
                isProduct = if (item.category == LinkCategory.SOCIAL) null else o.opt("isProduct") as? Boolean,
                price = price,
                shopMin = range?.first, shopMax = range?.second, shopCurrency = range?.let { shop?.currency() },
                creatorHandle = handle,
                creatorName = creator?.let { name(it.opt("name"), handle) },
            )
        }
        // a social link is never a product, whatever the model says
        answer.takeIf { it != AiAnswer() }?.let { if (item.category == LinkCategory.SOCIAL && job == AiJob.SORT) it.copy(isProduct = false) else it }
    } catch (e: JSONException) {
        null
    }

    // --- fields ---

    private val HOST_PATH = Regex("""\b[\w-]+(\.[\w-]+)*\.[a-z]{2,}/""", RegexOption.IGNORE_CASE)

    private fun words(raw: Any?, maxWords: Int, maxChars: Int): String? {
        val text = AiPrompts.clean(raw as? String ?: return null).trim('"', '\'', '“', '”').trim()
        if (text.isEmpty() || "://" in text || "www." in text.lowercase(Locale.ROOT) || HOST_PATH.containsMatchIn(text)) return null // no links
        val cut = text.split(' ').take(maxWords).joinToString(" ")
        return cut.take(cut.offsetByCodePoints(0, minOf(maxChars, cut.codePointCount(0, cut.length)))).trim().takeIf { it.isNotEmpty() }
    }

    private fun folders(raw: Any?, item: AiItem, known: List<String>): List<String> {
        val values = (raw as? JSONArray)?.let { a -> (0 until minOf(a.length(), 10)).mapNotNull { a.opt(it) as? String } } ?: return emptyList()
        val own = item.folders.map { it.lowercase(Locale.ROOT) }.toSet()
        return values.mapNotNull { path ->
            if (ODD.containsMatchIn(path.replace(INDIC_JOINER, ""))) return@mapNotNull null // zero-width, bidi, line separators, private use: refused, not repaired
            val normal = FolderNormalizer.normalizePath(path).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val spelled = known.firstOrNull { it.equals(normal, ignoreCase = true) } ?: normal // an existing folder keeps its spelling
            spelled.takeIf { allowedRoot(item, it) && it.lowercase(Locale.ROOT) !in own }
        }.distinctBy { it.lowercase(Locale.ROOT) }.take(MAX_FOLDERS)
    }

    /** A folder must fit the link: social stays under its own app, a reel under Reels, nothing else goes under Social. */
    fun allowedRoot(item: AiItem, path: String): Boolean = when (item.category) {
        LinkCategory.SOCIAL -> {
            val app = UrlUtils.socialAppFor(item.url)
            val base = if (app != null) "${FolderNormalizer.ROOT_SOCIAL}/$app" else FolderNormalizer.ROOT_SOCIAL
            FolderNormalizer.isSameOrDescendant(path, if (item.isReel) FolderNormalizer.INSTAGRAM_REELS else base)
        }
        LinkCategory.PRODUCT -> FolderNormalizer.isSameOrDescendant(path, FolderNormalizer.SHOPPING_PRODUCTS)
        LinkCategory.WEBSITE -> FolderNormalizer.isSameOrDescendant(path, FolderNormalizer.ROOT_WEBSITES)
    }

    /** What the provider was shown: title, description and text, cut exactly as in the request. */
    private fun sentText(job: AiJob, item: AiItem, batchSize: Int): String =
        listOf(
            AiPrompts.clean(item.title).take(AiPrompts.MAX_TITLE), AiPrompts.clean(item.description).take(AiPrompts.MAX_DESCRIPTION),
            AiPrompts.compact(item.text, AiPrompts.textBudget(job, item, batchSize)),
        ).joinToString("\n")

    private val NUMBER = Regex("""\d[\d.,\s]*\d|\d""")

    /** Every amount written in [text]; a run like "1 299" counts whole and piece by piece. */
    private fun writtenAmounts(text: String): List<Double> = NUMBER.findAll(text).take(500).flatMap { m ->
        listOf(m.value.filterNot(Char::isWhitespace)) + m.value.split(Regex("""\s+""")).filter { it.isNotEmpty() }
    }.mapNotNull { PriceText.parseAmount(it)?.toDouble() }.toList()

    private fun inPage(amount: Double, amounts: List<Double>) = amounts.any { kotlin.math.abs(it - amount) <= 0.01 }

    /** A price that parses and whose amount is written in the page text (a model must not invent one). */
    private fun price(raw: Any?, amounts: List<Double>, hint: String?): String? {
        val asText = when (raw) {
            is String -> raw
            is Number -> raw.toString()
            else -> return null
        }.take(40)
        val parsed = PriceText.parse(asText, hint) ?: return null
        val amount = PriceText.amountOf(parsed) ?: return null
        return parsed.takeIf { inPage(amount, amounts) }
    }

    private fun shopRange(o: JSONObject, amounts: List<Double>): Pair<Double, Double>? {
        fun num(k: String) = (o.opt(k) as? Number)?.toDouble()
            ?.takeIf { it.isFinite() && it > 0 && it <= MAX_SHOP_PRICE && inPage(it, amounts) }
        val lo = num("min") ?: num("max") ?: return null
        val hi = num("max") ?: lo
        return minOf(lo, hi) to maxOf(lo, hi)
    }

    private fun JSONObject.currency() = (opt("currency") as? String)?.trim()?.uppercase(Locale.ROOT)?.takeIf { CURRENCY.matches(it) && runCatching { java.util.Currency.getInstance(it) }.isSuccess }

    private fun handle(raw: Any?, pageText: String): String? =
        (raw as? String)?.trim()?.removePrefix("@")?.takeIf { it.length >= 2 && HANDLE.matches(it) && wholeWord(it, pageText) }

    private fun wholeWord(word: String, text: String) =
        Regex("""(?<![A-Za-z0-9._-])${Regex.escape(word)}(?![A-Za-z0-9._-])""", RegexOption.IGNORE_CASE).containsMatchIn(text)

    private fun name(raw: Any?, handle: String?): String? =
        words(raw, 6, 80)?.takeUnless { handle != null && it.removePrefix("@").equals(handle, ignoreCase = true) }

    // --- reading the JSON ---

    /** Reasoning tags and code fences removed, then the first balanced {...} that parses. */
    fun extractObject(content: String): JSONObject? {
        if (content.length > MAX_CONTENT || tooDeep(content)) return null // checked before any parser sees it
        var text = content.replace(Regex("""(?s)<think>.*?</think>"""), "").trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            val end = text.lastIndexOf("```")
            if (end >= 0) text = text.substring(0, end)
            text = text.trim()
        }
        try {
            return JSONObject(text)
        } catch (e: JSONException) {
            // fall through to scanning
        }
        var start = text.indexOf('{')
        var tries = 0
        while (start >= 0 && tries++ < MAX_STARTS) {
            val end = matchingBrace(text, start)
            if (end > start) {
                try {
                    return JSONObject(text.substring(start, end + 1))
                } catch (e: JSONException) {
                    // try the next candidate
                }
            }
            start = text.indexOf('{', start + 1)
        }
        return null
    }

    /** One linear pass: braces and brackets nested deeper than [MAX_DEPTH] are not an answer to our question. */
    private fun tooDeep(text: String): Boolean {
        var depth = 0
        var inString = false
        var escaped = false
        for (c in text) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{', '[' -> if (++depth > MAX_DEPTH) return true
                '}', ']' -> depth = maxOf(0, depth - 1)
            }
        }
        return false
    }

    private fun matchingBrace(text: String, start: Int): Int {
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val c = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> if (--depth == 0) return i
            }
        }
        return -1
    }
}
