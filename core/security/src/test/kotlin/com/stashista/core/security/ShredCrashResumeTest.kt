package com.stashista.core.security

import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretStore
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredPart.API_KEYS
import com.stashista.core.model.ShredPart.HISTORY
import com.stashista.core.model.ShredPart.IMAGE_CACHE
import com.stashista.core.model.ShredPart.LINKS
import com.stashista.core.model.ShredResult
import com.stashista.core.model.ShredTarget
import com.stashista.core.model.fake.FakeSecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ShredCrashResumeTest {
    @get:Rule
    val temp = TemporaryFolder()

    /** The phone ends the app here. Not an Exception, so no code can catch it and go on. */
    private class Crash : Error()

    private val steps = mutableListOf<String>()
    private var crashAt = -1
    private fun step(name: String) {
        if (steps.size == crashAt) throw Crash()
        steps += name
    }

    /** One file per part it owns. */
    private inner class Disk(val name: String, override val parts: Set<ShredPart>) : ShredTarget {
        var fails = false
        fun file(part: ShredPart) = File(temp.root, "$name-$part")
        override suspend fun stop() = step("$name stop")
        override suspend fun erase(parts: Set<ShredPart>) {
            step("$name erase")
            if (fails) throw IOException()
            this.parts.filter { it in parts }.forEach { file(it).delete() }
            step("$name erased")
        }
        override suspend fun resume() = step("$name resume")
    }

    private val data = Disk("data", setOf(LINKS, API_KEYS, HISTORY))
    private val pictures = Disk("pictures", setOf(LINKS, IMAGE_CACHE))
    private val destroyed = mutableSetOf<SecretPurpose>()
    private var keystoreFails = false
    private val secrets = object : SecretStore by FakeSecretStore() {
        override suspend fun destroy(purpose: SecretPurpose) {
            step("key")
            if (keystoreFails) throw IOException()
            destroyed += purpose
        }
    }
    private var androidClears = false
    private var closed = 0
    private val marker by lazy { File(temp.root, "shred.pending") }

    private fun service(targets: List<ShredTarget> = listOf(data, pictures)) = AndroidShredService(
        { marker }, secrets, targets, { step("clear"); androidClears },
        { keep -> temp.root.listFiles()!!.count { it != keep && !it.delete() } == 0 }, { step("close"); closed++ }, Dispatchers.IO,
    )

    @Before
    fun fill() {
        for (disk in listOf(data, pictures)) disk.parts.forEach { disk.file(it).writeText("x") }
    }

    private fun left() = temp.root.list()!!.toSet()

    @Test
    fun aCrashAtAnyStepIsFinishedAtTheNextStart_andTheKeyGoesLast() = runBlocking {
        val chosen = setOf(LINKS, API_KEYS)
        assertEquals(ShredResult.Done, service().shred(chosen))
        val whole = steps.toList()
        assertTrue(whole.toString(), whole.indexOf("key") > whole.lastIndexOf("pictures erased"))
        assertEquals(setOf("data-HISTORY", "pictures-IMAGE_CACHE"), left())
        assertEquals(setOf(SecretPurpose.API_KEYS), destroyed)

        for (at in whole.indices) {
            fill()
            steps.clear()
            destroyed.clear()
            crashAt = at
            assertTrue(runCatching { service().shred(chosen) }.exceptionOrNull() is Crash)
            crashAt = -1
            val result = service().finishInterrupted()
            // After the marker went, only "resume" is left, which a new start does not need.
            assertEquals("crash at ${whole[at]}", if (whole[at].endsWith("resume")) null else ShredResult.Done, result)
            assertEquals("crash at ${whole[at]}", setOf("data-HISTORY", "pictures-IMAGE_CACHE"), left())
            assertEquals(setOf(SecretPurpose.API_KEYS), destroyed)

            data.file(LINKS).writeText("saved later")
            assertNull(service().finishInterrupted())
            assertTrue("new things are never erased", data.file(LINKS).exists())
        }
    }

    @Test
    fun everything_whenAndroidRefuses_andAfterACrash() = runBlocking {
        assertEquals(ShredResult.AppWillClose, service().shred(ShredPart.entries.toSet()))
        assertEquals(emptySet<String>(), left())
        assertEquals(1, closed)
        val whole = steps.toList()
        for (at in whole.indices) {
            fill()
            steps.clear()
            destroyed.clear()
            crashAt = at
            assertTrue(runCatching { service().shredEverything() }.exceptionOrNull() is Crash)
            crashAt = -1
            service().finishInterrupted()
            assertEquals("crash at $at ${whole[at]}", emptySet<String>(), left())
            assertEquals(SecretPurpose.entries.toSet(), destroyed)
        }

        // Android said yes and will end the app. Should the marker outlive that, the next start must not ask it again.
        androidClears = true
        fill()
        steps.clear()
        assertEquals(ShredResult.AppWillClose, service().shredEverything())
        assertTrue(marker.exists())
        steps.clear()
        service().finishInterrupted()
        assertFalse("clear" in steps)
        assertEquals(emptySet<String>(), left())
    }

    @Test
    fun whatIsLeftIsReported() = runBlocking {
        pictures.fails = true
        assertEquals(ShredResult.Incomplete(setOf(LINKS)), service().shred(setOf(LINKS, HISTORY)))
        assertFalse("the others are still erased", data.file(LINKS).exists())
        assertTrue("work goes on", "data resume" in steps)
        assertFalse(marker.exists())
        pictures.fails = false
        keystoreFails = true
        assertEquals(ShredResult.Incomplete(setOf(API_KEYS)), service().shred(setOf(LINKS, API_KEYS)))
        keystoreFails = false
        // :app forgot to register the owner of the picture cache.
        assertEquals(ShredResult.Incomplete(setOf(IMAGE_CACHE)), service(listOf(data)).shred(setOf(HISTORY, IMAGE_CACHE)))
    }

    @Test
    fun workThatDoesNotStopIsReported() = runTest {
        val busy = object : ShredTarget {
            override val parts = setOf(HISTORY)
            override suspend fun stop() = awaitCancellation()
            override suspend fun erase(parts: Set<ShredPart>) = Unit
            override suspend fun resume() = Unit
        }
        val service = AndroidShredService({ marker }, secrets, listOf(busy), { false }, { true }, {}, StandardTestDispatcher(testScheduler))
        assertEquals(ShredResult.Incomplete(setOf(HISTORY)), service.shred(setOf(HISTORY)))
    }
}
