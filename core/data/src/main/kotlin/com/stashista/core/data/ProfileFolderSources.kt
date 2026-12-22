package com.stashista.core.data

import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderSource
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSources
import com.stashista.core.model.FolderTree
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.LinkTag
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.SourceInfo
import com.stashista.core.model.TagSource
import com.stashista.core.model.UrlUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import java.math.BigDecimal

/** Every folder a link is in (main folder, then tags), as the tree and the folder filter see it. */
private fun LinkItem.allPaths(): List<String> = listOf(folderPath) + tags.map { it.folderPath }

private fun List<LinkItem>.inFolder(path: String?): List<LinkItem> {
    val target = path?.trim()?.trimEnd('/') ?: return this
    if (target.isEmpty()) return emptyList()
    return filter { l ->
        l.allPaths().any { it.equals(target, ignoreCase = true) || it.startsWith("$target/", ignoreCase = true) }
    }
}

/**
 * Tree of [links]: every folder they use plus its ancestors, with distinct link counts (a link counts once per folder
 * and once per ancestor). [spelling] maps lower-case path to the stored spelling and origin when a folder row exists;
 * [extra] are folders to show even when empty.
 */
private fun buildTree(links: List<LinkItem>, spelling: Map<String, Pair<String, FolderOrigin>>, extra: Collection<String> = emptyList()): FolderTree {
    val direct = HashMap<String, Int>()
    val total = HashMap<String, Int>()
    val shown = LinkedHashMap<String, String>() // lower-case path to display spelling
    fun ancestors(path: String) {
        var i = path.indexOf('/')
        while (i > 0) { shown.getOrPut(path.substring(0, i).lowercase()) { path.substring(0, i) }; i = path.indexOf('/', i + 1) }
        shown.getOrPut(path.lowercase()) { path }
    }
    links.forEach { link ->
        val seen = HashSet<String>()
        link.allPaths().filter { it.isNotBlank() }.forEach { path ->
            val key = path.lowercase()
            ancestors(path)
            direct.merge(key, 1, Int::plus)
            var i = key.indexOf('/')
            while (i > 0) { seen += key.substring(0, i); i = key.indexOf('/', i + 1) }
            seen += key
        }
        seen.forEach { total.merge(it, 1, Int::plus) }
    }
    extra.filter { it.isNotBlank() }.forEach(::ancestors)
    val nodes = shown.entries.sortedBy { it.key }.map { (key, path) ->
        val known = spelling[key]
        FolderNode(known?.first ?: path, known?.second ?: FolderOrigin.AUTO, direct[key] ?: 0, total[key] ?: 0)
    }
    return FolderTree(nodes, links.size)
}

/** One of my profiles as a folder source (PLAN 4.6): the library folders and links of its links. */
class MyProfileFolderSource(
    private val db: StashistaDatabase,
    private val links: LinkRepository,
    private val id: Long,
) : FolderSource {
    override val ref: FolderSourceRef = FolderSourceRef.MyProfile(id)
    override val abilities: Set<SourceAbility> = setOf(
        SourceAbility.EDIT_LINKS, SourceAbility.SHARE, SourceAbility.REMOVE_FROM_PROFILE, SourceAbility.PICTURES_AT_ONCE,
    )

    override fun observeInfo(): Flow<SourceInfo?> = db.observe("my_profiles") { d ->
        d.rawQuery("SELECT name, about, created_at FROM my_profiles WHERE id = ?", arrayOf(id.toString())).use {
            if (it.moveToFirst()) SourceInfo(it.getString(0), null, it.getString(1), it.getLong(2)) else null
        }
    }

    /** The profile's links, newest first. */
    private fun profileLinks(): Flow<List<LinkItem>> {
        val ids = db.observe("my_profile_links") { d ->
            d.rawQuery("SELECT link_id FROM my_profile_links WHERE profile_id = ?", arrayOf(id.toString())).use { c ->
                buildSet { while (c.moveToNext()) add(c.getLong(0)) }
            }
        }
        return combine(links.observeAll(), ids) { all, mine -> all.filter { it.id in mine } }.distinctUntilChanged()
    }

    override fun observeTree(): Flow<FolderTree> {
        val rows = db.observe("folders") { d ->
            d.rawQuery("SELECT path, origin FROM folders", null).use { c ->
                buildMap { while (c.moveToNext()) put(c.getString(0).lowercase(), c.getString(0) to FolderOrigin.fromName(c.getString(1))) }
            }
        }
        return combine(profileLinks(), rows) { l, spelling -> buildTree(l, spelling) }.distinctUntilChanged()
    }

    override fun observeLinks(path: String?): Flow<List<LinkItem>> = profileLinks().map { it.inFolder(path) }.distinctUntilChanged()
}

/**
 * A received snapshot as a folder source (PLAN 4.6). Rows are read-only; their link IDs are negative (the row ID negated),
 * so no library call can find them. Links come in the order of the file.
 */
class SavedProfileFolderSource(
    private val db: StashistaDatabase,
    private val id: Long,
    picturesAtOnce: Boolean,
) : FolderSource {
    override val ref: FolderSourceRef = FolderSourceRef.SavedProfile(id)
    override val abilities: Set<SourceAbility> =
        setOfNotNull(SourceAbility.COPY_OUT, SourceAbility.SHARE, SourceAbility.PICTURES_AT_ONCE.takeIf { picturesAtOnce })

    override fun observeInfo(): Flow<SourceInfo?> = db.observe("saved_profiles") { d ->
        d.rawQuery("SELECT title, owner_name, about, received_at FROM saved_profiles WHERE id = ?", arrayOf(id.toString())).use {
            if (it.moveToFirst()) SourceInfo(it.getString(0), it.getString(1), if (it.isNull(2)) null else it.getString(2), it.getLong(3)) else null
        }
    }

    private fun snapshotLinks(): Flow<List<LinkItem>> = db.observe("saved_links") { d -> readLinks(d) }

    override fun observeTree(): Flow<FolderTree> {
        val folders = db.observe("saved_folders") { d ->
            d.rawQuery("SELECT path FROM saved_folders WHERE profile_id = ?", arrayOf(id.toString())).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
        }
        return combine(snapshotLinks(), folders) { l, f -> buildTree(l, emptyMap(), f) }.distinctUntilChanged()
    }

    override fun observeLinks(path: String?): Flow<List<LinkItem>> = snapshotLinks().map { it.inFolder(path) }.distinctUntilChanged()

    private fun readLinks(d: SQLiteDatabase): List<LinkItem> =
        d.rawQuery(
            "SELECT id, url, title, description, category, folders, price_now, price_was, price_currency, sold_out, price_approx, " +
                "image_url, (SELECT received_at FROM saved_profiles WHERE id = ?), creator_site, creator_handle " +
                "FROM saved_links WHERE profile_id = ? ORDER BY id",
            arrayOf(id.toString(), id.toString()),
        ).use { c ->
            val out = ArrayList<LinkItem>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) {
                val url = c.getString(1)
                val at = c.getLong(12)
                val folders = parseFolders(c.getString(5))
                out += LinkItem(
                    id = -c.getLong(0),
                    url = url,
                    canonicalKey = CanonicalKeys.keyOf(url).ifEmpty { "snapshot:$url" },
                    title = c.getString(2),
                    description = c.getString(3),
                    imageUrl = if (c.isNull(11)) null else c.getString(11),
                    domain = UrlUtils.domainOf(url),
                    category = LinkCategory.fromName(c.getString(4)),
                    folderPath = folders.firstOrNull().orEmpty(),
                    tags = folders.drop(1).map { LinkTag(it, TagSource.USER, at) },
                    price = display(if (c.isNull(6)) null else c.getString(6), if (c.isNull(8)) null else c.getString(8)),
                    originalPrice = display(if (c.isNull(7)) null else c.getString(7), if (c.isNull(8)) null else c.getString(8)),
                    priceApprox = c.getInt(10) != 0,
                    soldOut = c.getInt(9) != 0,
                    // Read back so that passing the collection on keeps the creator.
                    creatorId = if (c.isNull(13) || c.isNull(14)) null else "${c.getString(13)}:${c.getString(14)}",
                    createdAt = at,
                    updatedAt = at,
                )
            }
            out
        }

    private fun parseFolders(json: String): List<String> = try {
        val a = JSONArray(json)
        (0 until a.length()).mapNotNull { a.optString(it, "").takeIf { s -> s.isNotBlank() } }
    } catch (e: JSONException) {
        emptyList()
    }

    private fun display(amount: String?, currency: String?): String? {
        val value = amount?.let { runCatching { BigDecimal(it) }.getOrNull() } ?: return null
        return PriceDisplay.price(value.toDouble(), currency)
    }
}

/** Opens the library and the profile sources. [preview] opens a staged import by its token. */
class DataFolderSources(
    private val library: LibraryFolderSource,
    private val db: StashistaDatabase,
    private val links: LinkRepository,
    private val preview: (String) -> FolderSource,
) : FolderSources {
    override fun open(ref: FolderSourceRef): FolderSource = when (ref) {
        FolderSourceRef.Library -> library
        is FolderSourceRef.MyProfile -> MyProfileFolderSource(db, links, ref.id)
        // Pictures of a saved profile load only after a tap (answer 2 of the design).
        is FolderSourceRef.SavedProfile -> SavedProfileFolderSource(db, ref.id, picturesAtOnce = false)
        is FolderSourceRef.ImportPreview -> preview(ref.token)
    }
}
