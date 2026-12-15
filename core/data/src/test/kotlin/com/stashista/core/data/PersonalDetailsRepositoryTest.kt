package com.stashista.core.data

import com.stashista.core.model.Failure
import com.stashista.core.model.FieldType
import com.stashista.core.model.Outcome
import com.stashista.core.model.PersonalField
import com.stashista.core.model.SecretPurpose
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PersonalDetailsRepositoryTest {

    private fun field(label: String, value: String = "v", id: Long = 0, type: FieldType = FieldType.TEXT) = PersonalField(id, label, value, type)

    private suspend fun Env.rawRow(id: Long) = db.read { d ->
        d.rawQuery("SELECT secret_id, secret FROM personal_details WHERE id = ?", arrayOf(id.toString())).use { if (it.moveToFirst()) it.getString(0) to it.getBlob(1) else null }
    }

    @Test
    fun fieldsKeepTheOrderTheyWereAdded_l08() = envTest { e ->
        for (label in listOf("c", "a", "b")) e.personal.save(field(label))
        assertEquals(listOf("c", "a", "b"), e.personal.observe().first().fields.map { it.label })
    }

    @Test
    fun labelValueAndTypeAreSealedTogether_nothingIsStoredInTheClear() = envTest { e ->
        val id = (e.personal.save(field(" Home ", "12 Main St", type = FieldType.ADDRESS)) as Outcome.Ok).value
        val (secretId, blob) = e.rawRow(id)!!
        val text = blob.decodeToString()
        assertTrue(text.startsWith("PERSONAL_DETAILS|0|personal_details/$secretId/v1|"))
        // the fake does not encrypt; the point is that it is the sealed value that was stored, with the place it is bound to
        assertEquals(PersonalFieldOut("Home", "12 Main St", FieldType.ADDRESS), e.personal.observe().first().fields.single().let { PersonalFieldOut(it.label, it.value, it.type) })
        assertEquals(0L, e.db.read { d -> d.rawQuery("SELECT COUNT(*) FROM pragma_table_info('personal_details') WHERE name IN ('label','value','type')", null).use { it.moveToFirst(); it.getLong(0) } })
    }

    private data class PersonalFieldOut(val label: String, val value: String, val type: FieldType)

    @Test
    fun changingAFieldKeepsItsPlaceAndItsSecretId() = envTest { e ->
        val a = (e.personal.save(field("a")) as Outcome.Ok).value
        e.personal.save(field("b"))
        val before = e.rawRow(a)!!.first
        assertEquals(Outcome.Ok(a), e.personal.save(field("a2", "new", id = a)))
        assertEquals(before, e.rawRow(a)!!.first)
        assertEquals(listOf("a2", "b"), e.personal.observe().first().fields.map { it.label })
    }

    @Test
    fun savingOneDeletedMeanwhileAddsItAgainWithTheSameId_l08() = envTest { e ->
        val a = (e.personal.save(field("a")) as Outcome.Ok).value
        e.personal.delete(a)
        assertEquals(Outcome.Ok(a), e.personal.save(field("a", "again", id = a)))
        assertEquals(listOf("again"), e.personal.observe().first().fields.map { it.value })
    }

    @Test
    fun aLostRowIsCountedAndKept_thenOtherRowsStillReadable() = envTest { e ->
        e.personal.save(field("old"))
        e.secrets.destroy(SecretPurpose.PERSONAL_DETAILS) // the key is gone: the old row cannot be opened
        e.personal.save(field("new"))
        val d = e.personal.observe().first()
        assertEquals(listOf("new"), d.fields.map { it.label })
        assertEquals(1, d.unreadable)
        assertEquals(2L, e.count("personal_details"))
    }

    @Test
    fun aRowSwappedToAnotherPlaceIsLost_notShownAsTheOtherOne() = envTest { e ->
        val a = (e.personal.save(field("a", "secret-a")) as Outcome.Ok).value
        val b = (e.personal.save(field("b", "secret-b")) as Outcome.Ok).value
        val blobA = e.rawRow(a)!!.second
        e.db.write("personal_details") { it.execSQL("UPDATE personal_details SET secret = ? WHERE id = ?", arrayOf<Any>(blobA, b)) }
        val d = e.personal.observe().first()
        assertEquals(listOf("a"), d.fields.map { it.label })
        assertEquals(1, d.unreadable)
        assertFalse(d.fields.any { it.value == "secret-b" })
    }

    @Test
    fun aBusyStoreEndsTheFlowWithSecretBusy_andDeletesNothing() = envTest { e ->
        e.personal.save(field("a"))
        e.secrets.busy = true
        val error = try { e.personal.observe().first(); null } catch (x: SecretBusyException) { x }
        assertEquals(Failure.SECRET_BUSY, error!!.reason)
        assertEquals(1L, e.count("personal_details"))
        e.secrets.busy = false
        assertEquals(1, e.personal.observe().first().fields.size)
    }

    @Test
    fun aFailedSealWritesNothing_andChangesNothing() = envTest { e ->
        val a = (e.personal.save(field("a", "keep")) as Outcome.Ok).value
        val before = e.rawRow(a)!!
        e.secrets.sealFailure = Failure.SECRET_BUSY
        assertEquals(Outcome.Failed(Failure.SECRET_BUSY), e.personal.save(field("x")))
        assertEquals(Outcome.Failed(Failure.SECRET_BUSY), e.personal.save(field("a", "lost", id = a)))
        assertEquals(1L, e.count("personal_details"))
        assertArrayEquals(before.second, e.rawRow(a)!!.second)
    }

    @Test
    fun aDamagedValueIsCountedAndKept() = envTest { e ->
        val a = (e.personal.save(field("a")) as Outcome.Ok).value
        val secretId = e.rawRow(a)!!.first
        val bad = e.secrets.seal(SecretPurpose.PERSONAL_DETAILS, "personal_details/$secretId/v1", "not json") as Outcome.Ok
        e.db.write("personal_details") { it.execSQL("UPDATE personal_details SET secret = ? WHERE id = ?", arrayOf<Any>(bad.value, a)) }
        val d = e.personal.observe().first()
        assertEquals(0, d.fields.size)
        assertEquals(1, d.unreadable)
        assertEquals(1L, e.count("personal_details"))
    }

    @Test
    fun deleteRemovesOnlyThatRow() = envTest { e ->
        val a = (e.personal.save(field("a")) as Outcome.Ok).value
        e.personal.save(field("b"))
        e.personal.delete(a)
        assertEquals(listOf("b"), e.personal.observe().first().fields.map { it.label })
    }
}
