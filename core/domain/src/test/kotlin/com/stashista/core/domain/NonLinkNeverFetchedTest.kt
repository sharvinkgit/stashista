package com.stashista.core.domain

import com.stashista.core.model.Failure
import com.stashista.core.model.ItemDraft
import com.stashista.core.model.LinkKind
import com.stashista.core.model.Outcome
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveSource
import com.stashista.core.model.fake.FakeAiJobs
import com.stashista.core.model.fake.FakeFolderRepository
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Phone numbers, emails, addresses and files are never read and never sent to AI. */
class NonLinkNeverFetchedTest {
    @Test
    fun itemsAreSavedWithoutAnyRequest() = runTest {
        val env = SaveEnv(ai = true)
        val drafts = listOf(
            ItemDraft(LinkKind.PHONE, "Ravi", "+91 98765 43210", listOf("Family")),
            ItemDraft(LinkKind.EMAIL, "", "john.doe@example.com", emptyList()),
            ItemDraft(LinkKind.MAP, "Home", "12, MG Road, Pune", emptyList()),
        )
        for (draft in drafts) assertTrue(env.pipeline.saveItem(draft) is SaveResult.Saved, draft.detail)
        assertTrue(env.pipeline.saveItem(drafts[0].copy(detail = "098765 43210")) is SaveResult.AlreadySaved)
        for (text in listOf("john.doe@example.com", "+91 98765 43210", "Shop 4, St.Mary road")) {
            assertEquals(SaveResult.NotALink, env.pipeline.submit(SaveRequest(text, SaveSource.SHARE)), text)
            assertEquals(Outcome.Failed(Failure.INVALID_LINK), env.pipeline.peek(text), text)
        }
        for (link in env.repo.all.value) assertEquals(Outcome.Failed(Failure.UNSUPPORTED), env.pipeline.reprocess(link.id))

        val ai = FakeAiJobs().apply { ready.value = true }
        val organizer = DefaultLinkOrganizer(backgroundScope, env.repo, FakeFolderRepository(env.repo), ai)
        organizer.sendToAi(env.repo.all.value.map { it.id })
        testScheduler.advanceUntilIdle()
        testScheduler.runCurrent()

        assertEquals(emptyList(), ai.runs)
        assertEquals(emptyList(), env.sites.dns.asked.toList())
        assertEquals("Phone numbers/Family", env.repo.all.value.single { it.kind == LinkKind.PHONE }.tags.single().folderPath)
        env.close()
    }
}
