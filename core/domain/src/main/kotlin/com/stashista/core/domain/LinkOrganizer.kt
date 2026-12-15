package com.stashista.core.domain

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.UrlUtils
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiJobs
import com.stashista.core.model.AiStop
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkOrganizer
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.OrganizeState
import com.stashista.core.model.TagSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Additive sorting (PARITY J03, J06, J08, J09). Ported from v1.2 `AiOrganizer`.
 *
 * - [organizeNew]: only links that were never sorted (`aiSortedAt == null && !userSorted`), in the whole library or in
 *   a folder and below. Suggestions are added as tags; the main folder and every folder the user chose stay as they are.
 * - [sendToAi]: the chosen links, also sorted ones, still additive; may fill a title or description that the user did
 *   not edit.
 * - Without AI ([ai] null, switched off or no key) the keyword rules add obvious topics and repair a main folder that
 *   contradicts the category, for links the user never placed. Custom folders are never moved. Such a link stays
 *   eligible for AI sorting later (`aiSortedAt` is not set).
 *
 * The AI seam: [ai] is the Phase 3 `AiJobs`. Nothing in :core:domain talks to a provider. Batches of
 * [BATCH_SIZE] go to [AiJobs.run] (FIX-06); a link without an answer is sorted by the rules.
 * Edits go through `mutate`, so a change the user makes during a run is not lost (FIX-03).
 */
class DefaultLinkOrganizer(
    private val scope: CoroutineScope,
    private val links: LinkRepository,
    private val folders: FolderRepository,
    private val ai: AiJobs? = null,
    private val now: () -> Long = System::currentTimeMillis,
) : LinkOrganizer {

    companion object {
        const val BATCH_SIZE = 20
    }

    private val _state = MutableStateFlow(OrganizeState())
    override val state: StateFlow<OrganizeState> = _state.asStateFlow()

    private val running = AtomicBoolean(false)
    private val tagger = FolderTagger(links, folders)

    override fun organizeNew(folderPath: String?): Boolean = start {
        val base = folderPath?.let { FolderNormalizer.normalizePath(it) }?.takeIf { it.isNotEmpty() }
        val ids = links.unsortedIds(base)
        sort(ids, fresh = false, noAiStop = null)
    }

    override fun sendToAi(linkIds: Collection<Long>): Boolean = start {
        sort(linkIds.distinct(), fresh = true, noAiStop = AiStop.SwitchedOff)
    }

    private fun start(block: suspend () -> Unit): Boolean {
        if (!running.compareAndSet(false, true)) return false
        _state.value = OrganizeState(running = true)
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The run stops; what was placed so far stays.
            } finally {
                _state.update { it.copy(running = false) }
                running.set(false)
            }
        }
        return true
    }

    private suspend fun sort(ids: List<Long>, fresh: Boolean, noAiStop: AiStop?) {
        _state.update { it.copy(total = ids.size) }
        val useAi = ai != null && ai.ready.first()
        if (!useAi) _state.update { it.copy(stop = noAiStop) }
        val known = try {
            folders.paths().toCollection(LinkedHashSet())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LinkedHashSet()
        }
        var done = 0
        for (batch in ids.chunked(BATCH_SIZE)) {
            val items = batch.mapNotNull { links.get(it) }
            val batchResult = if (useAi && items.isNotEmpty()) askAi(items, known, fresh) else null
            batchResult?.stop?.let { stop -> _state.update { it.copy(stop = stop) } }
            if (batchResult != null) _state.update { it.copy(usedAi = it.usedAi || batchResult.answers.isNotEmpty()) }
            for (link in items) {
                try {
                    val answer = batchResult?.answers?.get(link.id)
                    val placed = if (answer != null) applyAnswer(link, answer, known, fresh) else applyRules(link, known)
                    if (placed) _state.update { it.copy(placed = it.placed + 1) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // One bad link never stops the run.
                }
                done++
                _state.update { it.copy(done = done) }
            }
        }
    }

    private suspend fun askAi(items: List<LinkItem>, known: Set<String>, fresh: Boolean) = try {
        ai?.run(AiJob.SORT, items.map(::toAiItem), known.toList(), fresh)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun toAiItem(link: LinkItem) = AiItem(
        linkId = link.id,
        canonicalKey = link.canonicalKey,
        url = link.url.substringBefore('#').substringBefore('?'),
        title = link.title,
        description = link.description,
        text = link.description,
        category = link.category,
        folders = listOf(link.folderPath) + link.tags.map { it.folderPath },
        isReel = UrlUtils.isInstagramReel(link.url),
    )

    /** True when the link got a new tag or text. */
    private suspend fun applyAnswer(link: LinkItem, answer: AiAnswer, known: MutableSet<String>, fresh: Boolean): Boolean {
        val result = tagger.addTags(link, answer.folders, known, TagSource.AI)
        var changed = result.added.isNotEmpty()
        val stamp = now()
        links.mutate(link.id) { current ->
            // The user's own title and description win (PARITY J03). Text is filled only on "Send to AI".
            val title = answer.title?.trim()?.takeIf { fresh && it.isNotEmpty() && !current.titleLocked && it != current.title }
            val description = answer.description?.trim()?.takeIf {
                fresh && it.isNotEmpty() && it != current.description && (current.description.isBlank() || !current.titleLocked)
            }
            if (title != null || description != null) changed = true
            current.copy(
                title = title ?: current.title,
                description = description ?: current.description,
                aiSortedAt = stamp,
                updatedAt = if (title != null || description != null) stamp else current.updatedAt,
            )
        }
        return changed
    }

    /** True when the link got a new tag or its main folder was repaired. */
    private suspend fun applyRules(link: LinkItem, known: MutableSet<String>): Boolean {
        val social = FolderRules.socialOf(link)
        val isReel = UrlUtils.isInstagramReel(link.url)
        val folder = link.folderPath.trim()
        var current = link
        var repaired = false
        val repairable = !link.userSorted && !FolderRules.isCustomFolder(folder)
        if (repairable && (folder.isEmpty() || !FolderRules.isConsistent(link.category, social, isReel, folder))) {
            val target = folders.ensure(Classifier.defaultFolder(link.category, link.url))
            known.add(target)
            val stamp = now()
            val fresh = links.mutate(link.id) { if (it.userSorted) null else it.copy(folderPath = target, updatedAt = stamp) }
            if (fresh == null) return false
            repaired = fresh.folderPath != link.folderPath
            current = fresh
        }
        val topics = FolderSimilarity.ruleTopics(current.category, social, isReel, current.title, current.description)
        val tagged = topics.isNotEmpty() && tagger.addTags(current, topics, known, TagSource.RULE).added.isNotEmpty()
        return repaired || tagged
    }
}
