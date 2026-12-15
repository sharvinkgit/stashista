package com.stashista.core.data

import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Makes `v1.db` and `schema-v1.txt` again. Only runs with STASHISTA_REGENERATE=1, and only while v1 is not frozen. */
@RunWith(RobolectricTestRunner::class)
class RegenerateFixturesTest {
    @Test
    fun regenerate() {
        assumeTrue(System.getenv("STASHISTA_REGENERATE") == "1")
        val dir = File(System.getProperty("user.dir"), "src/test/resources/db").apply { mkdirs() }
        val built = tempFile("v1.db")
        FixtureBuilder.build(built)
        built.copyTo(File(dir, "v1.db"), overwrite = true)
        val fresh = newDb()
        try {
            File(dir, "schema-v1.txt").writeText(schemaDump(fresh.writableDatabase))
        } finally {
            fresh.close()
        }
    }
}
