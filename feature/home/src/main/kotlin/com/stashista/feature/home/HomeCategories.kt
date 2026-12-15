package com.stashista.feature.home

import com.stashista.core.model.CategoryMenu
import com.stashista.core.model.CategoryOption
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkSort

internal const val KEY_ALL = "all"
internal const val KEY_PRODUCTS = "cat:products"
internal const val KEY_WEBSITES = "cat:websites"
internal const val KEY_SOCIAL = "cat:social"
internal const val APP_PREFIX = "app:"
internal const val FOLDER_PREFIX = "folder:"
private const val MAX_FOLDERS = 12

private fun LinkItem.under(path: String) = folderPath == path || folderPath.startsWith("$path/")

/** The links a menu key stands for. An unknown key shows everything. */
internal fun categoryFilter(key: String): (LinkItem) -> Boolean = when {
    key == KEY_PRODUCTS -> { l -> l.category == LinkCategory.PRODUCT }
    key == KEY_WEBSITES -> { l -> l.category == LinkCategory.WEBSITE }
    key == KEY_SOCIAL -> { l -> l.category == LinkCategory.SOCIAL }
    key.startsWith(APP_PREFIX) -> { l -> l.category == LinkCategory.SOCIAL && l.socialApp == key.removePrefix(APP_PREFIX) }
    key.startsWith(FOLDER_PREFIX) -> { l -> l.under(key.removePrefix(FOLDER_PREFIX)) }
    else -> { _ -> true }
}

/**
 * The list button of Home (PARITY F04): All, Products, Websites, Social, each social app by count, then up to 12 of
 * the fullest top and second level folders. A folder that shows exactly the links of an earlier entry is left out.
 * [selectedKey] falls back to All when its entry is gone. Entries with no links are left to the menu to hide.
 */
internal fun homeMenu(links: List<LinkItem>, selectedKey: String): CategoryMenu {
    val options = mutableListOf(
        CategoryOption(KEY_ALL, "All links", links.size),
        CategoryOption(KEY_PRODUCTS, "Products", links.count(categoryFilter(KEY_PRODUCTS))),
        CategoryOption(KEY_WEBSITES, "Websites", links.count(categoryFilter(KEY_WEBSITES))),
        CategoryOption(KEY_SOCIAL, "Social", links.count(categoryFilter(KEY_SOCIAL))),
    )
    links.asSequence().filter { it.category == LinkCategory.SOCIAL }
        .mapNotNull { it.socialApp?.takeIf(String::isNotBlank) }
        .groupingBy { it }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .forEach { (app, n) ->
            options += CategoryOption(APP_PREFIX + app, app, n, "${FolderNormalizer.ROOT_SOCIAL}/$app")
        }

    val counts = HashMap<String, Int>()
    for (link in links) {
        val parts = link.folderPath.split('/').filter { it.isNotBlank() }
        if (parts.isEmpty()) continue
        counts.merge(parts[0], 1, Int::plus)
        if (parts.size >= 2) counts.merge("${parts[0]}/${parts[1]}", 1, Int::plus)
    }
    val seen = options.map { o -> links.filter(categoryFilter(o.key)).mapTo(HashSet()) { it.id } }.toMutableList()
    val picked = mutableListOf<Pair<String, Int>>()
    for ((path, n) in counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })) {
        if (picked.size >= MAX_FOLDERS) break
        val ids = links.filter { it.under(path) }.mapTo(HashSet()) { it.id }
        if (ids.isEmpty() || seen.any { it == ids }) continue
        seen += ids
        picked += path to n
    }
    val names = picked.groupingBy { FolderNormalizer.nameOf(it.first) }.eachCount()
    for ((path, n) in picked) {
        val name = FolderNormalizer.nameOf(path).ifBlank { path }
        options += CategoryOption(FOLDER_PREFIX + path, if ((names[name] ?: 0) > 1) path.replace("/", " › ") else name, n, path)
    }
    return CategoryMenu(options, if (options.any { it.key == selectedKey }) selectedKey else KEY_ALL)
}

/** Home offers no price sorts (PARITY F02); a price sort would fall back to newest. Ties go to the newest link. */
internal val HomeSorts = listOf(LinkSort.NEWEST, LinkSort.OLDEST, LinkSort.TITLE, LinkSort.DOMAIN)

internal fun sortLinks(links: List<LinkItem>, sort: LinkSort): List<LinkItem> {
    val name: (LinkItem) -> String = { it.title.ifBlank { it.domain }.trim() }
    return when (sort) {
        LinkSort.OLDEST -> links.sortedBy { it.createdAt }
        LinkSort.TITLE -> links.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, name).thenByDescending { it.createdAt })
        LinkSort.DOMAIN -> links.sortedWith(
            compareBy<LinkItem, String>(String.CASE_INSENSITIVE_ORDER) { it.domain }.thenBy(String.CASE_INSENSITIVE_ORDER, name),
        )
        else -> links.sortedByDescending { it.createdAt }
    }
}
