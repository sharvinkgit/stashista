package com.stashista.core.model

import java.util.Locale

/**
 * Canonicalizes folder paths so that every layer (processor, AI suggestions, user input)
 * ends up with exactly one spelling per folder.
 *
 * Rules:
 *  - Separators: "/", "\" and ">" (runs collapse, empty segments are dropped).
 *  - Characters `\ : * ? " < > |` and hidden characters are stripped ([stripHidden]), whitespace collapses.
 *  - Known aliases collapse case-insensitively, ignoring spaces and punctuation
 *    ("IG" / "insta" → "Instagram", "twitter" → "X", "reel" → "Reels", ...).
 *  - A path starting with a social app gets "Social/" prefixed, a path starting with
 *    "Products" gets "Shopping/" prefixed.
 *  - Unknown segments are Title Cased, domain-like segments ("example.com") are lowercased.
 *  - At most [MAX_DEPTH] levels and [MAX_SEGMENT_LENGTH] characters per segment.
 *
 * [normalizePath] is idempotent: normalizing an already normalized path returns it unchanged.
 */
object FolderNormalizer {

    const val ROOT_SOCIAL = "Social"
    const val ROOT_WEBSITES = "Websites"
    const val ROOT_SHOPPING = "Shopping"
    const val SHOPPING_PRODUCTS = "Shopping/Products"
    const val INSTAGRAM_REELS = "Social/Instagram/Reels"

    const val MAX_DEPTH = 5
    const val MAX_SEGMENT_LENGTH = 40

    private const val PRODUCTS = "Products"
    private const val REELS = "Reels"

    /** Canonical social app names (also the folder names under "Social"). */
    val SOCIAL_APPS: List<String> = listOf(
        "Instagram",
        "Facebook",
        "YouTube",
        "X",
        "WhatsApp",
        "Telegram",
        "TikTok",
        "Pinterest",
        "LinkedIn",
        "Reddit",
        "Snapchat",
        "Threads",
        "Discord",
    )

    /** The default folder tree, parents before children. */
    /** Platforms with a creators view folder (kept in sync with CreatorResolver.PLATFORMS). */
    val CREATOR_PLATFORMS: List<String> = listOf("Instagram", "YouTube", "TikTok", "X", "Threads", "Pinterest")

    val DEFAULT_FOLDERS: List<String> = buildList {
        add(ROOT_SOCIAL)
        SOCIAL_APPS.forEach { app ->
            add("$ROOT_SOCIAL/$app")
            if (app == "Instagram") add(INSTAGRAM_REELS)
            // v1.2 creators views (must match CreatorResolver.creatorsFolderFor). The UI hides
            // them while a platform has no saved creators.
            if (app in CREATOR_PLATFORMS) add("$ROOT_SOCIAL/$app/" + if (app == "YouTube") "Channels" else "Users")
        }
        add(ROOT_SHOPPING)
        add(SHOPPING_PRODUCTS)
        add(ROOT_WEBSITES)
    }

    private val DEFAULT_FOLDER_KEYS: Set<String> = DEFAULT_FOLDERS.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }

    /** True when [path] is one of the seeded default folders (case-insensitive). */
    fun isDefaultFolder(path: String?): Boolean =
        !path.isNullOrBlank() && path.trim().trimEnd('/').lowercase(Locale.ROOT) in DEFAULT_FOLDER_KEYS

    /**
     * Catch-all folder names that carry no meaning ("Others", "Misc", ...). Folders with such a
     * name (at any depth) are treated as automatic: they are removed when they become empty.
     */
    val GENERIC_FOLDER_NAMES: List<String> = listOf(
        "Others", "Other", "Misc", "Miscellaneous", "General", "Uncategorized", "Unsorted", "Untitled",
    )

    private val GENERIC_KEYS: Set<String> = GENERIC_FOLDER_NAMES.mapTo(HashSet()) { aliasKey(it) } +
        setOf("uncategorised")

    /** True when the folder [name] (a single segment) is a generic catch-all name. */
    fun isGenericFolderName(name: String?): Boolean =
        !name.isNullOrBlank() && aliasKey(name) in GENERIC_KEYS

    /** Social app aliases (key → canonical name). Applied at the root and right under "Social". */
    private val SOCIAL_ALIASES: Map<String, String> = buildMap {
        SOCIAL_APPS.forEach { put(aliasKey(it), it) }
        put("insta", "Instagram")
        put("ig", "Instagram")
        put("instagramcom", "Instagram")
        put("twitter", "X")
        put("xcom", "X")
        put("twittercom", "X")
        put("yt", "YouTube")
        put("youtubecom", "YouTube")
        put("fb", "Facebook")
        put("facebookcom", "Facebook")
        put("wa", "WhatsApp")
        put("tg", "Telegram")
        put("snap", "Snapchat")
    }

    /** Aliases for the top-level structural roots. Applied only to the first segment. */
    private val ROOT_ALIASES: Map<String, String> = mapOf(
        "website" to ROOT_WEBSITES,
        "websites" to ROOT_WEBSITES,
        "web" to ROOT_WEBSITES,
        "sites" to ROOT_WEBSITES,
        "shop" to ROOT_SHOPPING,
        "shops" to ROOT_SHOPPING,
        "shopping" to ROOT_SHOPPING,
        "social" to ROOT_SOCIAL,
        "socials" to ROOT_SOCIAL,
        "socialmedia" to ROOT_SOCIAL,
    )

    /** Aliases applied at any depth. */
    private val ANYWHERE_ALIASES: Map<String, String> = mapOf(
        "reel" to REELS,
        "reels" to REELS,
        "product" to PRODUCTS,
        "products" to PRODUCTS,
    )

    /** Exact canonical spellings (e.g. "youtube" → "YouTube") applied at deeper levels. */
    private val CANONICAL_EXACT: Map<String, String> = SOCIAL_APPS.associateBy { aliasKey(it) }

    private val SEPARATORS = Regex("[/\\\\>]+")
    private val FORBIDDEN = Regex("[\\\\:*?\"<>|]")
    private val WHITESPACE = Regex("[\\s\\p{Zl}\\p{Zp}]+")
    // Control, format (zero width, direction, BOM) and half a surrogate pair; the two joiners are judged separately.
    private val HIDDEN = Regex("(?![\u200C\u200D])[\\p{Cc}\\p{Cf}\\p{Cs}]")
    private val JOINER = Regex("[\u200C\u200D]")
    private val DOMAIN = Regex(
        "^(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}$",
        RegexOption.IGNORE_CASE,
    )

    /** Canonical path for [raw], or "" when it is blank / contains no usable segment. */
    fun normalizePath(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val cleaned = raw.split(SEPARATORS).map(::cleanSegment).filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return ""

        val out = ArrayList<String>(cleaned.size + 1)
        cleaned.forEachIndexed { index, segment ->
            val key = aliasKey(segment)
            val alias = when {
                key.isEmpty() -> null
                index == 0 -> ROOT_ALIASES[key] ?: SOCIAL_ALIASES[key] ?: ANYWHERE_ALIASES[key]
                index == 1 && out[0] == ROOT_SOCIAL -> SOCIAL_ALIASES[key] ?: ANYWHERE_ALIASES[key]
                else -> ANYWHERE_ALIASES[key] ?: CANONICAL_EXACT[key]
            }
            val value = cut(alias ?: formatPlain(segment))
            if (value.isNotEmpty()) out.add(value)
        }
        if (out.isEmpty()) return ""

        when (out[0]) {
            in SOCIAL_APPS -> out.add(0, ROOT_SOCIAL)
            PRODUCTS -> out.add(0, ROOT_SHOPPING)
        }
        return out.take(MAX_DEPTH).joinToString("/")
    }

    /**
     * Normalizes a single folder name (no structural prefixing). Separator characters inside
     * the name are turned into spaces. Returns "" when nothing usable remains.
     */
    fun normalizeSegment(raw: String): String {
        val cleaned = cleanSegment(raw.replace(SEPARATORS, " "))
        if (cleaned.isEmpty()) return ""
        val key = aliasKey(cleaned)
        val alias = if (key.isEmpty()) {
            null
        } else {
            ROOT_ALIASES[key] ?: SOCIAL_ALIASES[key] ?: ANYWHERE_ALIASES[key]
        }
        return cut(alias ?: formatPlain(cleaned))
    }

    /** "A/B/C" → "A/B"; a root path → null. */
    fun parentOf(path: String): String? {
        val trimmed = path.trim().trimEnd('/')
        val idx = trimmed.lastIndexOf('/')
        return if (idx <= 0) null else trimmed.substring(0, idx)
    }

    /** "A/B/C" → "C". */
    fun nameOf(path: String): String = path.trim().trimEnd('/').substringAfterLast('/')

    /** "A/B/C" → ["A", "A/B", "A/B/C"]. Empty for a blank path. */
    fun ancestorsAndSelf(path: String): List<String> {
        val segments = path.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        val result = ArrayList<String>(segments.size)
        val sb = StringBuilder()
        segments.forEach { segment ->
            if (sb.isNotEmpty()) sb.append('/')
            sb.append(segment)
            result.add(sb.toString())
        }
        return result
    }

    /** True when [path] equals [ancestor] or lies below it (case-insensitive). */
    fun isSameOrDescendant(path: String, ancestor: String): Boolean =
        path.equals(ancestor, ignoreCase = true) || path.startsWith("$ancestor/", ignoreCase = true)

    /** Canonical social app name for [name] (any alias), or null if it is not a social app. */
    fun canonicalSocialApp(name: String?): String? {
        if (name.isNullOrBlank()) return null
        return SOCIAL_ALIASES[aliasKey(name)]
    }

    /**
     * Category root used when a link has no usable folder or its folder disappears:
     * PRODUCT → "Shopping/Products", SOCIAL → "Social/<App>" (or "Social"), WEBSITE → "Websites".
     */
    fun categoryDefault(category: LinkCategory, socialApp: String?): String = when (category) {
        LinkCategory.PRODUCT -> SHOPPING_PRODUCTS
        LinkCategory.SOCIAL -> canonicalSocialApp(socialApp)?.let { "$ROOT_SOCIAL/$it" } ?: ROOT_SOCIAL
        LinkCategory.WEBSITE -> ROOT_WEBSITES
    }

    /** [text] without invisible characters. For names that are stored as received and not normalized. */
    fun stripHidden(text: String): String {
        val shown = text.replace(HIDDEN, "")
        // A joiner stays only between Indic letters (U+0900 to U+0DFF) or inside an emoji sequence.
        return JOINER.replace(shown) { m ->
            val at = m.range.first
            val keep = at > 0 && at + 1 < shown.length &&
                joins(shown.codePointBefore(at), before = true) && joins(shown.codePointAt(at + 1), before = false)
            if (keep) m.value else ""
        }
    }

    private fun joins(cp: Int, before: Boolean): Boolean =
        cp in 0x0900..0x0DFF || Character.getType(cp) == Character.OTHER_SYMBOL.toInt() ||
            before && (cp == 0xFE0F || cp in 0x1F3FB..0x1F3FF) // an emoji's style or skin tone comes before its joiner

    private fun cut(name: String): String =
        name.take(MAX_SEGMENT_LENGTH).trimEnd { it == '\u200C' || it == '\u200D' || it.isHighSurrogate() }.trim()

    private fun cleanSegment(raw: String): String {
        val stripped = stripHidden(raw.replace(FORBIDDEN, "")).replace(WHITESPACE, " ").trim()
        // "." and ".." are never valid folder names.
        return if (stripped.all { it == '.' || it == ' ' }) "" else stripped
    }

    /** Lowercase letters and digits only: "Social Media" → "socialmedia", "x.com" → "xcom". */
    private fun aliasKey(value: String): String =
        value.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    private fun formatPlain(segment: String): String {
        if (!segment.contains(' ') && DOMAIN.matches(segment)) {
            return segment.lowercase(Locale.ROOT)
        }
        return segment.split(' ').joinToString(" ") { word ->
            word.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
            }
        }
    }
}
