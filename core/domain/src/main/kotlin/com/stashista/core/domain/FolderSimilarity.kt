package com.stashista.core.domain

import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkCategory
import java.util.Locale

/**
 * Deterministic "is this folder similar to one that already exists?" test used by additive AI
 * sorting, plus a small keyword topic tagger used as the rules fallback when AI is off / fails.
 *
 * Names are compared on normalized tokens (lowercase, singular, synonyms folded):
 *  - SAME: identical token sets or identical letters ("Make up" = "Makeup", "Recipes" = "recipe").
 *  - SIMILAR: same synonym group (Clothing ≈ Fashion ≈ Apparel) or token Jaccard ≥ 0.6.
 *  - UNSURE: some overlap / containment ("Tech" vs "Tech News") or a one-letter difference
 *    ("Shirts" / "Skirts") – the AI TAG_SIMILARITY task decides.
 *  - DIFFERENT: nothing in common.
 */
object FolderSimilarity {

    enum class Verdict { SAME, SIMILAR, UNSURE, DIFFERENT }

    /** Result of [match]: an existing folder to reuse, or candidates the AI should judge. */
    data class Match(val reuse: String?, val unsure: List<String>)

    private const val JACCARD_SIMILAR = 0.6

    private val SYNONYM_GROUPS: List<Set<String>> = listOf(
        setOf("fashion", "clothing", "clothe", "apparel", "outfit", "wear", "style", "wardrobe"),
        setOf("beauty", "makeup", "cosmetic", "cosmetics"),
        setOf("skincare", "skin"),
        setOf("food", "recipe", "cooking", "cook", "cuisine", "dish", "meal"),
        setOf("tech", "technology"),
        setOf("gadget", "electronic", "electronics", "device"),
        setOf("fitness", "workout", "gym", "exercise", "training"),
        setOf("travel", "trip", "tourism", "vacation", "holiday"),
        setOf("finance", "money", "investing", "investment", "personalfinance"),
        setOf("music", "song", "audio"),
        setOf("movie", "film", "cinema"),
        setOf("home", "decor", "interior", "homedecor"),
        setOf("shoe", "footwear", "sneaker"),
        setOf("jewellery", "jewelry"),
        setOf("education", "learning", "study", "tutorial", "course"),
        setOf("funny", "comedy", "humor", "humour", "meme"),
        setOf("pet", "animal"),
        setOf("diy", "craft", "handmade"),
        setOf("game", "gaming", "videogame"),
        setOf("book", "reading", "literature"),
        setOf("health", "wellness", "wellbeing"),
        setOf("programming", "coding", "code", "developer", "dev"),
        setOf("ai", "artificialintelligence", "machinelearning", "ml"),
        setOf("kid", "children", "child", "toddler"),
        setOf("car", "auto", "automobile", "automotive", "vehicle"),
        setOf("art", "artwork", "painting", "drawing"),
        setOf("photo", "photography", "camera"),
        setOf("other", "others", "misc", "miscellaneous", "general", "uncategorized", "unsorted"),
    )

    private val GROUP_OF: Map<String, Int> = buildMap {
        SYNONYM_GROUPS.forEachIndexed { index, group -> group.forEach { put(it, index) } }
    }

    private val STOP_WORDS = setOf("and", "the", "of", "for", "a", "an", "to", "in", "on", "my", "&")

    /** Singular form of a lowercase word ("recipes" → "recipe", "accessories" → "accessory"). */
    fun singular(word: String): String = when {
        word.length <= 3 -> word
        word.endsWith("ies") && word.length > 4 -> word.dropLast(3) + "y"
        word.endsWith("sses") -> word.dropLast(2)
        word.endsWith("shes") || word.endsWith("ches") || word.endsWith("xes") || word.endsWith("zes") -> word.dropLast(2)
        word.endsWith("ss") || word.endsWith("us") || word.endsWith("is") -> word
        word.endsWith("s") -> word.dropLast(1)
        else -> word
    }

    /** Normalized tokens of a folder name. */
    fun tokens(name: String): List<String> =
        name.lowercase(Locale.ROOT)
            .replace('&', ' ')
            .split(Regex("""[^\p{L}\p{N}]+"""))
            .filter { it.isNotEmpty() && it !in STOP_WORDS }
            .map(::singular)

    private fun groupKey(token: String): String = GROUP_OF[token]?.let { "#$it" } ?: token

    /** Compares two folder NAMES (last path segments). */
    fun compareNames(a: String, b: String): Verdict {
        val ta = tokens(a)
        val tb = tokens(b)
        if (ta.isEmpty() || tb.isEmpty()) return Verdict.DIFFERENT
        if (ta.toSet() == tb.toSet()) return Verdict.SAME
        val joinedA = ta.joinToString("")
        val joinedB = tb.joinToString("")
        if (joinedA == joinedB || singular(joinedA) == singular(joinedB)) return Verdict.SAME
        val groupedA = ta.map(::groupKey).toSet()
        val groupedB = tb.map(::groupKey).toSet()
        if (groupedA == groupedB) return Verdict.SIMILAR
        // Multi-word synonyms ("Artificial Intelligence" ≈ "AI", "Home Decor" ≈ "Interior").
        val wholeA = groupKey(joinedA).takeIf { it.startsWith("#") }?.let { setOf(it) } ?: groupedA
        val wholeB = groupKey(joinedB).takeIf { it.startsWith("#") }?.let { setOf(it) } ?: groupedB
        if (wholeA == wholeB) return Verdict.SIMILAR
        val inter = groupedA.intersect(groupedB).size
        val union = groupedA.union(groupedB).size
        val jaccard = if (union == 0) 0.0 else inter.toDouble() / union
        if (jaccard >= JACCARD_SIMILAR) return Verdict.SIMILAR
        if (ta.size == 1 && tb.size == 1 && ta[0].length >= 5 && tb[0].length >= 5 && editDistanceAtMostOne(ta[0], tb[0])) {
            // Typo or a different word ("Shirts" / "Skirts")? Let the AI decide.
            return Verdict.UNSURE
        }
        if (inter > 0) return Verdict.UNSURE
        if (joinedA.length >= 4 && joinedB.length >= 4 && (joinedA.contains(joinedB) || joinedB.contains(joinedA))) {
            return Verdict.UNSURE
        }
        return Verdict.DIFFERENT
    }

    private fun editDistanceAtMostOne(a: String, b: String): Boolean {
        if (a == b) return true
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++; j++
                continue
            }
            if (++edits > 1) return false
            when {
                a.length > b.length -> i++
                a.length < b.length -> j++
                else -> { i++; j++ }
            }
        }
        return edits + (a.length - i) + (b.length - j) <= 1
    }

    /**
     * The "scope" a folder belongs to for similarity purposes: "Social/<App>" for social paths,
     * otherwise the top-level root ("Websites", "Shopping", or a user root).
     */
    fun scopeOf(path: String): String {
        val segs = path.split('/').filter { it.isNotBlank() }
        if (segs.isEmpty()) return ""
        if (segs[0].equals(FolderNormalizer.ROOT_SOCIAL, ignoreCase = true) && segs.size >= 2) {
            if (segs.size >= 3 && segs[1].equals("Instagram", true) && segs[2].equals("Reels", true)) return FolderNormalizer.INSTAGRAM_REELS
            return "${segs[0]}/${segs[1]}"
        }
        return segs[0]
    }

    /**
     * Compares [candidate] (a normalized path) with [existing] paths in the same scope.
     * [Match.reuse] is the existing folder to use instead of creating [candidate] (SAME or
     * SIMILAR leaf names; same parent preferred); otherwise [Match.unsure] lists folders the AI
     * should judge. A candidate that already exists is returned as its own reuse.
     */
    fun match(candidate: String, existing: Collection<String>): Match {
        val cand = candidate.trim()
        existing.firstOrNull { it.equals(cand, ignoreCase = true) }?.let { return Match(it, emptyList()) }
        val scope = scopeOf(cand)
        val leaf = FolderNormalizer.nameOf(cand)
        val parent = FolderNormalizer.parentOf(cand)
        val similar = ArrayList<Pair<String, Verdict>>()
        val unsure = ArrayList<String>()
        for (path in existing) {
            if (path.equals(scope, ignoreCase = true)) continue // the bare root is never a topic
            if (!scopeOf(path).equals(scope, ignoreCase = true)) continue
            // A folder of the candidate's own ancestry is never "the same topic".
            if (FolderNormalizer.isSameOrDescendant(cand, path)) continue
            when (val v = compareNames(leaf, FolderNormalizer.nameOf(path))) {
                Verdict.SAME, Verdict.SIMILAR -> similar.add(path to v)
                Verdict.UNSURE -> unsure.add(path)
                Verdict.DIFFERENT -> Unit
            }
        }
        if (similar.isNotEmpty()) {
            val best = similar.sortedWith(
                compareBy<Pair<String, Verdict>>(
                    { it.second != Verdict.SAME },
                    { !(FolderNormalizer.parentOf(it.first).equals(parent, ignoreCase = true)) },
                    { it.first.count { c -> c == '/' } },
                    { it.first },
                ),
            ).first().first
            return Match(best, emptyList())
        }
        return Match(null, unsure.sortedBy { it.count { c -> c == '/' } }.take(5))
    }

    // ---------------------------------------------------------------------------------------
    // Rules topic tagger (fallback when AI is off or fails)
    // ---------------------------------------------------------------------------------------

    private val TOPIC_KEYWORDS: List<Pair<String, Set<String>>> = listOf(
        "Recipes" to setOf("recipe", "cooking", "cook", "pasta", "cake", "curry", "biryani", "baking", "dessert", "food", "snack", "breakfast", "dinner"),
        "Fitness" to setOf("workout", "gym", "fitness", "yoga", "exercise", "abs", "cardio", "pilate", "squat"),
        "Travel" to setOf("travel", "trip", "hotel", "flight", "itinerary", "beach", "trek", "tourism", "vacation"),
        "Fashion" to setOf("dress", "shirt", "tshirt", "kurta", "saree", "sari", "jean", "fashion", "outfit", "jacket", "skirt", "lehenga", "hoodie", "top"),
        "Beauty" to setOf("lipstick", "makeup", "serum", "skincare", "beauty", "foundation", "mascara", "moisturizer", "sunscreen", "perfume"),
        "Tech" to setOf("phone", "smartphone", "laptop", "headphone", "earbud", "earphone", "tech", "gadget", "smartwatch", "tablet", "charger", "keyboard"),
        "Finance" to setOf("invest", "investing", "stock", "finance", "money", "crypto", "mutual", "fund", "tax", "budget", "saving"),
        "Music" to setOf("song", "music", "album", "lyric", "playlist", "guitar", "piano"),
        "Education" to setOf("tutorial", "course", "learn", "lesson", "exam", "study", "lecture"),
        "Programming" to setOf("programming", "coding", "code", "developer", "kotlin", "python", "javascript", "android", "api", "github"),
        "Home" to setOf("decor", "furniture", "sofa", "interior", "kitchen", "bedroom", "lamp", "curtain"),
        "Shoes" to setOf("shoe", "sneaker", "footwear", "sandal", "heel", "boot"),
        "Comedy" to setOf("funny", "comedy", "meme", "prank", "joke"),
        "Pets" to setOf("dog", "cat", "puppy", "kitten", "pet"),
    )

    private val PRODUCT_ONLY_TOPICS = setOf("Shoes")

    /**
     * Topic folders for a link by keyword rules (at most 2), placed in the link's own scope:
     * products "Shopping/Products/<Topic>", websites "Websites/<Topic>", reels
     * "Social/Instagram/Reels/<Topic>", other social "Social/<App>/<Topic>".
     */
    fun ruleTopics(category: LinkCategory, socialApp: String?, isReel: Boolean, title: String, description: String): List<String> {
        val words = tokens("$title $description").toSet()
        if (words.isEmpty()) return emptyList()
        val scored = TOPIC_KEYWORDS.mapNotNull { (topic, keys) ->
            val hits = keys.count { it in words }
            if (hits == 0) null else topic to hits
        }.sortedByDescending { it.second }.map { it.first }
        if (scored.isEmpty()) return emptyList()
        val base = when (category) {
            LinkCategory.PRODUCT -> FolderNormalizer.SHOPPING_PRODUCTS
            LinkCategory.WEBSITE -> FolderNormalizer.ROOT_WEBSITES
            LinkCategory.SOCIAL -> when {
                isReel -> FolderNormalizer.INSTAGRAM_REELS
                socialApp != null -> FolderNormalizer.normalizePath("${FolderNormalizer.ROOT_SOCIAL}/$socialApp")
                else -> return emptyList()
            }
        }
        return scored
            .filter { category == LinkCategory.PRODUCT || it !in PRODUCT_ONLY_TOPICS }
            .take(2)
            .map { FolderNormalizer.normalizePath("$base/$it") }
            .filter { it.isNotBlank() }
    }
}
