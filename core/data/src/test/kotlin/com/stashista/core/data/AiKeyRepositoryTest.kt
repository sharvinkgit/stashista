package com.stashista.core.data

import com.stashista.core.model.Failure
import com.stashista.core.model.KeyState
import com.stashista.core.model.Outcome
import com.stashista.core.model.SecretPurpose
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AiKeyRepositoryTest {
    private val k1 = "gsk_test_aaaaaaaa1111"
    private val k2 = "gsk_test_bbbbbbbb2222"

    private suspend fun Env.add(secret: String, nick: String = "n") = (aiKeys.add("groq", nick, secret) as Outcome.Ok).value

    @Test
    fun anAddedKeyShowsOnlyItsLastFourAndComesBackFromTheStore() = envTest { e ->
        val id = e.add(" $k1 ", "Main")
        val info = e.aiKeys.observeAll().first().single()
        assertEquals("1111", info.last4)
        assertEquals("Main", info.nickname)
        assertEquals(KeyState.OK, info.state)
        assertTrue(info.enabled)
        assertFalse(info.toString().contains(k1))
        assertEquals(Outcome.Ok(k1), e.aiKeys.secret(id))
    }

    @Test
    fun blankAndSpacedKeysAreRefused_j16() = envTest { e ->
        assertEquals(Outcome.Failed(Failure.EMPTY_NAME), e.aiKeys.add("groq", "n", "  "))
        assertEquals(Outcome.Failed(Failure.INVALID_NAME), e.aiKeys.add("groq", "n", "gsk a b"))
        assertEquals(Outcome.Failed(Failure.INVALID_NAME), e.aiKeys.add("groq", "n", "gsk_short12"))
        assertTrue(e.aiKeys.add("groq", "n", "gsk_short123") is Outcome.Ok)
        assertEquals(1L, e.count("api_keys"))
    }

    @Test
    fun aSealFailureStoresNothing() = envTest { e ->
        e.secrets.sealFailure = Failure.SECRET_BUSY
        assertEquals(Outcome.Failed(Failure.SECRET_BUSY), e.aiKeys.add("groq", "n", k1))
        assertEquals(0L, e.count("api_keys"))
    }

    @Test
    fun keysKeepTheUsersOrderAndReorderChangesIt() = envTest { e ->
        val a = e.add(k1, "a"); val b = e.add(k2, "b")
        assertEquals(listOf(a, b), e.aiKeys.observeAll().first().map { it.id })
        e.aiKeys.reorder(listOf(b, a))
        assertEquals(listOf(b, a), e.aiKeys.observeAll().first().map { it.id })
        assertEquals(listOf(b, a), e.aiKeys.usable("groq", "m", 0))
    }

    @Test
    fun aRestingKeyIsSkippedForThatModelUntilTheTimePasses() = envTest { e ->
        val a = e.add(k1); val b = e.add(k2)
        e.aiKeys.rest(a, "m1", until = 5_000)
        assertEquals(listOf(b), e.aiKeys.usable("groq", "m1", now = 1_000))
        assertEquals(listOf(a, b), e.aiKeys.usable("groq", "m2", now = 1_000))
        assertEquals(listOf(a, b), e.aiKeys.usable("groq", "m1", now = 5_000))
        e.aiKeys.rest(999, "m1", 9) // a deleted key: no crash, no row
        assertEquals(1L, e.count("api_key_rests"))
    }

    @Test
    fun aNotWorkingKeyIsSkippedUntilItIsSwitchedOnAgain() = envTest { e ->
        val a = e.add(k1)
        e.aiKeys.markNotWorking(a)
        assertEquals(KeyState.NOT_WORKING, e.aiKeys.observeAll().first().single().state)
        assertTrue(e.aiKeys.usable("groq", "m", 0).isEmpty())
        e.aiKeys.setEnabled(a, true)
        assertEquals(listOf(a), e.aiKeys.usable("groq", "m", 0))
        e.aiKeys.setEnabled(a, false)
        assertTrue(e.aiKeys.usable("groq", "m", 0).isEmpty())
        assertTrue(e.aiKeys.usable("other", "m", 0).isEmpty())
    }

    @Test
    fun deletingAKeyRemovesItsRests_j18() = envTest { e ->
        val a = e.add(k1)
        e.aiKeys.rest(a, "m", 9_999_999)
        e.aiKeys.delete(a)
        assertEquals(0L, e.count("api_keys"))
        assertEquals(0L, e.count("api_key_rests"))
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), e.aiKeys.secret(a))
    }

    @Test
    fun renameChangesOnlyTheName() = envTest { e ->
        val a = e.add(k1, "old")
        e.aiKeys.rename(a, " new ")
        assertEquals("new", e.aiKeys.observeAll().first().single().nickname)
    }

    @Test
    fun aLostKeyIsMarkedUnreadableAndKept_aBusyStoreChangesNothing() = envTest { e ->
        val a = e.add(k1)
        e.secrets.busy = true
        assertEquals(Outcome.Failed(Failure.SECRET_BUSY), e.aiKeys.secret(a))
        assertEquals(KeyState.OK, e.aiKeys.observeAll().first().single().state)
        e.secrets.busy = false
        e.secrets.destroy(SecretPurpose.API_KEYS)
        assertEquals(KeyState.UNREADABLE, e.aiKeys.observeAll().first().single().state)
        assertEquals(Outcome.Failed(Failure.SECRET_LOST), e.aiKeys.secret(a))
        assertEquals(1L, e.count("api_keys"))
    }

    @Test
    fun aRestShowsInTheListWhileItLasts() = envTest { e ->
        val a = e.add(k1)
        e.aiKeys.rest(a, "m", until = Long.MAX_VALUE / 2)
        assertEquals(Long.MAX_VALUE / 2, e.aiKeys.observeAll().first().single().restingUntil)
        assertNull(e.add(k2).let { e.aiKeys.observeAll().first().last().restingUntil })
    }
}
