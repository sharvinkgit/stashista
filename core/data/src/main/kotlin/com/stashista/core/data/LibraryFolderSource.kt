package com.stashista.core.data

import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderSource
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSources
import com.stashista.core.model.FolderTree
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.SourceInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** The whole library as a folder source (PLAN 4.6). The tree is built from three queries, whatever the folder count. */
class LibraryFolderSource(private val db: StashistaDatabase, private val links: LinkRepository) : FolderSource {
    override val ref: FolderSourceRef = FolderSourceRef.Library
    override val abilities: Set<SourceAbility> = setOf(
        SourceAbility.EDIT_FOLDERS, SourceAbility.EDIT_LINKS, SourceAbility.ORGANIZE,
        SourceAbility.COPY_OUT, SourceAbility.SHARE, SourceAbility.PICTURES_AT_ONCE,
    )

    override fun observeInfo(): Flow<SourceInfo?> = flowOf(SourceInfo("Library", null, null, null))

    override fun observeTree(): Flow<FolderTree> = db.observe("folders", "links", "link_tags", "creators") { tree(it) }

    override fun observeLinks(path: String?): Flow<List<LinkItem>> =
        if (path == null) links.observeAll() else links.observeByFolder(path, withSubfolders = true)

    internal companion object {
        fun tree(d: SQLiteDatabase): FolderTree {
            val folders = d.rawQuery("SELECT path, origin FROM folders ORDER BY path COLLATE NOCASE", null).use { c ->
                generateSequence { if (c.moveToNext()) c.getString(0) to FolderOrigin.fromName(c.getString(1)) else null }.toList()
            }
            val direct = HashMap<String, Int>()
            val total = HashMap<String, Int>()
            var linkCount = 0
            // One row per (link, folder it is in); a link counts once per folder and once per ancestor.
            d.rawQuery(
                "SELECT id, folder_path FROM links UNION SELECT link_id, folder_path FROM link_tags ORDER BY 1", null,
            ).use { c ->
                var current = -1L
                val seen = HashSet<String>()
                fun flush() { seen.forEach { total.merge(it, 1, Int::plus) }; seen.clear() }
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    if (id != current) { flush(); current = id; linkCount++ }
                    val path = c.getString(1).lowercase()
                    direct.merge(path, 1, Int::plus)
                    var i = path.indexOf('/')
                    while (i > 0) { seen += path.substring(0, i); i = path.indexOf('/', i + 1) }
                    seen += path
                }
                flush()
            }
            val creators = d.rawQuery("SELECT lower(platform), COUNT(*) FROM creators GROUP BY 1", null).use { c ->
                buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
            }
            val nodes = folders.map { (path, origin) ->
                val key = path.lowercase()
                val platform = creatorPlatform(path)
                FolderNode(
                    path, origin, direct[key] ?: 0, total[key] ?: 0,
                    creatorPlatform = platform, creatorCount = platform?.let { creators[it.lowercase()] } ?: 0,
                )
            }
            return FolderTree(nodes, linkCount)
        }

        /** "Social/Instagram/Users" (YouTube: "Channels") gives "Instagram"; anything else null. */
        private fun creatorPlatform(path: String): String? {
            val parts = path.split('/')
            if (parts.size != 3 || !parts[0].equals(FolderNormalizer.ROOT_SOCIAL, true)) return null
            val platform = FolderNormalizer.CREATOR_PLATFORMS.firstOrNull { it.equals(parts[1], true) } ?: return null
            val leaf = if (platform == "YouTube") "Channels" else "Users"
            return if (parts[2].equals(leaf, true)) platform else null
        }
    }
}

/** Opens the library now; profile sources arrive in P4. */
class DataFolderSources(private val library: LibraryFolderSource) : FolderSources {
    override fun open(ref: FolderSourceRef): FolderSource = when (ref) {
        FolderSourceRef.Library -> library
        else -> throw UnsupportedOperationException("This folder source is not available yet: $ref")
    }
}
