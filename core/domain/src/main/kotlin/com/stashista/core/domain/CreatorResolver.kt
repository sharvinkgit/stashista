package com.stashista.core.domain

import com.stashista.core.domain.net.FetchKind
import com.stashista.core.domain.net.FetchResult
import com.stashista.core.domain.net.GuardedHttp
import com.stashista.core.model.Creator
import com.stashista.core.model.CreatorRepository
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.SafeLog
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import java.math.BigDecimal
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Finds the creator of a saved social link and keeps the public profile (picture, name, follower count) fresh
 * (PARITY I02 to I04, I10). Evidence, cheapest first: the address itself, the page details already read, then the
 * platform's public oEmbed answer. No AI is used here (FIX-05): an AI-found creator arrives with the AI sort.
 *
 * Everything on the network goes through [GuardedHttp] and the shared [HostThrottle]; a host that answers 429 or 403, or
 * sends us to a login page, rests for 30 minutes (v1.2). X profiles are never fetched. Pages and answers are untrusted:
 * names are cleaned, pictures must be safe links, counts are capped. Nothing here blocks saving a link. Background work
 * runs in [scope] (FIX-12). [oembedEndpoints] is replaceable for tests.
 */
class CreatorResolver(
    private val scope: CoroutineScope,
    private val http: GuardedHttp,
    private val creators: CreatorRepository,
    private val links: LinkRepository,
    private val throttle: HostThrottle,
    private val now: () -> Long = System::currentTimeMillis,
    private val oembedEndpoints: Map<String, String> = OEMBED,
    private val sites: CreatorSites = CreatorSites(http, throttle, AdultSiteFilter.bundled()),
) {
    private val passRunning = AtomicBoolean(false)

    /** Link-in-bio pages and creator sites read in one pass share this budget (PARITY I04). Renewed when a pass starts. */
    @Volatile private var budget = ReadBudget(EXTRA_READS_PER_PASS)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    /**
     * Resolves and stores the creator of [url] ([scraped] = what the page already gave, may be null). Null when the
     * link names no creator. A new or stale creator gets its profile read in the background. Never throws.
     */
    suspend fun resolve(url: String, scraped: ScrapeResult?): Creator? {
        try {
            val platform = UrlUtils.socialAppFor(url)?.takeIf(::supports) ?: return null
            var creator = resolveLocal(url, scraped)
            if (creator == null || creator.displayName == null && platform in OEMBED) {
                val oembed = fetchOEmbed(platform, url)
                if (oembed != null) {
                    val merged = (scraped ?: ScrapeResult(finalUrl = url)).let {
                        it.copy(authorName = it.authorName ?: oembed.first, authorUrl = it.authorUrl ?: oembed.second)
                    }
                    creator = resolveLocal(url, merged) ?: creator
                    if (creator != null && creator.displayName == null && oembed.first != null && !oembed.first.equals(creator.handle, true)) {
                        creator = creator.copy(displayName = oembed.first)
                    }
                }
            }
            creator ?: return null
            val stored = creators.get(creator.id)
            creators.upsert(creator.copy(updatedAt = stored?.updatedAt ?: 0L)) // a new creator is "never read"
            val result = creators.get(creator.id) ?: creator
            if (stored == null || isDue(stored)) refreshInBackground(creator.id)
            return result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLog.w("creators", "resolve failed")
            return null
        }
    }

    /** Resolves the creator of a saved link and stores its ID on the link, keeping any edit made meanwhile. */
    suspend fun resolveForLink(linkId: Long, scraped: ScrapeResult? = null): Creator? {
        val link = links.get(linkId)?.takeIf { it.category == LinkCategory.SOCIAL && it.mayBeRead() } ?: return null
        val creator = resolve(link.url, scraped) ?: return null
        if (link.creatorId != creator.id) links.mutate(linkId) { if (it.creatorId == creator.id) null else it.copy(creatorId = creator.id) }
        return creator
    }

    /** Up to [limit] saved social links without a creator; those readable from the address alone go first. How many got one. */
    suspend fun resolveMissing(limit: Int = MISSING_PER_PASS): Int {
        val candidates = links.observeAll().first()
            .filter { it.category == LinkCategory.SOCIAL && it.mayBeRead() && it.creatorId == null && supports(UrlUtils.socialAppFor(it.url)) }
        val (local, remote) = candidates.partition { resolveLocal(it.url, null) != null }
        var resolved = 0
        for (link in local + remote.take(limit)) if (resolveForLink(link.id) != null) resolved++
        return resolved
    }

    /**
     * Reads the public profile of creators that are missing a picture or count, or are over a week old (all creators when
     * [ids] is null; opening a creator passes its own ID). Background, no AI, one pass at a time, at most 25.
     */
    fun refreshSoon(ids: Collection<String>? = null) {
        if (!passRunning.compareAndSet(false, true)) return
        scope.launch {
            try {
                budget = ReadBudget(EXTRA_READS_PER_PASS)
                val due = (ids?.mapNotNull { creators.get(it) } ?: creators.needingRefresh(now() - STALE_AFTER_MS, PROFILES_PER_PASS * 4))
                    .filter(::isDue).take(PROFILES_PER_PASS)
                for (creator in due) readOnce(creator.id)
                suggestMatches()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLog.w("creators", "refresh failed") // the next pass tries again
            } finally {
                passRunning.set(false)
            }
        }
    }

    /** Asks the user about creators who look like one person (STRONG or NAME); pairs already answered are not asked again. */
    suspend fun suggestMatches() {
        for (match in CreatorMatcher.suggestions(creators.observeAll().first())) {
            creators.suggestMatch(match.a.id, match.b.id, match.strength)
        }
    }

    private fun refreshInBackground(id: String) {
        scope.launch { readOnce(id) }
    }

    private suspend fun readOnce(id: String) {
        if (inFlight.add(id)) try { refreshProfile(id) } finally { inFlight.remove(id) }
    }

    /**
     * Reads one creator's public profile and stores what is found. When nothing is found the time of the attempt is still
     * stored, so an incomplete profile is tried again after a day, not at once. Never throws except for cancellation.
     */
    suspend fun refreshProfile(id: String): Creator? {
        try {
            val creator = creators.get(id) ?: return null
            val profile = fetchProfile(creator)
            creators.upsert(
                if (profile == null) creator.copy(updatedAt = now())
                else creator.copy(
                    displayName = creator.displayName ?: profile.displayName,
                    avatarUrl = profile.avatarUrl ?: creator.avatarUrl,
                    followers = profile.followers ?: creator.followers,
                    bioLinks = profile.bioLinks.ifEmpty { creator.bioLinks },
                    updatedAt = now(),
                ),
            )
            if (profile != null && profile.bioLinks.isNotEmpty()) storeSites(id, profile.bioLinks)
            return creators.get(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLog.w("creators", "profile failed")
            return null
        }
    }

    /** Replaces the automatic sites of [id]; sites the user added stay. Read from [bioLinks] only, found on the profile page. */
    private suspend fun storeSites(id: String, bioLinks: List<String>) {
        val found = sites.classify(id, bioLinks, budget)
        val user = creators.observeSites(setOf(id)).first().filter { it.addedByUser }
        creators.putSites(id, user + found)
    }

    /** Never read: due. Complete: due after a week. Missing picture or count (blocked, private, hidden): due after a day. */
    private fun isDue(c: Creator): Boolean {
        if (c.updatedAt <= 0L) return true
        val age = now() - c.updatedAt
        return age > if (c.avatarUrl == null || c.followers == null) RETRY_AFTER_MS else STALE_AFTER_MS
    }

    private suspend fun get(url: String, kind: FetchKind): FetchResult.Ok? {
        val host = UrlUtils.hostOf(url) ?: return null
        val result = throttle.run(host) { http.fetch(url, kind) } ?: return null
        val status = when (result) {
            is FetchResult.Ok -> result.status
            is FetchResult.Failed -> result.status
        }
        if (status == 429 || status == 403) throttle.block(host, REST_MS)
        return (result as? FetchResult.Ok)?.takeIf { it.status == 200 }
    }

    /** (author name, author link) from the platform's public oEmbed answer, or null. */
    private suspend fun fetchOEmbed(platform: String, url: String): Pair<String?, String?>? {
        val endpoint = oembedEndpoints[platform]?.let { UrlSafety.parse(it)?.url } ?: return null
        val target = endpoint.toHttpUrl().newBuilder()
            .addQueryParameter("url", url).addQueryParameter("format", "json")
            .apply { if (platform == "X") addQueryParameter("omit_script", "true") }
            .build().toString()
        val ok = get(target, FetchKind.JSON) ?: return null
        val text = String(ok.body, Charsets.UTF_8)
        if (PageReader.nestsTooDeep(text)) return null
        val json = try {
            JSONTokener(text).nextValue() as? JSONObject
        } catch (e: JSONException) {
            null
        } ?: return null
        val name = TextSafety.clean(json.optString("author_name"), MAX_NAME).takeIf { it.isNotEmpty() }
        val authorUrl = json.optString("author_url").trim().takeIf { it.length <= MAX_URL }?.let { UrlSafety.parse(it)?.url }
            ?: json.optString("author_unique_id").trim().takeIf { HANDLE.matches(it) }?.let { "https://www.tiktok.com/@$it" }
        return if (name == null && authorUrl == null) null else name to authorUrl
    }

    private class Profile(val displayName: String?, val avatarUrl: String?, val followers: Long?, val bioLinks: List<String> = emptyList())

    private suspend fun fetchProfile(creator: Creator): Profile? {
        if (creator.platform == "X") return null // profiles need a login and scripts
        val safe = UrlSafety.parse(creator.profileUrl)?.url ?: return null
        val page = get(safe, FetchKind.PAGE) ?: return null
        if (page.body.isEmpty()) return null
        if ("/login" in page.finalUrl) {
            UrlUtils.hostOf(safe)?.let { throttle.block(it, REST_MS) }
            return null
        }
        val html = String(page.body, Charsets.UTF_8)
        val profile = parseProfile(creator.platform, html, page.finalUrl)
        val links = BioLinks.from(creator.platform, html, page.finalUrl).let { first ->
            // a link-in-bio page is read once, through the same throttle (PARITY I04); its links come after the profile's own
            val hub = first.firstOrNull(BioLinks::isLinkInBio)?.takeIf { budget.take() }?.let { get(it, FetchKind.PAGE) }
            if (hub == null) first else (first + BioLinks.fromLinkInBio(String(hub.body, Charsets.UTF_8), hub.finalUrl)).distinct().take(BioLinks.MAX)
        }
        if (links.isEmpty()) return profile
        return Profile(profile?.displayName, profile?.avatarUrl, profile?.followers, links)
    }

    private fun parseProfile(platform: String, html: String, pageUrl: String): Profile? {
        val doc = Jsoup.parse(html, pageUrl)
        fun meta(vararg keys: String): String? = keys.firstNotNullOfOrNull { k ->
            doc.selectFirst("meta[property=$k], meta[name=$k]")?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }
        }
        val ogTitle = meta("og:title")
        val ogDesc = meta("og:description", "description")
        var avatar = meta("og:image", "twitter:image")
        var followers: Long? = null
        var name: String? = null
        when (platform) {
            "Instagram", "Threads" -> {
                followers = followersIn(ogDesc)
                name = parseMetaHandle(ogTitle, ogDesc)?.second ?: ogTitle?.let { IG_TITLE_NAME_HANDLE.find(it)?.groupValues?.get(1) }
            }
            "YouTube" -> {
                followers = YT_SUBSCRIBERS_JSON.find(html)?.groupValues?.get(1)?.let { parseCount(it) } ?: followersIn(html.take(400_000))
                name = ogTitle?.removeSuffix(" - YouTube")
            }
            "TikTok" -> {
                followers = TIKTOK_FOLLOWERS.find(html)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it in 0..MAX_FOLLOWERS }
                    ?: followersIn(ogDesc)
                TIKTOK_AVATAR.find(html)?.groupValues?.get(1)?.let { unescapeJson(it) }?.let { avatar = it }
                name = TIKTOK_NICKNAME.find(html)?.groupValues?.get(1)?.let { unescapeJson(it) }
            }
            "Pinterest" -> {
                followers = meta("pinterestapp:followers")?.let { parseCount(it) } ?: followersIn(ogDesc)
                name = ogTitle?.substringBefore(" (")?.substringBefore(" | Pinterest")?.trim()
            }
        }
        name = name?.let { TextSafety.clean(it, MAX_NAME) }?.takeIf { it.isNotEmpty() && !it.equals("Instagram", true) }
        avatar = avatar?.takeIf { it.length <= MAX_URL }?.let { UrlSafety.parse(it)?.url }
        return if (avatar == null && followers == null && name == null) null else Profile(name, avatar, followers)
    }

    private fun unescapeJson(raw: String): String = try {
        JSONTokener("\"$raw\"").nextValue() as? String ?: raw
    } catch (e: JSONException) {
        raw.replace("\\u002F", "/").replace("\\/", "/")
    }

    companion object {
        const val STALE_AFTER_MS = 7L * 24 * 60 * 60 * 1000
        const val RETRY_AFTER_MS = 24L * 60 * 60 * 1000
        const val PROFILES_PER_PASS = 25
        /** Extra page reads per pass besides the profile pages: link-in-bio pages and creator sites together. */
        const val EXTRA_READS_PER_PASS = 50
        const val MISSING_PER_PASS = 40
        private const val REST_MS = 30L * 60 * 1000
        private const val MAX_NAME = 80
        private const val MAX_URL = 2_048
        private const val MAX_FOLLOWERS = 5_000_000_000L // more than any account has; a bigger number is a mistake or a trick

        val OEMBED = mapOf(
            "YouTube" to "https://www.youtube.com/oembed",
            "TikTok" to "https://www.tiktok.com/oembed",
            "X" to "https://publish.twitter.com/oembed",
            "Pinterest" to "https://www.pinterest.com/oembed.json",
        )

        private val HANDLE = Regex("""^[A-Za-z0-9._]{1,30}$""")
        private val X_HANDLE = Regex("""^[A-Za-z0-9_]{1,15}$""")
        private val YT_HANDLE = Regex("""^@[\w.\-]{2,40}$""")

        private val INSTAGRAM_RESERVED = setOf(
            "p", "reel", "reels", "tv", "stories", "explore", "accounts", "direct", "about", "developer",
            "legal", "web", "emails", "challenge", "s", "ar", "topics", "lite", "create", "share",
        )
        private val X_RESERVED = setOf(
            "home", "explore", "search", "i", "settings", "notifications", "messages", "intent", "share",
            "hashtag", "compose", "login", "signup", "tos", "privacy", "status",
        )
        private val PINTEREST_RESERVED = setOf("pin", "search", "ideas", "today", "explore", "business", "login", "settings")

        private val IG_TITLE_HANDLE = Regex("""\(@([A-Za-z0-9._]{1,30})\)""")
        private val IG_TITLE_NAME_HANDLE = Regex("""^(.*?)\s*\(@([A-Za-z0-9._]{1,30})\)""")
        private val IG_TITLE_ON = Regex("""^(.+?)\s+on\s+(?:Instagram|Threads|TikTok|X)\s*[:•|]""", RegexOption.IGNORE_CASE)
        private val IG_DESC_USER = Regex(
            """(?:likes?|comments?|views?|plays?)\s*[-–—]\s*@?([A-Za-z0-9._]{1,30})\s+(?:on|am|le|el|em|il)\s""",
            RegexOption.IGNORE_CASE,
        )
        private val IG_DESC_PROFILE = Regex(
            """See Instagram photos and videos from\s*(.*?)\s*\(@([A-Za-z0-9._]{1,30})\)""",
            RegexOption.IGNORE_CASE,
        )
        private val FOLLOWERS = Regex(
            """([\d][\d.,]*\s*(?:[KMB]\b|lakh|lac|crore|cr\b|mio\.?|mln|million|thousand|billion)?)\s*(?:Followers|followers|subscribers|Subscribers)""",
            RegexOption.IGNORE_CASE,
        )
        private val YT_SUBSCRIBERS_JSON = Regex(""""subscriberCountText"\s*:\s*\{[^{}]*?"simpleText"\s*:\s*"([^"]+)"""")
        private val TIKTOK_FOLLOWERS = Regex(""""followerCount"\s*:\s*(\d+)""")
        private val TIKTOK_AVATAR = Regex(""""avatarLarger"\s*:\s*"([^"]+)"""")
        private val TIKTOK_NICKNAME = Regex(""""nickname"\s*:\s*"([^"]{1,80})"""")
        private val COUNT = Regex(
            """([\d][\d.,]*)\s*(k|m|b|lakh|lakhs|lac|lacs|crore|crores|cr|mio\.?|mln|million|millions|thousand|billion)?\b""",
            RegexOption.IGNORE_CASE,
        )

        /** The stored ID: platform and handle, lower case. */
        fun idOf(platform: String, handle: String) = "${platform.lowercase(Locale.ROOT)}:${handle.removePrefix("@").lowercase(Locale.ROOT)}"

        /** "Social/<App>/Users", or "Social/YouTube/Channels" (PARITY D01, I11). */
        fun creatorsFolderFor(platform: String): String =
            FolderNormalizer.normalizePath("${FolderNormalizer.ROOT_SOCIAL}/$platform/${if (platform == "YouTube") "Channels" else "Users"}")

        /** The platform whose creator list [path] is ("Social/Instagram/Users" gives "Instagram"), else null. */
        fun platformOfCreatorsFolder(path: String): String? =
            FolderNormalizer.CREATOR_PLATFORMS.firstOrNull { creatorsFolderFor(it).equals(path.trim().trimEnd('/'), ignoreCase = true) }

        fun supports(platform: String?): Boolean = platform != null && platform in FolderNormalizer.CREATOR_PLATFORMS

        /**
         * "1.2M" gives 1,200,000; "15.3K" 15,300; "1,234" 1,234; "1.2 lakh" 120,000; "3 crore" 30,000,000; "12,3 Mio."
         * 12,300,000. Null when there is no number, or the number is beyond [MAX_FOLLOWERS].
         */
        fun parseCount(text: String?): Long? {
            if (text.isNullOrBlank()) return null
            val m = COUNT.find(text) ?: return null
            var number = m.groupValues[1]
            val multiplier = when (m.groupValues[2].lowercase(Locale.ROOT).trimEnd('.')) {
                "k", "thousand" -> 1_000L
                "m", "mio", "mln", "million", "millions" -> 1_000_000L
                "b", "billion" -> 1_000_000_000L
                "lakh", "lakhs", "lac", "lacs" -> 100_000L
                "crore", "crores", "cr" -> 10_000_000L
                else -> 1L
            }
            // With a unit, a single "," or "." followed by 1 or 2 digits is a decimal mark.
            val lastSep = maxOf(number.lastIndexOf('.'), number.lastIndexOf(','))
            number = if (lastSep >= 0 && multiplier > 1 && number.length - lastSep - 1 in 1..2) {
                number.substring(0, lastSep).replace(".", "").replace(",", "") + "." + number.substring(lastSep + 1)
            } else {
                number.replace(".", "").replace(",", "")
            }
            if (number.length > 18) return null
            return try {
                BigDecimal(number).multiply(BigDecimal(multiplier)).toLong().takeIf { it in 0..MAX_FOLLOWERS }
            } catch (e: NumberFormatException) {
                null
            }
        }

        /** The follower or subscriber count in free text ("1.2M Followers, 300 Following"). */
        fun followersIn(text: String?): Long? {
            if (text.isNullOrBlank()) return null
            return parseCount(FOLLOWERS.find(text)?.groupValues?.get(1))
        }

        fun profileUrlFor(platform: String, handle: String): String {
            val h = handle.removePrefix("@")
            return when (platform) {
                "Instagram" -> "https://www.instagram.com/$h/"
                "YouTube" -> "https://www.youtube.com/@$h"
                "TikTok" -> "https://www.tiktok.com/@$h"
                "X" -> "https://x.com/$h"
                "Threads" -> "https://www.threads.net/@$h"
                "Pinterest" -> "https://www.pinterest.com/$h/"
                else -> "https://$h"
            }
        }

        /** (handle, display name) from an Instagram or Threads title and description, or null. */
        fun parseMetaHandle(title: String?, description: String?): Pair<String, String?>? {
            val t = title?.trim().orEmpty()
            val d = description?.trim().orEmpty()
            IG_DESC_PROFILE.find(d)?.let { m -> return m.groupValues[2] to m.groupValues[1].trim().takeIf { it.isNotEmpty() } }
            IG_TITLE_NAME_HANDLE.find(t)?.let { m ->
                return m.groupValues[2] to m.groupValues[1].trim().trim('•', '|', '-').trim().takeIf { it.isNotEmpty() }
            }
            val nameFromTitle = IG_TITLE_ON.find(t)?.groupValues?.get(1)?.trim()
            IG_DESC_USER.find(d)?.let { m ->
                return m.groupValues[1] to nameFromTitle?.takeIf { !it.equals(m.groupValues[1], ignoreCase = true) }
            }
            IG_TITLE_HANDLE.find(d)?.let { return it.groupValues[1] to nameFromTitle }
            if (nameFromTitle != null && nameFromTitle.startsWith("@")) { // "@chef.ana on Instagram: ..." is a handle
                val h = nameFromTitle.removePrefix("@")
                if (HANDLE.matches(h)) return h to null
            }
            return null
        }

        fun displayNameFromTitle(title: String?): String? =
            title?.let { IG_TITLE_ON.find(it.trim())?.groupValues?.get(1)?.trim() }
                ?.takeIf { it.isNotEmpty() && !it.startsWith("@") && it.length <= MAX_NAME }

        /** The creator from the address and the page details alone (no network). Not stored. */
        fun resolveLocal(url: String, scraped: ScrapeResult?): Creator? {
            val platform = UrlUtils.socialAppFor(url)?.takeIf(::supports) ?: return null
            val segs = UrlUtils.parseHttpUrl(url)?.pathSegments?.filter { it.isNotEmpty() } ?: return null
            val low = segs.map { it.lowercase(Locale.ROOT) }
            fun make(handle: String, name: String?, profileUrl: String? = null): Creator? {
                val h = handle.removePrefix("@").trim()
                if (h.isEmpty()) return null
                return Creator(
                    id = idOf(platform, h), platform = platform, handle = h,
                    displayName = name?.let { TextSafety.clean(it, MAX_NAME) }?.takeIf { it.isNotEmpty() && !it.equals(h, ignoreCase = true) },
                    profileUrl = profileUrl ?: profileUrlFor(platform, h),
                )
            }
            val meta = parseMetaHandle(scraped?.title, scraped?.description)
            return when (platform) {
                "Instagram" -> {
                    val fromUrl = when {
                        segs.size >= 3 && low[1] in setOf("p", "reel", "reels", "tv") && low[0] !in INSTAGRAM_RESERVED -> segs[0]
                        segs.size == 1 && low[0] !in INSTAGRAM_RESERVED -> segs[0]
                        low.firstOrNull() == "stories" && segs.size >= 2 -> segs[1]
                        else -> null
                    }?.takeIf { HANDLE.matches(it) }
                    val name = meta?.second ?: displayNameFromTitle(scraped?.title)
                    when {
                        fromUrl != null -> make(fromUrl, name?.takeIf { meta == null || meta.first.equals(fromUrl, true) })
                        meta != null -> make(meta.first, meta.second)
                        else -> null
                    }
                }
                "TikTok" -> {
                    val handle = segs.firstOrNull { it.startsWith("@") }?.removePrefix("@")
                        ?: scraped?.authorUrl?.let { u -> Regex("""tiktok\.com/@([\w.\-]+)""").find(u)?.groupValues?.get(1) }
                    handle?.takeIf { HANDLE.matches(it) }?.let { make(it, scraped?.authorName) }
                }
                "X" -> {
                    val i = low.indexOf("status")
                    val handle = when {
                        i >= 1 -> segs[i - 1]
                        segs.size == 1 -> segs[0]
                        else -> null
                    }?.takeIf { it.lowercase(Locale.ROOT) !in X_RESERVED && X_HANDLE.matches(it) }
                    handle?.let { make(it, scraped?.authorName ?: displayNameFromTitle(scraped?.title)) }
                }
                "Threads" -> {
                    val handle = segs.firstOrNull { it.startsWith("@") }?.removePrefix("@")?.takeIf { HANDLE.matches(it) } ?: meta?.first
                    handle?.let { make(it, meta?.second ?: displayNameFromTitle(scraped?.title)) }
                }
                "YouTube" -> {
                    val first = segs.firstOrNull()
                    when {
                        first != null && YT_HANDLE.matches(first) -> make(first, scraped?.authorName, "https://www.youtube.com/$first")
                        low.firstOrNull() == "channel" && segs.size >= 2 ->
                            make(segs[1], scraped?.authorName ?: scraped?.siteName, "https://www.youtube.com/channel/${segs[1]}")
                        scraped?.authorUrl != null -> youtubeFromAuthor(scraped.authorUrl, scraped.authorName, ::make)
                        else -> null
                    }
                }
                "Pinterest" -> {
                    if (segs.size == 1 && low[0] !in PINTEREST_RESERVED && HANDLE.matches(segs[0])) {
                        make(segs[0], null)
                    } else {
                        scraped?.authorUrl?.let { UrlUtils.parseHttpUrl(it) }?.pathSegments?.firstOrNull { it.isNotEmpty() }
                            ?.takeIf { HANDLE.matches(it) }?.let { make(it, scraped.authorName) }
                    }
                }
                else -> null
            }
        }

        private fun youtubeFromAuthor(authorUrl: String, authorName: String?, make: (String, String?, String?) -> Creator?): Creator? {
            val segs = UrlUtils.parseHttpUrl(authorUrl)?.pathSegments?.filter { it.isNotEmpty() } ?: return null
            val first = segs.firstOrNull() ?: return null
            return when {
                YT_HANDLE.matches(first) -> make(first, authorName, "https://www.youtube.com/$first")
                first.equals("channel", true) && segs.size >= 2 -> make(segs[1], authorName, "https://www.youtube.com/channel/${segs[1]}")
                (first.equals("c", true) || first.equals("user", true)) && segs.size >= 2 ->
                    make(segs[1], authorName, "https://www.youtube.com/$first/${segs[1]}")
                else -> null
            }
        }
    }
}
