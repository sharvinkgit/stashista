package com.stashista.core.share

import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderSource
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderTree
import com.stashista.core.model.ImportInbox
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkTag
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.SharedLink
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.SourceInfo
import com.stashista.core.model.TagSource
import com.stashista.core.model.UrlUtils
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** The preview behind [token]. An unknown token acts like a deleted source: its info is null. */
fun previewSource(inbox: ImportInbox, token: String): FolderSource =
    ImportPreviewSource(token, inbox.find(token) as? SqliteStagedImport)

/** A received file before it is accepted. Read-only, and without PICTURES_AT_ONCE: a picture would tell the sender it was opened. */
internal class ImportPreviewSource(token: String, private val staged: SqliteStagedImport?) : FolderSource {
    override val ref = FolderSourceRef.ImportPreview(token)
    override val abilities = setOf(SourceAbility.COPY_OUT)

    /** [gone] after the import was discarded, also when that happens while [load] is reading. */
    private fun <T> whileOpen(gone: T, load: suspend (SqliteStagedImport) -> T): Flow<T> =
        (staged?.discarded ?: MutableStateFlow(true)).map { discarded ->
            if (discarded || staged == null) return@map gone
            try {
                load(staged)
            } catch (e: IOException) {
                gone
            }
        }.flowOn(Dispatchers.IO)

    override fun observeInfo(): Flow<SourceInfo?> =
        whileOpen(null) { with(it.profile) { SourceInfo(name ?: "Library", owner, about, null) } }

    override fun observeTree(): Flow<FolderTree> = whileOpen(FolderTree(emptyList(), 0)) { import ->
        val counts = FolderCounts()
        import.links().collect { counts.add(it.folders) }
        val nodes = import.folders().sortedBy { it.lowercase() }.map { counts.on(FolderNode(it, FolderOrigin.AUTO, 0, 0)) }
        FolderTree(nodes, import.linkCount)
    }

    override fun observeLinks(path: String?): Flow<List<LinkItem>> = whileOpen(emptyList()) { import ->
        val at = LocalDate.parse(import.profile.date).toEpochDay() * 86_400_000
        val found = ArrayList<LinkItem>()
        var id = 0L
        import.links().collect { link ->
            id-- // negative, so no library call can find it; the same for every path
            val inside = path == null || link.folders.any { it.equals(path, true) || it.startsWith("$path/", true) }
            if (inside) found += item(id, link, at)
        }
        found
    }

    private fun item(id: Long, link: SharedLink, at: Long) = LinkItem(
        id = id,
        url = link.url,
        canonicalKey = CanonicalKeys.keyOf(link.url).ifEmpty { "preview:${link.url}" },
        title = link.title,
        description = link.description,
        imageUrl = link.imageUrl,
        domain = UrlUtils.domainOf(link.url),
        category = link.category,
        folderPath = link.folders.firstOrNull().orEmpty(),
        tags = link.folders.drop(1).map { LinkTag(it, TagSource.USER, at) },
        price = link.price?.let { display(it.now, it.currency) },
        originalPrice = link.price?.let { display(it.was, it.currency) },
        priceApprox = link.price?.approx == true,
        soldOut = link.price?.sold == true,
        createdAt = at,
        updatedAt = at,
    )

    private fun display(amount: String?, currency: String?) = amount?.let { PriceDisplay.price(it.toDouble(), currency) }
}

/** Counts links per folder: a link counts once in each of its folders and once in every folder above them. */
internal class FolderCounts {
    private val direct = HashMap<String, Int>()
    private val total = HashMap<String, Int>()

    fun add(paths: List<String>) {
        val above = HashSet<String>()
        for (path in paths) {
            val key = path.lowercase()
            direct.merge(key, 1, Int::plus)
            above += key
            var slash = key.indexOf('/')
            while (slash > 0) {
                above += key.substring(0, slash)
                slash = key.indexOf('/', slash + 1)
            }
        }
        above.forEach { total.merge(it, 1, Int::plus) }
    }

    fun on(node: FolderNode): FolderNode {
        val key = node.path.lowercase()
        return node.copy(directLinks = direct[key] ?: 0, totalLinks = total[key] ?: 0)
    }
}
