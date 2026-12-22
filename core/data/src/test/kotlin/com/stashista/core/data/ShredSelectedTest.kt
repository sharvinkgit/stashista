package com.stashista.core.data

import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredPart.API_KEYS
import com.stashista.core.model.ShredPart.HISTORY
import com.stashista.core.model.ShredPart.LINKS
import com.stashista.core.model.ShredPart.PERSONAL_DETAILS
import com.stashista.core.model.ShredPart.PROFILES
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Each part alone, then every byte of the database, its log and the folders is searched for what should be gone. */
@RunWith(RobolectricTestRunner::class)
class ShredSelectedTest {

    /** A word that only this part's data holds. Secrets are sealed here only in name (FakeSecretStore), so they can be found too. */
    private val words = mapOf(
        LINKS to listOf("shredlink", "shredremoved", "shredfolder", "shredwaiting", "shredcreator", "shredanswer", "shredkeptfile"),
        PROFILES to listOf("shredprofile", "shredsaved", "shredphoto"),
        API_KEYS to listOf("shredkeyname"),
        PERSONAL_DETAILS to listOf("shreddetail"),
        HISTORY to listOf("shredvisit"),
    )

    private fun Env.disk(root: File): String {
        val database = File(db.readableDatabase.path)
        return (database.parentFile!!.walk() + photosDir.walk() + root.walk()).filter { it.isFile }
            .joinToString("\n") { it.name + String(it.readBytes(), Charsets.ISO_8859_1) }.lowercase() // folder names get a capital
    }

    private suspend fun Env.fillMarked(kept: File) {
        links.save(link("https://example.com/shredlink", folder = "shredfolder/Deep"))
        val gone = links.save(link("https://example.com/shredremoved")).id
        links.delete(listOf(gone))
        pending.add("https://example.com/shredwaiting", null, null)
        // Many rows, so that deleting them leaves free pages.
        db.write { d ->
            for (n in 1..300) {
                d.execSQL("INSERT INTO creators(id, platform, handle, profile_url) VALUES('x:$n', 'X', 'shredcreator$n', '')")
                d.execSQL("INSERT INTO ai_cache VALUES('k$n', 'SORT', 1, 'm', 'shredanswer$n', 1)")
                d.execSQL("INSERT INTO history(url, visited_at) VALUES('https://example.com/shredvisit$n', $n)")
            }
            d.execSQL("INSERT INTO my_profiles(share_id, name, photo_file, created_at) VALUES('a', 'shredprofile', 'mine.jpg', 1)")
            d.execSQL("INSERT INTO saved_profiles(kind, share_id, owner_name, title, shared_on, received_at) VALUES('profile', 'b', 'shredsaved', 't', '', 1)")
            d.execSQL("INSERT INTO personal_details(secret_id, secret, sort_order) VALUES('s', CAST('shreddetail' AS BLOB), 1)")
            d.execSQL("INSERT INTO settings VALUES('username', 'keptname'), ('photo_file', 'own.jpg')")
        }
        aiKeys.add("groq", "shredkeyname", "test-key-not-real-0001")
        File(photosDir, "mine.jpg").writeText("shredphoto")
        File(photosDir, "own.jpg").writeText("keptphoto")
        File(kept, "0".repeat(32)).apply { mkdirs() }.resolve("shredkeptfile.pdf").writeText("bill")
    }

    @Test
    fun aPartLeavesNoByteBehind_andTouchesNothingElse() {
        val app = RuntimeEnvironment.getApplication()
        val kept = File(app.filesDir, "saved_files")
        for (part in words.keys) envTest { env ->
            env.fillMarked(kept)
            val before = env.disk(kept)
            for (word in words.values.flatten()) assertTrue("$word is there", before.contains(word))
            val target = DataShredTarget(env.db, AppFileKeeper(app), { env.photosDir }, env.deleted)

            target.stop()
            assertFailsWith<WritesRefusedException> { runBlocking { env.pending.add("https://example.com/late", null, null) } }
            repeat(2) { target.erase(setOf(part)) } // twice: a shred can be run again after a crash
            target.resume()

            val after = env.disk(kept)
            for ((other, list) in words) for (word in list) assertEquals("$word after $part", other != part, after.contains(word))
            assertTrue(after.contains("keptname") && after.contains("keptphoto"))
            env.pending.add("https://example.com/new", null, null) // writes are allowed again
            if (part == LINKS) assertTrue(env.folders.paths().contains("Websites"))
            kept.deleteRecursively()
        }
    }

    @Test
    fun everythingAlsoTakesTheNameAndTheOwnPicture_andADeletedLinkIsForgottenAtOnce() = envTest { env ->
        val app = RuntimeEnvironment.getApplication()
        val kept = File(app.filesDir, "saved_files")
        env.fillMarked(kept)
        val forgotten = async(start = CoroutineStart.UNDISPATCHED) { env.deleted.flow.first() }
        val target = DataShredTarget(env.db, AppFileKeeper(app), { env.photosDir }, env.deleted)
        target.stop()
        target.erase(ShredPart.entries.toSet())
        assertEquals(setOf("key:https://example.com/shredlink"), forgotten.await())
        val after = env.disk(kept)
        for (word in words.values.flatten() + "keptname" + "keptphoto") assertFalse(word, after.contains(word))
    }
}
