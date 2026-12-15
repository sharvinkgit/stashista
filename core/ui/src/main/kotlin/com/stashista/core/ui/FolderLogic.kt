package com.stashista.core.ui

import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkSort
import com.stashista.core.model.allFolderPaths

/** Pure rules of the folder browser and folder page (PARITY D18 to D26). No Compose in here, so they are plain unit tests. */

private val MainRoots = listOf("Social", "Shopping", "Websites")

internal fun String.insideFolder(root: String): Boolean =
    equals(root, ignoreCase = true) || startsWith("$root/", ignoreCase = true)

internal fun String.folderName(): String = substringAfterLast('/')
internal fun String.parentFolder(): String? = substringBeforeLast('/', "").ifEmpty { null }
private fun FolderNode.isCreatorFolder() = creatorPlatform != null

/**
 * D19. Empty folders are hidden except the three main roots, USER folders, Users/Channels folders that have creators
 * and the parents of whatever is shown. A Users/Channels folder with no creators is hidden, whatever else it is.
 * [showEmpty] shows everything.
 */
fun visibleFolders(nodes: List<FolderNode>, showEmpty: Boolean): List<FolderNode> {
    if (showEmpty) return nodes
    val keep = nodes.filterTo(ArrayList()) { n ->
        when {
            n.isCreatorFolder() -> n.creatorCount > 0
            n.totalLinks > 0 -> true
            n.origin == FolderOrigin.USER -> true
            n.path.parentFolder() == null && MainRoots.any { it.equals(n.path, ignoreCase = true) } -> true
            else -> false
        }
    }
    val paths = keep.mapTo(HashSet()) { it.path.lowercase() }
    val parents = nodes.filter { n -> n.path.lowercase() !in paths && keep.any { it.path.startsWith(n.path + "/", ignoreCase = true) } }
    return nodes.filter { it in keep || it in parents }
}

/** D18. Social, Shopping, Websites first, then A to Z; the same A to Z below every folder. */
private val FolderOrder = Comparator<FolderNode> { a, b ->
    fun rank(n: FolderNode) = MainRoots.indexOfFirst { it.equals(n.path, true) }.let { if (it < 0) MainRoots.size else it }
    val byRank = if (a.path.contains('/') || b.path.contains('/')) 0 else rank(a).compareTo(rank(b))
    if (byRank != 0) byRank else a.path.folderName().compareTo(b.path.folderName(), ignoreCase = true)
}

internal fun childrenOf(parent: String?, nodes: List<FolderNode>): List<FolderNode> =
    nodes.filter { it.path.parentFolder().equals(parent, ignoreCase = true) && (parent != null || it.path.isNotEmpty()) }.sortedWith(FolderOrder)

/** One line of the tree. [folders] counts the folders below it that are shown. */
data class FolderRow(
    val node: FolderNode,
    val depth: Int,
    val name: String,
    val folders: Int,
    val expanded: Boolean,
    /** D20: a collapsed top folder shows its four fullest subfolders. */
    val preview: List<Pair<String, Int>>,
)

fun folderRows(shown: List<FolderNode>, expanded: Set<String>): List<FolderRow> {
    val open = expanded.mapTo(HashSet()) { it.lowercase() }
    val out = ArrayList<FolderRow>()
    fun walk(parent: String?, depth: Int) {
        for (n in childrenOf(parent, shown)) {
            val kids = childrenOf(n.path, shown)
            val isOpen = kids.isNotEmpty() && n.path.lowercase() in open
            val below = shown.count { it.path.startsWith(n.path + "/", ignoreCase = true) }
            val preview = if (depth == 0 && !isOpen) {
                kids.filter { it.totalLinks > 0 }.sortedByDescending { it.totalLinks }.take(4).map { it.path.folderName() to it.totalLinks }
            } else emptyList()
            out += FolderRow(n, depth, n.path.folderName(), below, isOpen, preview)
            if (isOpen) walk(n.path, depth + 1)
        }
    }
    walk(null, 0)
    return out
}

/** Every shown folder that has children: what "Expand all" opens. */
fun expandablePaths(shown: List<FolderNode>): Set<String> =
    shown.filter { n -> shown.any { it.path.startsWith(n.path + "/", ignoreCase = true) } }.mapTo(LinkedHashSet()) { it.path }

/** D21. Matches the name or the path; names that start with the text come first. Results are flat and show the path. */
fun searchFolders(shown: List<FolderNode>, query: String): List<FolderNode> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    return shown.filter { it.path.contains(q, ignoreCase = true) }
        .sortedWith(compareBy<FolderNode> { !it.path.folderName().startsWith(q, ignoreCase = true) }.thenBy { it.path.lowercase() })
}

/** D23. Open folders follow a rename or a delete: [from] and everything below it move to [to] (null = gone). */
fun Set<String>.followRename(from: String, to: String?): Set<String> = mapNotNullTo(LinkedHashSet()) { p ->
    when {
        !p.insideFolder(from) -> p
        to == null -> null
        else -> to + p.substring(from.length)
    }
}

/** Open folders that no longer exist leave the set (D23). */
fun Set<String>.onlyExisting(nodes: List<FolderNode>): Set<String> {
    val all = nodes.mapTo(HashSet()) { it.path.lowercase() }
    return filterTo(LinkedHashSet()) { it.lowercase() in all }
}

/** D26. A direct subfolder of the page that has links. [count] is distinct links. */
data class SubfolderOption(val path: String, val name: String, val count: Int)

/** Direct subfolders of [root] (null = top level) that hold at least one of [links], fullest first, then A to Z. */
fun subfolderOptions(root: String?, links: List<LinkItem>): List<SubfolderOption> {
    val names = HashMap<String, String>()
    val counts = HashMap<String, MutableSet<Long>>()
    links.forEachIndexed { i, link ->
        val seen = HashSet<String>()
        for (p in link.allFolderPaths) {
            val rest = when {
                root == null -> p
                p.startsWith("$root/", ignoreCase = true) -> p.substring(root.length + 1)
                else -> continue
            }
            val child = rest.substringBefore('/')
            val path = if (root == null) child else root + "/" + child
            val key = path.lowercase()
            names.putIfAbsent(key, path)
            if (seen.add(key)) counts.getOrPut(key) { HashSet() }.add(if (link.id != 0L) link.id else -(i + 1L))
        }
    }
    return counts.map { (k, v) -> names.getValue(k).let { SubfolderOption(it, it.folderName(), v.size) } }
        .sortedWith(compareByDescending<SubfolderOption> { it.count }.thenBy { it.name.lowercase() })
}

/** Links inside [subfolder] (main folder or tag), or all of them. */
fun filterBySubfolder(links: List<LinkItem>, subfolder: String?): List<LinkItem> =
    if (subfolder == null) links else links.filter { l -> l.allFolderPaths.any { it.insideFolder(subfolder) } }

/** D25 and the staged list: Newest, Oldest, Title. */
fun sortLinks(links: List<LinkItem>, sort: LinkSort): List<LinkItem> = when (sort) {
    LinkSort.NEWEST -> links.sortedWith(compareByDescending<LinkItem> { it.createdAt }.thenByDescending { it.id })
    LinkSort.OLDEST -> links.sortedWith(compareBy<LinkItem> { it.createdAt }.thenBy { it.id })
    LinkSort.TITLE -> links.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    LinkSort.DOMAIN -> links.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.domain })
    LinkSort.PRICE_LOW, LinkSort.PRICE_HIGH -> links
}

/** The sorts a folder page offers (D25). */
val FolderSorts = listOf(LinkSort.NEWEST, LinkSort.OLDEST, LinkSort.TITLE)
