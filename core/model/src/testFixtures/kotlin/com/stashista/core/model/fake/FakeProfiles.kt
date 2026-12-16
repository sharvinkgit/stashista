package com.stashista.core.model.fake

import com.stashista.core.model.Failure
import com.stashista.core.model.Folder
import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderSource
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSources
import com.stashista.core.model.FolderTree
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.MyProfile
import com.stashista.core.model.Outcome
import com.stashista.core.model.ProfileRepository
import com.stashista.core.model.SavedProfile
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.SourceInfo
import com.stashista.core.model.StagedImport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.util.UUID

/**
 * Profiles in memory. My profiles count only links that still exist in [links].
 * A saved snapshot keeps its numbers only; give its links to [FakeFolderSources.sources] in a test.
 * Snapshot title as the contract says: "<owner> <name>" or "<owner> library", then the date, then "(2)", "(3)" ….
 */
class FakeProfileRepository(private val links: LinkRepository = FakeLinkRepository()) : ProfileRepository {
    private class Mine(val profile: MyProfile, val linkIds: Set<Long>)

    private val lock = Any()
    private var lastId = 0L
    private val mine = MutableStateFlow<List<Mine>>(emptyList())
    private val saved = MutableStateFlow<List<SavedProfile>>(emptyList())

    override fun observeMine(): Flow<List<MyProfile>> = combine(mine, links.observeAll()) { rows, library ->
        val ids = library.mapTo(HashSet()) { it.id }
        rows.map { row -> row.profile.copy(linkCount = row.linkIds.count { it in ids }) }
    }.distinctUntilChanged()

    override suspend fun create(name: String, about: String, photoFile: String?): Outcome<Long> = synchronized(lock) {
        when {
            name.isBlank() -> Outcome.Failed(Failure.EMPTY_NAME)
            mine.value.size >= 3 -> Outcome.Failed(Failure.PROFILE_LIMIT)
            else -> {
                val id = ++lastId
                val shareId = UUID.randomUUID().toString().replace("-", "") // 32 lower-case hex
                mine.update { it + Mine(MyProfile(id, name.trim(), about, photoFile, 0, shareId), emptySet()) }
                Outcome.Ok(id)
            }
        }
    }

    override suspend fun update(id: Long, name: String, about: String, photoFile: String?): Outcome<Unit> {
        if (name.isBlank()) return Outcome.Failed(Failure.EMPTY_NAME)
        if (mine.value.none { it.profile.id == id }) return Outcome.Failed(Failure.NOT_FOUND)
        edit(id) { Mine(it.profile.copy(name = name.trim(), about = about, photoFile = photoFile), it.linkIds) }
        return Outcome.Ok(Unit)
    }

    override suspend fun delete(id: Long) = mine.update { list -> list.filterNot { it.profile.id == id } }
    override suspend fun addLinks(id: Long, linkIds: Collection<Long>) =
        edit(id) { Mine(it.profile, it.linkIds + linkIds) }
    override suspend fun removeLinks(id: Long, linkIds: Collection<Long>) =
        edit(id) { Mine(it.profile, it.linkIds - linkIds.toSet()) }

    private fun edit(id: Long, change: (Mine) -> Mine) =
        mine.update { list -> list.map { if (it.profile.id == id) change(it) else it } }

    override fun observeSaved(): Flow<List<SavedProfile>> = saved

    override suspend fun saveSnapshot(staged: StagedImport): Outcome<SavedProfile> = synchronized(lock) {
        val p = staged.profile
        val base = if (p.library) "${p.owner} library" else "${p.owner} ${p.name.orEmpty()}".trim()
        val taken = saved.value.mapTo(HashSet()) { it.title }
        val numbered = generateSequence(2) { it + 1 }.map { "$base ${p.date} ($it)" }
        val title = (sequenceOf(base, "$base ${p.date}") + numbered).first { it !in taken }
        val row = SavedProfile(
            ++lastId, title, p.owner, p.date, photoFile = null, linkCount = staged.linkCount,
            shareId = p.id, library = p.library, name = p.name, about = p.about,
        )
        saved.update { it + row }
        Outcome.Ok(row)
    }

    override suspend fun deleteSaved(id: Long) = saved.update { list -> list.filterNot { it.id == id } }

    override suspend fun mine(id: Long): MyProfile? = observeMine().first().find { it.id == id }
    override suspend fun saved(id: Long): SavedProfile? = saved.value.find { it.id == id }

    override suspend fun linkIds(id: Long): List<Long> {
        val ids = mine.value.find { it.profile.id == id }?.linkIds ?: return emptyList()
        return links.observeAll().first().map { it.id }.filter { it in ids } // the library list is newest first
    }

    override suspend fun setSavedPhoto(id: Long, photoFile: String?) =
        saved.update { list -> list.map { if (it.id == id) it.copy(photoFile = photoFile) else it } }
}

/** A folder source from flows. The tree is built from the folder rows plus every folder a link uses. */
class FakeFolderSource(
    override val ref: FolderSourceRef,
    override val abilities: Set<SourceAbility>,
    private val info: Flow<SourceInfo?>,
    private val links: Flow<List<LinkItem>>,
    private val folders: Flow<List<Folder>> = flowOf(emptyList()),
) : FolderSource {
    override fun observeInfo() = info
    override fun observeTree(): Flow<FolderTree> = combine(folders, links, ::tree).distinctUntilChanged()
    override fun observeLinks(path: String?) =
        links.map { list -> if (path == null) list else list.filter { it.isIn(path) } }.distinctUntilChanged()

    private fun tree(folders: List<Folder>, links: List<LinkItem>): FolderTree {
        val origins = folders.associate { it.path.lowercase() to it.origin }
        val used = links.flatMap { link -> listOf(link.folderPath) + link.tags.map { it.folderPath } }
        val paths = (folders.map { it.path } + used)
            .flatMap { path -> path.split('/').indices.map { path.split('/').take(it + 1).joinToString("/") } }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
        val nodes = paths.map { path ->
            FolderNode(
                path = path,
                origin = origins[path.lowercase()] ?: FolderOrigin.AUTO,
                directLinks = links.count { it.isIn(path, withSubfolders = false) },
                totalLinks = links.count { it.isIn(path) },
            )
        }
        return FolderTree(nodes, links.size)
    }
}

/**
 * The library is built from [links] and [folders]. Any other source comes from [sources]; a missing one
 * behaves like a deleted source (its info is null).
 */
class FakeFolderSources(
    private val links: LinkRepository = FakeLinkRepository(),
    private val folders: FolderRepository = FakeFolderRepository(),
) : FolderSources {
    val sources = mutableMapOf<FolderSourceRef, FolderSource>()

    override fun open(ref: FolderSourceRef): FolderSource = sources[ref] ?: when (ref) {
        FolderSourceRef.Library -> FakeFolderSource(
            ref = ref,
            abilities = SourceAbility.entries.toSet() - SourceAbility.REMOVE_FROM_PROFILE - SourceAbility.COPY_OUT,
            info = flowOf(SourceInfo("Library", null, null, null)),
            links = links.observeAll(),
            folders = folders.observeAll(),
        )
        else -> FakeFolderSource(ref, emptySet(), flowOf(null), flowOf(emptyList()))
    }
}
