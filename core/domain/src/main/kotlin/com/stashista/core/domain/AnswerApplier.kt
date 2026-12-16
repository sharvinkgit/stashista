package com.stashista.core.domain

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.TagSource

/** Puts one AI answer on a link, additively (PARITY J03): tags are added, folders are never moved or removed. */
internal class AnswerApplier(
    private val links: LinkRepository,
    private val tagger: FolderTagger,
    private val now: () -> Long,
) {
    /** True when the link got a new tag or text. */
    suspend fun apply(link: LinkItem, answer: AiAnswer, known: MutableSet<String>, fresh: Boolean): Boolean {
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
}
