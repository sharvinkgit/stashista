import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ReleaseApkScanTest {
    @get:Rule
    val folder = TemporaryFolder()

    // Built here so that no text in the repository looks like a key.
    private val key = "gsk_" + "a".repeat(30)
    private val card = """<activity android:name="com.stashista.app.ShareCardActivity" android:exported="true" />"""

    private fun manifest(more: String = "", inApp: String = card, flags: String = "", backup: String = "false") = folder.newFile().apply {
        writeText(
            """<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.stashista.app">
            <uses-permission android:name="android.permission.INTERNET" />$more
            <application android:allowBackup="$backup" android:dataExtractionRules="@xml/a" android:fullBackupContent="@xml/b"
                android:networkSecurityConfig="@xml/c" $flags>$inApp</application></manifest>""",
        )
    }.let(ReleaseApk::manifestProblems)

    private fun apk(vararg files: Pair<String, String>, known: Set<String> = emptySet()) = folder.newFile().apply {
        ZipOutputStream(outputStream()).use { zip -> files.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) } }
    }.let { ReleaseApk.contentProblems(it, known) }

    @Test
    fun `a manifest with something new does not pass`() {
        assertEquals(emptyList<String>(), manifest())
        assertEquals(listOf("asks for android.permission.CAMERA"), manifest(more = """<uses-permission android:name="android.permission.CAMERA" />"""))
        assertEquals(listOf("is debuggable", "allows backup"), manifest(flags = """android:debuggable="true"""", backup = "true"))
        assertEquals(listOf("is profileable"), manifest(inApp = """<profileable android:shell="true" />"""))
        assertEquals(listOf("x.Seed is open to other apps"), manifest(inApp = """<receiver android:name="x.Seed" android:exported="true" /><service android:name="x.S" />"""))
        val open = """<receiver android:name="androidx.profileinstaller.ProfileInstallReceiver" android:exported="true" />"""
        assertEquals(listOf("androidx.profileinstaller.ProfileInstallReceiver has another permission"), manifest(inApp = open))
    }

    @Test
    fun `a secret that is not one of the AI keys is found and never repeated`() {
        assertEquals(emptyList<String>(), apk("classes.dex" to "\u0000$key\u0000", known = setOf(key)))
        val found = apk("classes.dex" to "x$key", "a/upload.jks" to "", "assets/n.txt" to "GROQ_TEST_KEY", known = setOf(key.dropLast(1)))
        assertEquals(listOf("holds a Groq key in classes.dex", "holds a/upload.jks", "mentions GROQ_TEST_KEY in assets/n.txt"), found)
        assertFalse(found.any { key in it })
        assertEquals(listOf("is signed with the debug key"), apk("Android Debug" to ""))
    }

    @Test
    fun `test code that R8 kept is found by its real name`() {
        val mapping = folder.newFile().apply { writeText("# r8\ncom.stashista.app.MainActivity -> a.b:\n    void c() -> d\ncom.stashista.core.model.fake.FakeAppServices -> c:\n") }
        assertEquals(listOf("holds test code: com.stashista.core.model.fake.FakeAppServices"), ReleaseApk.codeProblems(mapping))
    }
}
