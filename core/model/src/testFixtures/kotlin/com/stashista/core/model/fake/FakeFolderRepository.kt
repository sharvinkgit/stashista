package com.stashista.core.model.fake

import com.stashista.core.model.Failure
import com.stashista.core.model.Folder
import com.stashista.core.model.FolderDeleteImpact
import com.stashista.core.model.FolderDeleteMode
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Folders in memory. Rename, move and delete also change the links in [links].
 * Not modelled: `FolderNormalizer` (names are only trimmed), depth and length limits, clean-up of empty AUTO folders,
 * and v1.2's category default folders: links of a deleted top folder go to "Websites".
 */
class FakeFolderRepository(
    private val links: FakeLinkRepository? = null,
    private val now: () -> Long = System::currentTimeMillis,
) : FolderRepository {
    private val lock = Any()
    private var lastId = 0L
    private val rows = MutableStateFlow<List<Folder>>(emptyList())

    override fun observeAll(): Flow<List<Folder>> = rows
    override suspend fun paths() = rows.value.map { it.path }

    private fun find(path: String) = rows.value.find { it.path.equals(path, ignoreCase = true) }

    private fun set(list: List<Folder>) {
        rows.value = list.sortedBy { it.path.lowercase() }
    }

    override suspend fun ensure(rawPath: String, origin: FolderOrigin): String = synchronized(lock) {
        val parts = rawPath.split('/').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("Websites") }
        var path = ""
        val list = rows.value.toMutableList()
        for (part in parts) {
            val wanted = if (path.isEmpty()) part else "$path/$part"
            val i = list.indexOfFirst { it.path.equals(wanted, ignoreCase = true) }
            path = if (i < 0) {
                list += Folder(++lastId, wanted, origin, now())
                wanted
            } else {
                if (origin == FolderOrigin.USER && list[i].origin == FolderOrigin.AUTO) {
                    list[i] = list[i].copy(origin = origin)
                }
                list[i].path
            }
        }
        set(list)
        path
    }

    override suspend fun create(parentPath: String?, name: String): Outcome<String> {
        nameProblem(name)?.let { return Outcome.Failed(it) }
        val parent = parentPath?.let { find(it)?.path ?: return Outcome.Failed(Failure.INVALID_PARENT) }
        val path = if (parent == null) name.trim() else "$parent/${name.trim()}"
        if (find(path) != null) return Outcome.Failed(Failure.ALREADY_EXISTS)
        return Outcome.Ok(ensure(path, FolderOrigin.USER))
    }

    override suspend fun rename(path: String, newName: String): Outcome<String> {
        nameProblem(newName)?.let { return Outcome.Failed(it) }
        val from = find(path)?.path ?: return Outcome.Failed(Failure.NOT_FOUND)
        val parent = from.substringBeforeLast('/', "")
        return relocate(from, if (parent.isEmpty()) newName.trim() else "$parent/${newName.trim()}")
    }

    override suspend fun move(path: String, newParentPath: String?): Outcome<String> {
        val from = find(path)?.path ?: return Outcome.Failed(Failure.NOT_FOUND)
        val parent = newParentPath?.let { find(it)?.path ?: return Outcome.Failed(Failure.INVALID_PARENT) }
        if (parent != null && parent.isInside(from)) return Outcome.Failed(Failure.INSIDE_ITSELF)
        val name = from.substringAfterLast('/')
        return relocate(from, if (parent == null) name else "$parent/$name")
    }

    /** Moves [from] and everything below it to [to]. A folder that already exists there is merged. */
    private suspend fun relocate(from: String, to: String): Outcome<String> {
        synchronized(lock) {
            val (moving, staying) = rows.value.partition { it.path.isInside(from) }
            val merged = moving.map { it.copy(path = it.path.moved(from, to)) }
                .filter { m -> staying.none { it.path.equals(m.path, ignoreCase = true) } }
            set(staying + merged)
        }
        links?.update { list ->
            list.map { link ->
                link.copy(
                    folderPath = link.folderPath.moved(from, to),
                    tags = link.tags.map { it.copy(folderPath = it.folderPath.moved(from, to)) },
                )
            }
        }
        return Outcome.Ok(find(to)?.path ?: to)
    }

    override suspend fun delete(path: String, mode: FolderDeleteMode): Outcome<Unit> {
        val stored = find(path)?.path ?: return Outcome.Failed(Failure.NOT_FOUND)
        synchronized(lock) { set(rows.value.filterNot { it.path.isInside(stored) }) }
        val parent = stored.substringBeforeLast('/', "").ifEmpty { null }
        if (mode == FolderDeleteMode.DELETE_LINKS) {
            links?.let { repo -> repo.delete(repo.all.value.filter { it.folderPath.isInside(stored) }.map { it.id }) }
        }
        links?.update { list ->
            when (mode) {
                FolderDeleteMode.DELETE_LINKS ->
                    list.map { link -> link.copy(tags = link.tags.filterNot { it.folderPath.isInside(stored) }) }
                FolderDeleteMode.MOVE_LINKS_TO_PARENT -> list.map { link ->
                    val target = parent ?: "Websites"
                    link.copy(
                        folderPath = if (link.folderPath.isInside(stored)) target else link.folderPath,
                        tags = if (parent == null) {
                            link.tags.filterNot { it.folderPath.isInside(stored) }
                        } else {
                            link.tags.map { if (it.folderPath.isInside(stored)) it.copy(folderPath = parent) else it }
                        },
                    )
                }
            }
        }
        if (parent == null && mode == FolderDeleteMode.MOVE_LINKS_TO_PARENT) ensure("Websites", FolderOrigin.DEFAULT)
        return Outcome.Ok(Unit)
    }

    override suspend fun deleteImpact(path: String): FolderDeleteImpact {
        val stored = find(path)?.path ?: return FolderDeleteImpact(0, 0, 0)
        val inside = links?.all?.value.orEmpty().filter { it.isIn(stored) }
        val main = inside.count { it.folderPath.isInside(stored) }
        return FolderDeleteImpact(
            subfolders = rows.value.count { it.path.isInside(stored) && !it.path.equals(stored, ignoreCase = true) },
            mainLinks = main,
            taggedOnlyLinks = inside.size - main,
        )
    }

    private fun nameProblem(name: String): Failure? = when {
        name.isBlank() -> Failure.EMPTY_NAME
        '/' in name -> Failure.INVALID_NAME
        else -> null
    }
}
