package com.stashista.core.share

import com.stashista.core.model.Decoded
import com.stashista.core.model.ImportError
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SharedCreator
import com.stashista.core.model.SharedLink
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Fixed examples, made with Python's zlib and json, not with our encoder. The web page tests its `l.js` with a copy of the
 * same file. Only add examples: changing one means links already sent would open differently.
 */
@RunWith(RobolectricTestRunner::class)
class LinkPayloadGoldenTest {

    @Test
    fun everyExampleReadsAsWritten() {
        val text = javaClass.getResource("/payload-golden.json")!!.readText()
        val cases = JSONArray(text).let { all -> List(all.length()) { all.getJSONObject(it) } }
        assertTrue(cases.size >= 30)
        val codec = DefaultLinkPayloadCodec()
        val wrong = cases.mapNotNull { case ->
            val expected = expected(case.getJSONObject("expect"))
            val actual = codec.decode(case.getString("payload"))
            if (actual == expected) null else "${case.getString("name")}\n  expected $expected\n  but was  $actual"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    private fun expected(json: JSONObject): Decoded<SharedLink> {
        if (json.has("error")) return Decoded.Failed(ImportError.valueOf(json.getString("error")))
        return Decoded.Ok(
            link(
                url = json.getString("url"),
                title = json.getString("title"),
                description = json.getString("description"),
                category = LinkCategory.valueOf(json.getString("category")),
                folders = json.getJSONArray("folders").let { all -> List(all.length()) { all.getString(it) } },
                siteName = if (json.isNull("siteName")) null else json.getString("siteName"),
                creator = json.optJSONObject("creator")?.let { SharedCreator(it.getString("site"), it.getString("handle")) },
            ),
        )
    }
}
